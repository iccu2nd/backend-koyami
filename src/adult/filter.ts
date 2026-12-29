// Filter wajib untuk katalog 18+: tidak ada opsi untuk mematikannya.
// Prinsip: kalau ragu, sembunyikan.
const ALLOWED_TYPES = new Set(['manhwa'])

const BANNED = new RegExp(
  [
    'loli', 'lolicon', 'shota', 'shotacon', 'toddler', 'kids?', 'child(?:ren)?', 'anak(?:-anak)?', 'bocah', 'balita', 'bayi',
    'under ?age', 'di ?bawah umur', 'minors?', 'teen(?:s|age|ager)?', 'remaja', 'abg', 'preteen',
    'school(?: ?(?:girl|boy|life|uniform))?', 'sekolah(?:an)?', 'siswa', 'siswi', 'murid', 'pelajar',
    'sd', 'smp', 'sma', 'smk', 'elementary', 'middle ?school', 'high ?school(?:er)?',
    'gakuen', 'jk', 'jc', 'js', 'joshi ?(?:kou?sei|chuu?gakusei|shou?gakusei)'
  ].map(t => `(?:${t})`).join('|'),
  'i'
)
const BANNED_WORD = new RegExp(`(?<![\\p{L}\\p{N}])(?:${BANNED.source})(?![\\p{L}\\p{N}])`, 'iu')

export interface Screenable {
  slug: string
  title: string
  synopsis: string
  genres: string[]
  type: string | null
}

/** null = lolos; selain itu alasan penolakan. */
export function rejectReason(s: Screenable, blockedSlugs: ReadonlySet<string> = new Set()): string | null {
  if (blockedSlugs.has(s.slug)) return 'diblokir manual'
  if (!s.type || !ALLOWED_TYPES.has(s.type.toLowerCase())) return `format tidak diizinkan (${s.type ?? 'tidak diketahui'})`
  if (!s.genres.length) return 'genre tidak terbaca'
  const hit = [s.slug.replace(/-/g, ' '), s.title, s.synopsis, ...s.genres.map(g => g.replace(/-/g, ' '))].join(' | ').match(BANNED_WORD)
  return hit ? `istilah terlarang: ${hit[0]}` : null
}
