import { AsyncLocalStorage } from 'node:async_hooks'

const store = new AsyncLocalStorage<string[]>()
const real = globalThis.fetch
const clean = (u: string) => u.replace(/((?:key|token|secret|auth|sig)[^=&?]*=)[^&]+/gi, '$1***')

globalThis.fetch = async (input, init) => {
  const log = store.getStore()
  if (!log) return real(input, init)
  const url = clean(input instanceof Request ? input.url : String(input))
  const start = Date.now()
  try {
    const res = await real(input, init)
    const type = res.headers.get('content-type') ?? ''
    const body = /html|json|text/i.test(type) ? await res.clone().text() : ''
    const title = body.match(/<title\b[^>]*>([\s\S]*?)<\/title>/i)?.[1].replace(/\s+/g, ' ').trim().slice(0, 80)
    const extra = [body && `${(Buffer.byteLength(body) / 1024).toFixed(1)} KB`, title && `"${title}"`, res.headers.get('cf-mitigated') && `cf: ${res.headers.get('cf-mitigated')}`, res.redirected && `redirect: ${clean(res.url)}`].filter(Boolean)
    log.push([`${res.status} ${url}`, `${Date.now() - start} ms`, ...extra].join(' · '))
    return res
  } catch (e) {
    log.push(`GAGAL ${url} · ${(e as Error)?.message || e}`)
    throw e
  }
}

export const traced = <T>(log: string[], fn: () => Promise<T>): Promise<T> => store.run(log, fn)
