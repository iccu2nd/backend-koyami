/** Aturan fitur Premium (murni, mudah diuji). */

/** Pengali bonus XP untuk Premium (dibulatkan ke atas per perolehan). */
export const PREMIUM_XP_MULT = 1.5
export const premiumXp = (base: number): number => Math.ceil(base * PREMIUM_XP_MULT)

/** Bonus Coins Premium: hadiah buka app & hari baca x1,5 (dibulatkan ke atas), batas chapter ber-Coins per hari naik jadi 15. */
export const PREMIUM_COIN_MULT = 1.5
export const premiumCoins = (base: number): number => Math.ceil(base * PREMIUM_COIN_MULT)
export const PREMIUM_CHAPTER_PER_DAY = 15

/** Diskon Shop untuk Premium aktif: frame, tema & kartu (paket Premium sendiri tidak didiskon). */
export const PREMIUM_SHOP_DISCOUNT = 0.2
export const premiumPrice = (price: number): number => Math.max(1, Math.round(price * (1 - PREMIUM_SHOP_DISCOUNT)))
export const discountable = (kind: string): boolean => kind === 'frame' || kind === 'theme' || kind === 'card'

/** Id tema profil & frame avatar yang valid (tampilannya digambar di app). */
export const THEMES = ['ocean', 'sakura', 'aurora', 'sunset', 'gold', 'violet'] as const
/** Frame bergambar + animasi (dijual di Shop): sakura, momiji, kitsune. Sisanya (gold, neon, flame, ice, emerald) frame lama yang tetap valid untuk pengguna yang sudah memakainya. */
export const FRAMES = ['sakura', 'momiji', 'kitsune', 'gold', 'neon', 'flame', 'ice', 'emerald'] as const
export const CARDS = ['awan', 'sakura', 'kitsune'] as const
/** Frame hadiah juara season (bukan Premium): champ1 = pernah Top 1, champ2 = pernah Top 2 atau lebih baik, champ3 = pernah Top 3 atau lebih baik. */
export const CHAMP_FRAMES = ['champ1', 'champ2', 'champ3'] as const
export const isChampFrame = (f: unknown): boolean => (CHAMP_FRAMES as readonly unknown[]).includes(f)
/** Peringkat terbaik yang dibutuhkan untuk memakai frame juara: champ1 -> 1, champ2 -> 2, champ3 -> 3. */
export const champFrameRank = (f: string): number => Number(f.slice(5))

/** Frame yang boleh tampil ke orang lain: Premium aktif, frame juara, atau frame yang dibeli di Shop (`owned_styles`). */
export const visibleFrame = (premium: boolean, frame: unknown, owned: unknown): string => {
  const f = typeof frame === 'string' ? frame : ''
  if (!f) return ''
  const list = Array.isArray(owned) ? (owned as unknown[]) : []
  return premium || isChampFrame(f) || list.includes(`frame:${f}`) ? f : ''
}

/** Fragmen SQL "Premium sedang aktif" untuk tabel users (alias opsional): flag permanen ATAU langganan belum habis. */
export const isPremiumSql = (alias = ''): string => {
  const p = alias ? `${alias}.` : ''
  return `(${p}premium OR (${p}premium_until IS NOT NULL AND ${p}premium_until > now()))`
}
