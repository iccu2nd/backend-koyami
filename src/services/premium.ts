import type { Pool } from 'pg'
import { AppError, ValidationError } from '../core/errors.js'
import { CARDS, FRAMES, THEMES, champFrameRank, isChampFrame } from '../core/premium.js'

export interface StylePatch {
  theme?: string | null
  frame?: string | null
  card?: string | null
  hidePill?: boolean | null
}

export class PremiumService {
  constructor(private readonly pool: Pool) {}

  async setStyle(userId: number, active: boolean, patch: StylePatch): Promise<void> {
    const setPill = typeof patch.hidePill === 'boolean'
    if (setPill) {
      if (!active) throw new AppError(403, 'PREMIUM_REQUIRED', 'Fitur ini khusus Koyami Premium')
      await this.pool.query('UPDATE users SET hide_pill = $2::boolean WHERE id = $1', [userId, patch.hidePill])
    }
    const setTheme = patch.theme !== undefined
    const theme = patch.theme ? String(patch.theme) : null
    if (theme && !(THEMES as readonly string[]).includes(theme)) throw new ValidationError('Tema tidak valid')
    const setFrame = patch.frame !== undefined
    const frame = patch.frame ? String(patch.frame) : null
    const champ = isChampFrame(frame)
    if (frame && !champ && !(FRAMES as readonly string[]).includes(frame)) throw new ValidationError('Frame tidak valid')
    const setCard = patch.card !== undefined
    const card = patch.card ? String(patch.card) : null
    if (card && !(CARDS as readonly string[]).includes(card)) throw new ValidationError('Kartu tidak valid')
    if (!setTheme && !setFrame && !setCard && !setPill) throw new ValidationError('Tidak ada perubahan')
    if (!active && (theme || (frame && !champ))) {
      const { rows } = await this.pool.query('SELECT owned_styles FROM users WHERE id = $1', [userId])
      const owned: string[] = rows[0]?.owned_styles ?? []
      if ((theme && !owned.includes(`theme:${theme}`)) || (frame && !champ && !owned.includes(`frame:${frame}`))) throw new AppError(403, 'PREMIUM_REQUIRED', 'Fitur ini khusus Koyami Plus atau item yang dibeli di Shop')
    }
    if (frame && champ) {
      const { rows } = await this.pool.query('SELECT min(rank)::int AS best FROM season_winners WHERE user_id = $1', [userId])
      const best = Number(rows[0]?.best ?? 99)
      if (best > champFrameRank(frame)) throw new AppError(403, 'FRAME_LOCKED', 'Frame ini hadiah juara season')
    }

    if (card) {
      const { rows } = await this.pool.query('SELECT owned_styles FROM users WHERE id = $1', [userId])
      if (!((rows[0]?.owned_styles ?? []) as string[]).includes(`card:${card}`)) throw new AppError(403, 'CARD_LOCKED', 'Beli kartu ini di Shop dulu')
    }
    if (setCard) await this.pool.query('UPDATE users SET card = $2::text WHERE id = $1', [userId, card])
    if (!setTheme && !setFrame) return

    await this.pool.query(
      `UPDATE users SET
         theme = CASE WHEN $2::boolean THEN $3::text ELSE theme END,
         frame = CASE WHEN $4::boolean THEN $5::text ELSE frame END
       WHERE id = $1`,
      [userId, setTheme, theme, setFrame, frame]
    )
  }
}
