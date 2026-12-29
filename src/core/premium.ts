
export const PREMIUM_XP_MULT = 1.5
export const premiumXp = (base: number): number => Math.ceil(base * PREMIUM_XP_MULT)

export const PREMIUM_COIN_MULT = 1.5
export const premiumCoins = (base: number): number => Math.ceil(base * PREMIUM_COIN_MULT)

export const PREMIUM_SHOP_DISCOUNT = 0.2
export const premiumPrice = (price: number): number => Math.max(1, Math.round(price * (1 - PREMIUM_SHOP_DISCOUNT)))
export const discountable = (kind: string): boolean => kind === 'frame' || kind === 'theme' || kind === 'card'

export const THEMES = ['ocean', 'sakura', 'aurora', 'sunset', 'gold', 'violet'] as const
export const FRAMES = ['sakura', 'momiji', 'kitsune', 'angel', 'coral', 'leopard', 'kelinci', 'mata', 'tangan', 'tengkorak', 'venom', 'gold', 'neon', 'flame', 'ice', 'emerald', 'berry_bunny', 'cat_ears_noir', 'hunny_bunnies', 'lone_wolf', 'lunar_wolf', 'neon_cat_hoodie', 'pochacco', 'ribbon_kitten', 'rose_filigree'] as const
export const CARDS = ['awan', 'sakura', 'kitsune', 'surga', 'laut'] as const
export const CHAMP_FRAMES = ['champ1', 'champ2', 'champ3'] as const
export const isChampFrame = (f: unknown): boolean => (CHAMP_FRAMES as readonly unknown[]).includes(f)
export const champFrameRank = (f: string): number => Number(f.slice(5))

export const visibleFrame = (premium: boolean, frame: unknown, owned: unknown): string => {
  const f = typeof frame === 'string' ? frame : ''
  if (!f) return ''
  const list = Array.isArray(owned) ? (owned as unknown[]) : []
  return premium || isChampFrame(f) || list.includes(`frame:${f}`) ? f : ''
}

export const isPremiumSql = (alias = ''): string => {
  const p = alias ? `${alias}.` : ''
  return `(${p}premium OR (${p}premium_until IS NOT NULL AND ${p}premium_until > now()))`
}
