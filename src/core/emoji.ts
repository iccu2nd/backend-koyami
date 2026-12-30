import { ValidationError } from './errors.js'

/** Validasi reaksi: tepat berupa emoji, atau kosong (= cabut). */
export function cleanEmoji(emoji: unknown): string {
  const e = String(emoji ?? '').trim()
  if (e && (e.length > 16 || !/\p{Extended_Pictographic}|\p{Regional_Indicator}|\u20e3/u.test(e) || /[A-Za-z\s<>]/.test(e))) throw new ValidationError('Reaksi harus berupa satu emoji')
  return e
}
