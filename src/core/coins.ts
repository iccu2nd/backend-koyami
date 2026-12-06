/** Aturan Coins (murni, mudah diuji). Coins hanya bertambah dari owner (panel admin) dan dari Coins yang dibagikan pengguna lain lewat giveaway. */

/** Batas saldo (aman untuk angka JS & bigint). */
export const MAX_COINS = 1_000_000_000_000

/** Jenis catatan di buku besar (`daily`, `readday`, `streak`, `season` tidak lagi diberikan, tetap ada karena riwayat lama memuatnya). */
export const COIN_KINDS = ['daily', 'readday', 'streak', 'season', 'purchase', 'admin', 'refund', 'give', 'giveclaim', 'giverefund'] as const
export type CoinKind = (typeof COIN_KINDS)[number]
