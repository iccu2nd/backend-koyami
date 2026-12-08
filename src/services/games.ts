import type { Pool } from 'pg'
import { allowed, MOVES, newFighter, outcome, resolve, STAKES, type Fighter, type Move } from '../core/duel.js'
import { AppError } from '../core/errors.js'
import { inTx, postCoins } from './coins.js'
import type { Hub } from './hub.js'

const TURN_MS = 10_000
/** Batas total taruhan per pemain per 24 jam. */
const DAILY_LIMIT = 2000

interface Match { id: number; ids: [number, number]; names: string[]; stake: number; f: Fighter[]; moves: (Move | null)[]; round: number; deadline: number; last: Move[] | null; timer?: NodeJS.Timeout }

/** Matchmaking & pertandingan di memori (satu instance server); taruhan ditahan (escrow) di database. */
export class GameService {
  private readonly queue = new Map<number, number>() // stake -> userId
  private readonly invites = new Map<string, { stake: number; until: number }>()
  private readonly playing = new Map<number, Match | null>() // null = sedang disiapkan
  private readonly chars = new Map<number, number>()
  private readonly emoted = new Map<number, number>()
  private sweeper?: NodeJS.Timeout

  constructor(private readonly pool: Pool, private readonly hub: Hub) {}

  start(): void {
    const run = () => void this.sweep().catch(() => undefined)
    run()
    this.sweeper = setInterval(run, 300_000)
    this.sweeper.unref()
  }

  stop(): void {
    clearInterval(this.sweeper)
    for (const m of this.playing.values()) clearTimeout(m?.timer)
  }

  /** Kembalikan taruhan pertandingan yang terbengkalai (mis. server restart). */
  private async sweep(): Promise<void> {
    const { rows } = await this.pool.query(`SELECT id, p1, p2, stake FROM game_matches WHERE status = 'active' AND created_at < now() - interval '5 minutes'`)
    for (const r of rows) await this.settle(Number(r.id), [r.p1, r.p2], Number(r.stake), -1)
  }

  async handle(me: number, msg: Record<string, unknown>): Promise<void> {
    try {
      const stake = Number(msg.stake), peer = Number(msg.peer)
      switch (msg.a) {
        case 'sync': return await this.sync(me)
        case 'queue': return await this.join(me, stake)
        case 'cancel': return this.leaveQueue(me)
        case 'invite': return await this.invite(me, peer, stake)
        case 'accept': return await this.accept(me, peer)
        case 'decline':
          if (this.invites.delete(`${peer}:${me}`)) this.error(peer, 'Tantangan ditolak')
          return
        case 'move': return this.move(me, msg.move as Move, Number(msg.round))
        case 'char':
          if ([0, 1, 2].includes(Number(msg.n)) && !this.playing.has(me)) this.chars.set(me, Number(msg.n))
          return
        case 'emote': {
          const m = this.playing.get(me), n = Number(msg.n)
          if (!m || ![0, 1, 2, 3].includes(n) || Date.now() - (this.emoted.get(me) ?? 0) < 2000) return
          this.emoted.set(me, Date.now())
          for (const id of m.ids) this.hub.emit(id, { t: 'game', e: 'emote', n, mine: id === me })
          return
        }
        case 'leave': {
          const m = this.playing.get(me)
          if (m) await this.finish(m, m.ids[0] === me ? 1 : 0)
        }
      }
    } catch (e) {
      this.error(me, e instanceof AppError ? e.message : 'Gagal, coba lagi')
    }
  }

  leaveQueue(me: number): void {
    for (const [s, id] of this.queue) if (id === me) this.queue.delete(s)
    for (const k of this.invites.keys()) if (k.startsWith(`${me}:`)) this.invites.delete(k)
  }

  private error(id: number, message: string): void {
    this.hub.emit(id, { t: 'game', e: 'error', message })
  }

  private async check(id: number, stake: number): Promise<void> {
    if (!STAKES.includes(stake)) throw new AppError(400, 'BAD_STAKE', 'Taruhan tidak valid')
    if (this.playing.has(id)) throw new AppError(409, 'BUSY', 'Masih dalam pertandingan')
    if (!stake) return
    const { rows } = await this.pool.query(
      `SELECT u.coins, (SELECT coalesce(sum(stake), 0) FROM game_matches WHERE (p1 = u.id OR p2 = u.id) AND status <> 'refunded' AND created_at > now() - interval '1 day') AS used
         FROM users u WHERE u.id = $1`, [id])
    if (Number(rows[0]?.coins ?? 0) < stake) throw new AppError(402, 'INSUFFICIENT_COINS', 'Coins tidak cukup')
    if (Number(rows[0].used) + stake > DAILY_LIMIT) throw new AppError(429, 'BET_LIMIT', 'Batas taruhan harian tercapai')
  }

  private async join(me: number, stake: number): Promise<void> {
    await this.check(me, stake)
    this.leaveQueue(me)
    const other = this.queue.get(stake)
    if (other == null) {
      this.queue.set(stake, me)
      return this.hub.emit(me, { t: 'game', e: 'waiting' })
    }
    this.queue.delete(stake)
    await this.begin(other, me, stake)
  }

  private async invite(me: number, peer: number, stake: number): Promise<void> {
    await this.check(me, stake)
    const [a, b] = me < peer ? [me, peer] : [peer, me]
    const { rows } = await this.pool.query(
      `SELECT coalesce(nullif(u.display_name, ''), u.username) AS name FROM friendships f JOIN users u ON u.id = $3 WHERE f.accepted AND f.user_a = $1 AND f.user_b = $2`, [a, b, me])
    if (!rows[0]) throw new AppError(403, 'NOT_FRIEND', 'Hanya bisa menantang teman')
    if (!this.hub.isOnline(peer)) throw new AppError(409, 'OFFLINE', 'Temanmu sedang offline')
    this.leaveQueue(me)
    this.invites.set(`${me}:${peer}`, { stake, until: Date.now() + 30_000 })
    this.hub.emit(peer, { t: 'game', e: 'invite', peer: me, name: String(rows[0].name), stake })
    this.hub.emit(me, { t: 'game', e: 'waiting' })
  }

  private async accept(me: number, peer: number): Promise<void> {
    const inv = this.invites.get(`${peer}:${me}`)
    if (!inv || inv.until < Date.now()) throw new AppError(410, 'EXPIRED', 'Tantangan sudah kedaluwarsa')
    await this.check(me, inv.stake)
    if (!this.invites.delete(`${peer}:${me}`)) return
    await this.begin(peer, me, inv.stake)
  }

  private async begin(a: number, b: number, stake: number): Promise<void> {
    if (a === b || this.playing.has(a) || this.playing.has(b)) throw new AppError(409, 'BUSY', 'Pemain sedang bertanding')
    this.leaveQueue(a)
    this.leaveQueue(b)
    this.playing.set(a, null).set(b, null)
    try {
      const { id, names } = await inTx(this.pool, async c => {
        const ins = await c.query('INSERT INTO game_matches (p1, p2, stake) VALUES ($1, $2, $3) RETURNING id', [a, b, stake])
        const id = Number(ins.rows[0].id)
        // urutan kunci tetap (id kecil dulu) supaya tidak deadlock
        if (stake) for (const u of [a, b].sort((x, y) => x - y)) await postCoins(c, u, -stake, 'bet', `duel:${id}`, 'Taruhan Duel Jurus')
        const { rows } = await c.query(`SELECT id, coalesce(nullif(display_name, ''), username) AS name FROM users WHERE id IN ($1, $2)`, [a, b])
        return { id, names: [a, b].map(u => String(rows.find(r => Number(r.id) === u)?.name ?? 'Pemain')) }
      })
      const m: Match = { id, ids: [a, b], names, stake, f: [newFighter(), newFighter()], moves: [null, null], round: 1, deadline: 0, last: null }
      this.playing.set(a, m).set(b, m)
      this.nextTurn(m)
    } catch (e) {
      this.playing.delete(a)
      this.playing.delete(b)
      for (const u of [a, b]) this.error(u, 'Pertandingan batal (cek saldo kedua pemain)')
    }
  }

  private view(m: Match, i: number) {
    return {
      t: 'game' as const, e: 'state', round: m.round, stake: m.stake, ms: Math.max(0, m.deadline - Date.now()),
      me: m.f[i], foe: m.f[1 - i], foeName: m.names[1 - i], meChar: this.chars.get(m.ids[i]) ?? 0, foeChar: this.chars.get(m.ids[1 - i]) ?? 0, picked: m.moves[i],
      lastMe: m.last?.[i] ?? null, lastFoe: m.last?.[1 - i] ?? null
    }
  }

  private push(m: Match): void {
    m.ids.forEach((id, i) => this.hub.emit(id, this.view(m, i)))
  }

  private nextTurn(m: Match): void {
    m.moves = [null, null]
    m.deadline = Date.now() + TURN_MS
    clearTimeout(m.timer)
    m.timer = setTimeout(() => this.reveal(m), TURN_MS)
    this.push(m)
  }

  private async sync(me: number): Promise<void> {
    const m = this.playing.get(me)
    if (m) this.hub.emit(me, this.view(m, m.ids.indexOf(me)))
    else this.hub.emit(me, { t: 'game', e: 'idle' })
  }

  private move(me: number, move: Move, round: number): void {
    const m = this.playing.get(me)
    if (!m || round !== m.round) return
    const i = m.ids.indexOf(me)
    if (m.moves[i] || !MOVES.includes(move) || !allowed(m.f[i], move)) return
    m.moves[i] = move
    this.hub.emit(me, this.view(m, i))
    if (m.moves[0] && m.moves[1]) this.reveal(m)
  }

  private reveal(m: Match): void {
    clearTimeout(m.timer)
    const on = m.ids.map(id => this.hub.isOnline(id))
    if (!on[0] || !on[1]) return void this.finish(m, on[0] ? 0 : on[1] ? 1 : -1).catch(() => undefined)
    // tidak memilih = mengisi energi
    const [x, y] = m.moves.map(v => v ?? 'charge') as [Move, Move]
    m.f = resolve(m.f[0], x, m.f[1], y)
    m.last = [x, y]
    const end = outcome(m.f[0], m.f[1], m.round)
    if (end != null) return void this.finish(m, end).catch(() => undefined)
    m.round++
    this.nextTurn(m)
  }

  /** winner: 0/1 = indeks pemenang, -1 = seri (taruhan kembali). */
  private async finish(m: Match, winner: number): Promise<void> {
    clearTimeout(m.timer)
    if (this.playing.get(m.ids[0]) !== m) return
    m.ids.forEach(id => this.playing.delete(id))
    let paid = true
    await this.settle(m.id, m.ids, m.stake, winner).catch(() => { paid = false }) // gagal -> sweep mengembalikan taruhan
    m.ids.forEach((id, i) => {
      this.hub.emit(id, this.view(m, i))
      const result = !paid ? 'pending' : winner < 0 ? 'draw' : winner === i ? 'win' : 'lose'
      this.hub.emit(id, { t: 'game', e: 'end', result, stake: m.stake })
    })
  }

  private async settle(id: number, ids: (number | null)[], stake: number, winner: number): Promise<void> {
    await inTx(this.pool, async c => {
      const win = winner < 0 ? null : ids[winner]
      const up = await c.query(`UPDATE game_matches SET status = $2, winner = $3 WHERE id = $1 AND status = 'active' RETURNING id`, [id, winner < 0 ? 'refunded' : 'done', win])
      if (!up.rows.length || !stake) return // sudah diselesaikan
      if (win != null) await postCoins(c, win, stake * 2, 'betwin', `duel:${id}`, 'Menang Duel Jurus')
      else for (const u of ids.filter((v): v is number => v != null).sort((x, y) => x - y)) await postCoins(c, u, stake, 'betrefund', `duel:${id}`, 'Taruhan duel dikembalikan')
    })
  }
}
