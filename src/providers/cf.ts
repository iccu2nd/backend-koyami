import { NotFoundError, TimeoutError, UpstreamError } from '../core/errors.js'

/**
 * Sesi HTTP untuk situs di belakang tantangan Cloudflare (`cf-mitigated: challenge`).
 *
 * Urutan kerja tiap request HTML:
 *  1. langsung (fetch biasa) dengan cookie + User-Agent yang tersimpan;
 *  2. kena tantangan -> minta SOLVER (browser sungguhan, API kompatibel FlareSolverr) membukanya SEKALI
 *     (single-flight), simpan `cf_clearance` + User-Agent hasilnya, lalu ulangi langkah 1;
 *  3. masih ditolak (clearance terikat IP / sidik TLS) -> untuk GET, pakai HTML hasil solver langsung
 *     dan tahan 10 menit di mode ini supaya tidak dicoba-coba lagi.
 * Tanpa solver, cookie statis dari env (`<PREFIX>_COOKIE` + `<PREFIX>_UA`) tetap dipakai seperti biasa.
 */
export interface CfOptions {
  base: string
  /** Nama untuk pesan error, mis. "Luvyaa". */
  label: string
  /** Awalan env untuk petunjuk di pesan error, mis. "LUVYAA". */
  envPrefix: string
  ua: string
  /** Cookie statis opsional, mis. `cf_clearance=...` (harus sepasang dengan `ua`). */
  cookie: string
  /** URL dasar solver, mis. `http://flaresolverr.railway.internal:8191`. Kosong = tanpa solver. */
  solverUrl: string
  timeoutMs: number
  solverTimeoutMs: number
}

interface Jar {
  cookie: string
  ua: string
  at: number
}

interface Solution {
  status: number
  body: string
  cookies: { name?: string; value?: string }[]
  ua: string
}

export interface FetchInit {
  method?: 'GET' | 'POST'
  body?: string | FormData
  headers?: Record<string, string>
  signal?: AbortSignal
}

const CHALLENGE_BODY = /just a moment|cf-browser-verification|attention required|enable javascript and cookies|challenge-platform[\s\S]{0,6000}cf_chl_opt/i

/** Halaman tantangan: header `cf-mitigated`, 403/503 dari Cloudflare, atau badan HTML khas (kecil) meski berstatus 200. */
export function isChallenge(status: number, mitigated: string | null, server: string | null, body: string): boolean {
  if (mitigated && /challenge/i.test(mitigated)) return true
  if ((status === 403 || status === 503) && (/cloudflare/i.test(server ?? '') || CHALLENGE_BODY.test(body))) return true
  return body.length < 20000 && CHALLENGE_BODY.test(body)
}

const ACCEPT = 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8'
const SOLVER_COOLDOWN_MS = 20_000
const SOLVER_MODE_MS = 10 * 60_000

export class CfSession {
  private jar: Jar | null = null
  private solving: Promise<void> | null = null
  private coolUntil = 0
  private solverOnlyUntil = 0
  private chain: Promise<unknown> = Promise.resolve()

  constructor(public opts: CfOptions) {
    this.reset()
  }

  /** Kembali ke keadaan awal (cookie dari env saja). Dipakai tes. */
  reset() {
    this.jar = this.opts.cookie ? { cookie: this.opts.cookie, ua: this.opts.ua, at: Date.now() } : null
    this.solving = null
    this.coolUntil = 0
    this.solverOnlyUntil = 0
    this.chain = Promise.resolve()
  }

  /** User-Agent yang sedang dipakai (milik solver bila sudah lolos tantangan). */
  get userAgent(): string {
    return this.jar?.ua || this.opts.ua
  }

  async html(path: string, o: FetchInit = {}): Promise<string> {
    const url = /^https?:\/\//.test(path) ? path : this.opts.base + path
    const get = (o.method ?? 'GET') === 'GET'
    const hasSolver = !!this.opts.solverUrl
    if (get && hasSolver && Date.now() < this.solverOnlyUntil) return this.viaSolver(url)

    const first = await this.direct(url, o)
    if (first !== null) return first
    if (!hasSolver) {
      const p = this.opts.envPrefix
      throw new UpstreamError(`diblokir Cloudflare (tantangan); isi ${p}_SOLVER_URL (FlareSolverr), atau ${p}_COOKIE + ${p}_UA dari browser`, 403)
    }
    await this.solve()
    const second = await this.direct(url, o)
    if (second !== null) return second
    if (get) {
      this.solverOnlyUntil = Date.now() + SOLVER_MODE_MS
      return this.viaSolver(url)
    }
    throw new UpstreamError(`${this.opts.label} tetap menolak setelah tantangan lolos (cookie terikat IP/TLS)`, 403)
  }

  /** null = diblokir tantangan. */
  private async direct(url: string, o: FetchInit): Promise<string | null> {
    const timeout = AbortSignal.timeout(this.opts.timeoutMs)
    let res: Response
    try {
      res = await fetch(url, {
        method: o.method ?? 'GET',
        body: o.body,
        signal: o.signal ? AbortSignal.any([timeout, o.signal]) : timeout,
        headers: {
          'user-agent': this.userAgent,
          accept: ACCEPT,
          'accept-language': 'id,en-US;q=0.9,en;q=0.8',
          referer: `${this.opts.base}/`,
          ...(this.jar?.cookie ? { cookie: this.jar.cookie } : {}),
          ...o.headers
        }
      })
    } catch (e) {
      if ((e as Error)?.name === 'TimeoutError' || (e as Error)?.name === 'AbortError') throw new TimeoutError(`${this.opts.label} timeout`)
      throw new UpstreamError(`${this.opts.label} gagal (${(e as Error)?.message || 'error'})`)
    }
    const body = await res.text()
    if (isChallenge(res.status, res.headers.get('cf-mitigated'), res.headers.get('server'), body)) return null
    if (res.status === 404) throw new NotFoundError('Not found upstream')
    if (!res.ok) throw new UpstreamError(`HTTP ${res.status}`, res.status)
    return body
  }

  /** Satu solver berjalan sekaligus; gagal -> jeda singkat supaya situs/solver tidak dihujani. */
  private solve(): Promise<void> {
    if (this.solving) return this.solving
    if (Date.now() < this.coolUntil) return Promise.reject(new UpstreamError(`solver Cloudflare baru saja gagal; ${this.opts.label} dicoba lagi sebentar lagi`, 503))
    const p = (async () => this.adopt(await this.callSolver(`${this.opts.base}/`)))()
    this.solving = p
    const done = () => void (this.solving === p && (this.solving = null))
    p.then(done, () => {
      this.coolUntil = Date.now() + SOLVER_COOLDOWN_MS
      done()
    })
    return p
  }

  private adopt(s: Solution) {
    const cookie = s.cookies
      .filter(c => c.name && c.value)
      .map(c => `${c.name}=${c.value}`)
      .join('; ')
    if (cookie) this.jar = { cookie, ua: s.ua || this.opts.ua, at: Date.now() }
  }

  /** GET lewat solver, satu per satu (browser berat). */
  private viaSolver(url: string): Promise<string> {
    const run = async () => {
      const s = await this.callSolver(url)
      this.adopt(s)
      if (s.status === 404) throw new NotFoundError('Not found upstream')
      if (s.status >= 400) throw new UpstreamError(`HTTP ${s.status}`, s.status)
      if (s.body.length < 20000 && CHALLENGE_BODY.test(s.body)) throw new UpstreamError('solver belum lolos tantangan Cloudflare', 403)
      return s.body
    }
    const p = this.chain.then(run, run)
    this.chain = p.catch(() => undefined)
    return p
  }

  private async callSolver(url: string): Promise<Solution> {
    let res: Response
    try {
      res = await fetch(`${this.opts.solverUrl.replace(/\/+$/, '')}/v1`, {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ cmd: 'request.get', url, maxTimeout: this.opts.solverTimeoutMs }),
        signal: AbortSignal.timeout(this.opts.solverTimeoutMs + 10_000)
      })
    } catch (e) {
      if ((e as Error)?.name === 'TimeoutError' || (e as Error)?.name === 'AbortError') throw new TimeoutError('solver Cloudflare timeout')
      throw new UpstreamError(`solver Cloudflare tidak terjangkau (${(e as Error)?.message || 'error'})`, 502)
    }
    // FlareSolverr membalas error dengan HTTP 500 + JSON {status:"error", message}; pesan itu yang berguna untuk diagnosa.
    const j = (await res.json().catch(() => null)) as { status?: string; message?: string; solution?: Record<string, any> } | null
    const s = j?.solution
    if (!res.ok || j?.status !== 'ok' || !s) throw new UpstreamError(`solver Cloudflare gagal (HTTP ${res.status}): ${String(j?.message ?? 'tanpa pesan').slice(0, 120)}`, 502)
    return { status: Number(s.status) || 200, body: String(s.response ?? ''), cookies: Array.isArray(s.cookies) ? s.cookies : [], ua: String(s.userAgent ?? '') }
  }
}
