import { existsSync } from 'node:fs'
import { UpstreamError } from '../core/errors.js'

/**
 * Pelewat tantangan Cloudflare (port dari cloudflare-1.cjs) untuk provider yang dilindungi Cloudflare (Luvyaa).
 *
 * - Sesi (`cf_clearance` + User-Agent pasangannya) disimpan di memori per host selama 25 menit.
 * - Solver memakai puppeteer dan OPSIONAL: tidak ada di `dependencies`, jadi image/serverless tetap ringan.
 *   Aktifkan dengan `CF_SOLVER=1` setelah `npm i puppeteer` (atau `puppeteer-core` + `PUPPETEER_EXECUTABLE_PATH`).
 * - Hanya satu browser berjalan per host (single-flight): request lain ikut menunggu hasil yang sama.
 * - Tanpa solver, isi `LUVYAA_COOKIE` + `LUVYAA_UA` secara manual (lihat provider).
 */
export interface CfSession {
  cookie: string
  userAgent: string
  at: number
}

const TTL_MS = 25 * 60_000
const NAV_TIMEOUT_MS = 35_000
const CHALLENGE_WAIT_MS = 20_000

const sessions = new Map<string, CfSession>()
const inflight = new Map<string, Promise<CfSession>>()
const sleep = (ms: number) => new Promise<void>(r => setTimeout(r, ms))
const hostOf = (url: string) => {
  try {
    return new URL(url).hostname
  } catch {
    return url
  }
}

export const solverEnabled = () => /^(1|true|yes|on)$/i.test(process.env.CF_SOLVER ?? '')

export function cachedSession(url: string): CfSession | null {
  const host = hostOf(url)
  const s = sessions.get(host)
  if (!s) return null
  if (Date.now() - s.at > TTL_MS) {
    sessions.delete(host)
    return null
  }
  return s
}

export const clearSession = (url: string) => void sessions.delete(hostOf(url))

const ARGS = [
  '--no-sandbox',
  '--disable-setuid-sandbox',
  '--disable-dev-shm-usage',
  '--disable-gpu',
  '--disable-infobars',
  '--disable-blink-features=AutomationControlled',
  '--window-size=1366,768',
  '--lang=id-ID',
  '--mute-audio'
]

const CHROME_PATHS = [
  '/usr/bin/chromium',
  '/usr/bin/chromium-browser',
  '/usr/bin/google-chrome-stable',
  '/usr/bin/google-chrome',
  '/snap/bin/chromium',
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe'
]

function findChrome(): string | null {
  for (const p of [process.env.PUPPETEER_EXECUTABLE_PATH, process.env.CHROME_PATH, ...CHROME_PATHS]) {
    try {
      if (p && existsSync(p)) return p
    } catch {}
  }
  return null
}

/** puppeteer dimuat dinamis (nama modul lewat variabel) supaya tidak jadi dependensi wajib dan tidak ikut dikompilasi tipenya. */
async function loadPuppeteer(): Promise<{ puppeteer: any; core: boolean }> {
  for (const name of ['puppeteer', 'puppeteer-core']) {
    try {
      const mod: any = await import(name)
      return { puppeteer: mod.default ?? mod, core: name === 'puppeteer-core' }
    } catch {}
  }
  throw new UpstreamError('CF_SOLVER aktif tetapi puppeteer belum terpasang (jalankan: npm i puppeteer)', 503)
}

async function launch(): Promise<any> {
  const { puppeteer, core } = await loadPuppeteer()
  const exe = findChrome()
  if (core && !exe) throw new UpstreamError('Chrome tidak ditemukan; set PUPPETEER_EXECUTABLE_PATH', 503)
  const base = { headless: true, args: ARGS, defaultViewport: { width: 1366, height: 768 }, ignoreDefaultArgs: ['--enable-automation'] }
  const tries = core ? [{ ...base, executablePath: exe }] : [base, ...(exe ? [{ ...base, executablePath: exe }] : [])]
  let last: unknown
  for (const opts of tries) {
    try {
      return await puppeteer.launch(opts)
    } catch (e) {
      last = e
    }
  }
  throw new UpstreamError(`gagal menjalankan Chrome (${(last as Error)?.message ?? 'error'})`, 503)
}

async function closeBrowser(browser: any) {
  try {
    await browser?.close()
  } catch {
    try {
      browser?.process?.()?.kill('SIGKILL')
    } catch {}
  }
}

/** Penyamaran dasar agar tidak terbaca sebagai headless/otomasi; mengembalikan User-Agent yang dipakai. */
async function prepare(page: any, browser: any): Promise<string> {
  let version = '135.0.0.0'
  try {
    version = String(await browser.version()).match(/(\d+\.\d+\.\d+\.\d+)/)?.[1] ?? version
  } catch {}
  const platform = process.platform === 'win32' ? 'Windows NT 10.0; Win64; x64' : process.platform === 'darwin' ? 'Macintosh; Intel Mac OS X 10_15_7' : 'X11; Linux x86_64'
  const userAgent = `Mozilla/5.0 (${platform}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${version} Safari/537.36`
  await page.setUserAgent(userAgent)
  await page.setExtraHTTPHeaders({ 'Accept-Language': 'id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7' })
  await page.evaluateOnNewDocument(() => {
    Object.defineProperty(navigator, 'webdriver', { get: () => undefined })
    Object.defineProperty(navigator, 'languages', { get: () => ['id-ID', 'id', 'en-US', 'en'] })
    Object.defineProperty(navigator, 'plugins', { get: () => [1, 2, 3, 4, 5] })
    ;(window as any).chrome = (window as any).chrome || { runtime: {} }
  })
  return userAgent
}

/** Klik checkbox Turnstile: iframe Cloudflare, atau container seukuran widget. */
async function clickTurnstile(page: any): Promise<boolean> {
  try {
    for (const h of await page.$$('iframe[src*="challenges.cloudflare.com"], iframe[src*="turnstile"]')) {
      const box = await h.boundingBox()
      if (box && box.width > 50 && box.height > 30) {
        await page.mouse.click(box.x + 30, box.y + box.height / 2, { delay: 80 + Math.random() * 80 })
        await sleep(1500)
        return true
      }
    }
    for (const h of await page.$$('.cf-turnstile, #turnstile-wrapper, div[id^="cf-chl-widget"], #challenge-stage > div')) {
      const box = await h.boundingBox()
      if (box && box.width > 50 && box.width < 500 && box.height > 30) {
        await page.mouse.click(box.x + 30, box.y + box.height / 2, { delay: 80 + Math.random() * 80 })
        await sleep(1500)
        return true
      }
    }
  } catch {}
  return false
}

/** Gerak kursor + scroll ringan menyerupai manusia. */
async function humanMove(page: any) {
  try {
    const vp = page.viewport() || { width: 1280, height: 800 }
    let x = Math.floor(Math.random() * (vp.width / 2)) + 100
    let y = Math.floor(Math.random() * (vp.height / 2)) + 100
    await page.mouse.move(x, y)
    for (let m = 0; m < 3; m++) {
      const tx = Math.floor(Math.random() * (vp.width - 150)) + 50
      const ty = Math.floor(Math.random() * (vp.height - 150)) + 50
      const cx = (x + tx) / 2 + (Math.random() - 0.5) * 100
      const cy = (y + ty) / 2 + (Math.random() - 0.5) * 100
      for (let i = 1; i <= 12; i++) {
        const t = i / 12
        await page.mouse.move(Math.round((1 - t) * (1 - t) * x + 2 * (1 - t) * t * cx + t * t * tx), Math.round((1 - t) * (1 - t) * y + 2 * (1 - t) * t * cy + t * t * ty))
        await sleep(15 + Math.random() * 10)
      }
      x = tx
      y = ty
      await sleep(100 + Math.random() * 150)
    }
    await page.evaluate(() => window.scrollBy({ top: 150 + Math.random() * 200, behavior: 'smooth' }))
  } catch {}
}

/** Tunggu sampai halaman tantangan ("Just a moment...", Turnstile) hilang. */
async function waitCleared(page: any, maxMs: number): Promise<boolean> {
  const t0 = Date.now()
  while (Date.now() - t0 < maxMs) {
    let challenged = false
    try {
      challenged = await page.evaluate(() => {
        const title = document.title || ''
        const body = document.body ? document.body.innerText : ''
        return /just a moment|attention required/i.test(title) || /checking your browser|verify(ing)? you are human/i.test(body)
      })
    } catch {
      await sleep(1000) // halaman sedang navigasi setelah tantangan lolos
      continue
    }
    if (!challenged) return true
    await humanMove(page)
    await clickTurnstile(page)
    await sleep(1000)
  }
  return false
}

async function run(url: string): Promise<CfSession> {
  const browser = await launch()
  try {
    const page = await browser.newPage()
    const userAgent = await prepare(page, browser)
    await page.goto(url, { waitUntil: 'domcontentloaded', timeout: NAV_TIMEOUT_MS })
    const cleared = await waitCleared(page, CHALLENGE_WAIT_MS)
    const cookies: { name: string; value: string }[] = typeof page.cookies === 'function' ? await page.cookies() : await browser.cookies()
    if (!cleared && !cookies.some(c => c.name === 'cf_clearance')) throw new UpstreamError('gagal melewati tantangan Cloudflare', 403)
    return { cookie: cookies.map(c => `${c.name}=${c.value}`).join('; '), userAgent, at: Date.now() }
  } finally {
    await closeBrowser(browser)
  }
}

/** Jalankan solver (satu per host), simpan sesinya, lalu kembalikan. */
export function solve(url: string): Promise<CfSession> {
  const host = hostOf(url)
  const running = inflight.get(host)
  if (running) return running
  const p = run(url).then(s => {
    sessions.set(host, s)
    return s
  })
  inflight.set(host, p)
  const done = () => void (inflight.get(host) === p && inflight.delete(host))
  p.then(done, done)
  return p
}
