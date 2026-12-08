/** Aturan Duel Jurus (murni). Dua pemain memilih aksi bersamaan. */
export const MOVES = ['charge', 'attack', 'block', 'ulti', 'counter'] as const
export type Move = (typeof MOVES)[number]
export interface Fighter { hp: number; energy: number; blocks: number }
export const STAKES = [0, 10, 50, 100, 500]
export const MAX_ROUNDS = 20
export const newFighter = (): Fighter => ({ hp: 5, energy: 0, blocks: 0 })

/** Tangkis maksimal 2x beruntun; serang butuh 1 energi; ulti butuh 3. */
export function allowed(f: Fighter, m: Move): boolean {
  if (m === 'attack' || m === 'counter') return f.energy >= 1
  if (m === 'ulti') return f.energy >= 3
  if (m === 'block') return f.blocks < 2
  return true
}

/** Damage sebuah aksi; mode Amarah (nyawa <= 2) menambah 1. */
const power = (f: Fighter, m: Move): number => {
  const base = m === 'ulti' ? 2 : m === 'attack' ? 1 : 0
  return base && f.hp <= 2 ? base + 1 : base
}

function step(me: Fighter, mine: Move, other: Fighter, foe: Move): Fighter {
  let damage = mine === 'counter' || (mine === 'block' && foe === 'attack') ? 0 : power(other, foe)
  if (foe === 'counter') damage += power(me, mine) // seranganku dipantulkan
  const gain = mine === 'charge' || (mine === 'block' && foe === 'attack') ? 1 : 0
  const cost = mine === 'ulti' ? 3 : mine === 'attack' || mine === 'counter' ? 1 : 0
  return { hp: Math.max(0, me.hp - damage), energy: Math.min(5, me.energy - cost + gain), blocks: mine === 'block' ? me.blocks + 1 : 0 }
}

export const resolve = (a: Fighter, am: Move, b: Fighter, bm: Move): [Fighter, Fighter] => [step(a, am, b, bm), step(b, bm, a, am)]

/** null = lanjut; -1 = seri; 0/1 = indeks pemenang. */
export function outcome(a: Fighter, b: Fighter, round: number): number | null {
  if (a.hp > 0 && b.hp > 0 && round < MAX_ROUNDS) return null
  return a.hp === b.hp ? -1 : a.hp > b.hp ? 0 : 1
}
