
export function parseTrustProxy(raw: string | undefined): boolean | number | string[] {
  const v = (raw ?? '').trim()
  if (!v) return 1
  if (/^(false|0)$/i.test(v)) return false
  if (/^\d{1,2}$/.test(v)) return Math.max(1, Number(v))
  const list = v.split(',').map(s => s.trim()).filter(Boolean)
  return list.length ? list : 1
}

interface HeaderSink {
  header(name: string, value: string): unknown
}

export function applySecurityHeaders(reply: HeaderSink): void {
  reply.header('x-content-type-options', 'nosniff')
  reply.header('x-frame-options', 'DENY')
  reply.header('referrer-policy', 'no-referrer')
  reply.header('strict-transport-security', 'max-age=15552000; includeSubDomains')
  reply.header('cross-origin-opener-policy', 'same-origin')
  reply.header('permissions-policy', 'camera=(), microphone=(), geolocation=()')
}

export const USER_CONTENT_CSP = "default-src 'none'; sandbox"
