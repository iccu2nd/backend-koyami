# Koyami Backend

REST API (Node 22 + TypeScript + Fastify) untuk aplikasi Koyami: agregator komik dari **Shinigami**, **Lumos**, dan **Kiryuu** dengan format data seragam, fallback otomatis antar provider, cache Redis (stale-while-revalidate), dan PostgreSQL sebagai data utama. Dokumentasi interaktif di `/docs`.

## Jalankan

```bash
# Docker (API + PostgreSQL + Redis)
cp .env.example .env     # isi POSTGRES_PASSWORD & JWT_SECRET
docker compose up -d --build   # API di :3000, dokumentasi di /docs

# Lokal tanpa Docker
cp .env.example .env     # aktifkan DATABASE_URL & REDIS_URL di bagian bawah
npm install && npm run build && npm start
```

Push realtime (opsional): isi `FIREBASE_SERVICE_ACCOUNT` dengan JSON service account Firebase (mentah atau base64). Tiap chapter baru dikirim sebagai pesan data FCM ke topic `s_<sha1(seriesId)[0..24]>`; aplikasi subscribe otomatis untuk komik di bookmark. Kosong = push nonaktif.

Migration berjalan otomatis saat start (`npm run migrate` untuk manual). Env wajib: `DATABASE_URL`, `REDIS_URL` (di compose diisi otomatis), `JWT_SECRET` (produksi). `/docs` (Swagger) mati di produksi (`NODE_ENV=production`); aktifkan dengan `ENABLE_DOCS=1`. Opsional `TRUST_PROXY` (jumlah reverse proxy tepercaya, default `1`; jangan dikosongkan ke `true`). Pengaturan lain (TTL, rate limit, warmer) ada di `src/config.ts`.

| Perintah | Fungsi |
|---|---|
| `npm test` | unit test (`TEST_DATABASE_URL=... npm test` untuk tes integrasi DB) |
| `npm run typecheck` | cek tipe tanpa build |
| `npm run smoke [provider]` | uji ke situs asli: latest → search → detail → chapter |

## Deploy

**Server / container apa pun:** jalankan `docker compose up -d --build` (butuh Docker + plugin compose), atau build `Dockerfile` sendiri dengan `DATABASE_URL`, `REDIS_URL`, `JWT_SECRET` dari environment. API mendengarkan di `PORT` (default 3000); `GET /health` untuk health check. Pasang reverse proxy/HTTPS pilihanmu di depannya (Android memblokir HTTP polos untuk APK). Update: tarik kode baru lalu `docker compose up -d --build`; data aman di volume `pgdata`.

**Vercel (serverless):** `api/index.js` + `vercel.json`; mode serverless aktif otomatis (`VERCEL=1`): tanpa timer latar/warmer, tanpa migrate saat runtime. Butuh PostgreSQL terkelola (URL *pooled*, akhiri `?sslmode=verify-full`) dan Redis (`rediss://...`). Isi `DATABASE_URL`, `REDIS_URL`, `JWT_SECRET` (centang Production **dan Build**, karena build menjalankan migrate). Server biasa lebih cepat karena L1 cache, warmer, dan prefetch aktif.

## Endpoint (`/v1`)

| Endpoint | Fungsi |
|---|---|
| `GET /search?q&page&limit&provider` | cari di semua provider |
| `GET /latest?page&limit&provider&type` | update terbaru (`type` = comic/manga/novel) |
| `GET /popular?days=7&page&limit` | populer = paling banyak dibuka lewat API ini |
| `GET /recommended` | rating tertinggi, lalu terbaru |
| `GET /genres`, `GET /genres/:slug/series?sort&type&status` | genre & seri per genre (`sort`: latest/popular/rating/az) |
| `GET /series/:id` | detail + chapter |
| `GET /chapters/:id` | gambar chapter + `imageHeaders` (referer wajib untuk provider tertentu) |
| `GET /announcements` | pengumuman aktif (maks. 5) |
| `GET /popups` | popup saat aplikasi dibuka (aktif, maks. 5); diatur lewat `POST/GET/DELETE /admin/popups` |
| `GET /providers`, `GET /health` | status provider/breaker, cek PostgreSQL & Redis |

Id unified: `<provider>:<id asli>` (`shinigami:<uuid>`, `lumos:<slug>`; `kiryuu:<slug>`; chapter Lumos/Kiryuu `<provider>:<slug>:<chapter-slug>`). Sukses `{ data, meta }`, error `{ error: { code, message } }`.

### Akun, profil, komunitas
- **Login:** hanya Google (`POST /auth/google`, `GET /auth/me`, `GET /auth/config`); tanpa login = pengunjung (data hanya di perangkat). JWT HS256 90 hari. Isi `GOOGLE_CLIENT_ID` (client type *Web*; buat juga client *Android* untuk `id.koyami.app` + SHA-1 keystore rilis yang tetap).
- **Profil:** `PATCH /auth/me` (`displayName` ≤30, `username` sekali per 7 hari → `429 USERNAME_COOLDOWN`, `bio` ≤150 & 3 baris); avatar JPEG ≤300 KB lewat `PUT/DELETE /auth/me/avatar`, publik `GET /users/:id/avatar?v=`; profil publik `GET /users/:id`; hapus akun `DELETE /auth/me?confirm=HAPUS`.
- **XP & level:** aturan di `src/core/xp.ts` (baca +40, komentar +5, pustaka +3, buka harian +5, disukai +1; batas harian WIB). App melapor `POST /xp/event {type: read|bookmark|daily, ref}`; peringkat season (60 hari ≈ 2 bulan, Season 1 mulai 1 Des 2026 00.00 WIB) `GET /xp/leaderboard`; `?scope=all` = papan level sepanjang waktu (urut total XP, tanpa reset). Respons memuat `season` (nomor season berjalan); tiap entri memuat `level`, `xp` (total), dan `weekXp` (= XP season berjalan, nama dipertahankan demi app lama). **Streak membaca:** hari WIB tempat pengguna membaca ≥1 chapter dicatat di `read_days` (migrasi 030); `POST /xp/event` dan `GET /xp/streak` mengembalikan `{current, readToday}` (streak masih hidup bila kemarin membaca dan hari ini belum).
- **Komentar:** `GET/POST /comments` (target `s:<id seri>` / `c:<id chapter>`, ≤1000 karakter, 10/menit per IP), balasan 1 tingkat, vote `PUT /comments/:id/vote`, riwayat `GET /comments/mine`, lapor `POST /comments/:id/report` (login; satu laporan per pelapor, tabel `comment_reports` migrasi `044`, ikut terhapus bersama komentarnya). **Stiker komentar** (migrasi `048`): katalog publik `GET /stickers` → `[{ id, url }]` (hanya URL https, terbaru dulu, ETag + cache 30 dtk, maks. 500). Komentar dikirim dengan `stickerId` (teks boleh kosong bila ada stiker); server mengambil URL dari katalog dan menyimpannya sebagai teks di `comments.sticker_url`, jadi tidak ada file/gambar yang disimpan dan menghapus stiker dari katalog tidak merusak komentar lama. Item komentar memuat `sticker` (URL atau `null`). Admin (owner): `POST /admin/stickers {url}` (validasi: https, tanpa kredensial, host domain publik, ≤500 karakter, duplikat ditolak) dan `DELETE /admin/stickers/:id`. Balasan komentar dan balasan chat dikirim sebagai push data-only (`commentreply` / `chatreply`) ke topic pribadi `u_<id>`.
- **Global Chat:** `GET /chat` (publik, 200 pesan terakhir lama→baru), `POST /chat` (login, 1–500 karakter; `replyTo` opsional = id pesan yang dibalas, kutipan disimpan di kolom `reply_*` lewat migrasi `032_chat_reply.sql`), `POST /chat/:id/report` (login; satu laporan per pelapor, tersimpan di `chat_reports` migrasi `043`, ikut terhapus bersama pesannya), `DELETE /chat/:id` (milik sendiri; owner bebas). **Pesan tersemat** (migrasi `076`, satu pesan): `GET /chat/pin` (publik → `{messageId, body, sticker, userId, userName, pinnedAt}` atau `null`), `PUT /chat/:id/pin` (owner; menggantikan sematan lama), `DELETE /chat/pin` (owner). Disimpan sebagai salinan di `chat_pin` sehingga tetap tampil walau pesan aslinya terpangkas; bila pesan aslinya dihapus, sematan ikut lepas. Perubahan sematan memicu siaran `{t:'chat'}` yang sama. **Realtime:** `GET /v1/ws?token=<jwt>` (WebSocket, hanya server biasa, bukan serverless; `token` opsional — tanpa token = tamu yang hanya menerima siaran chat publik). Server mengirim `{t:'chat'}` ke semua koneksi tiap ada pesan baru/dihapus/giveaway berubah, dan `{t:'dm'|'read'|'del'}` ke penerima chat pribadi; app lalu mengambil ulang lewat REST (polling tetap sebagai cadangan bila socket putus). Tabel `chat_messages` otomatis dipangkas ke 200 baris tiap ada pesan baru (migrasi `031_chat.sql`). **Giveaway Coins** (migrasi `063`, khusus Premium): `POST /giveaways {total, winners (1–100), mode: equal|rank, message?}` memotong Coins pengirim dan memasang kartu di chat (`giveaway` pada item chat), `POST /giveaways/:id/claim` (satu akun satu kali; `equal` = rata, `rank` = pengambil pertama paling banyak lalu menurun; pengirim tidak bisa mengambil miliknya), `GET /giveaways/:id` (daftar pengambil + `mine`). Sisa yang tidak diambil dalam 24 jam dikembalikan ke pengirim (disapu tiap `GET /chat`, maks. sekali per 30 dtk).
- **Riwayat baca & pustaka:** `PUT /reading`, `GET /users/:id/reading`, `POST /library/sync` (maks. 1500 seri/akun; entri memuat `folder` = id folder atau `null`, balasan memuat `folders`). **Folder bookmark:** `POST /library/folders` (maks. 30, nama ≤30 karakter dan unik tanpa beda huruf besar/kecil → `409`), `PATCH/DELETE /library/folders/:id`; menghapus folder mengembalikan komiknya ke "Tanpa Folder" (migrasi `047`).
- **Notifikasi:** `GET /notifications/unread` → `{ count, notif, info }`, `POST /notifications/read?kind=notif|info|all`.
- **Coins & Shop** (migrasi `052`): Coins = mata uang dalam app, alat bayar di Shop. Saldo `users.coins` (tidak bisa minus) muncul di `GET /auth/me` sebagai `coins`; **setiap** perubahan saldo tercatat di buku besar `coin_transactions`. Batas saldo ada di `src/core/coins.ts`:
  - **Cara dapat** (angka di `COIN_REWARDS` / `streakBonus`, `src/core/coins.ts`): buka app harian `daily` +2; chapter pertama yang dibaca hari itu `readday` +4 (hari WIB); tiap chapter yang selesai dibaca `chapter` acak +3 s/d +5 (Premium x1,5), sekali per chapter dan **tanpa batas harian**, dilaporkan app lewat `POST /xp/event {type:'readdone', ref}` hanya bila chapter digulir manual (auto-scroll tidak dihitung) dan halamannya tidak dilompati; server menolak `readdone` tanpa `read` sebelumnya atau bila selisihnya < `CHAPTER_COIN_MIN_SECS`; bonus streak membaca `streak` (tiap kelipatan 7 hari +25, tiap kelipatan 30 hari +100); juara season Top 3 `season` (+300 / +200 / +100, dikredit otomatis saat season dibekukan). Semuanya sekali per hari/season/chapter dan idempotent lewat indeks unik buku besar (`POST /xp/event` mengembalikan `coins` = Coins yang baru didapat). Selain itu dari owner (panel admin, `PATCH /admin/users/:id/coins`) dan giveaway pengguna lain (`give` / `giveclaim`).
  - `GET /coins` (saldo + aturan), `GET /coins/history?limit&before` (riwayat; `next` = kursor halaman berikutnya).
  - `GET /shop` (katalog aktif; dengan login memuat `coins` dan `owned` per item), `POST /shop/buy {itemId, requestId?}`, `GET /shop/purchases`. Jenis item: `premium` (payload `{days}`, masa Premium menumpuk), `frame` / `theme` (payload `{id}`, dimiliki permanen dan boleh dipakai tanpa Premium lewat `PATCH /auth/me/style`; disimpan di `users.owned_styles` sebagai `frame:<id>` / `theme:<id>`). Harga selalu dari server. Saldo kurang → `402 INSUFFICIENT_COINS`; sudah punya → `409`. Pembelian = satu transaksi database (kunci akun → potong saldo → terapkan efek → catat riwayat), jadi gagal di tengah tidak menagih. Kirim `requestId` unik per tap supaya tap ganda/retry tidak menagih dua kali (`duplicate: true`).
  - **Frame bergambar (migrasi `054`):** `sakura` 200 (RARE), `momiji` 350 (EPIC), `kitsune` 600 (LEGENDARY); migrasi `073` menambah `angel` 900 dan `coral` 800 (LEGENDARY) beserta kartu profil `surga` 1100 dan `laut` 1000. Migrasi `090` menambah frame gambar `leopard` 400, `kelinci` 450, `mata` 700, `tangan` 800, `tengkorak` 900, `venom` 1000. `oni` & `crown` dihapus (migrasi `055`). Digambar & dianimasikan di app (`ProfileFrames.kt`); id valid ada di `FRAMES` (`src/core/premium.ts`). Frame lama (`gold`, `neon`, `flame`, `ice`, `emerald`) tetap valid untuk yang sudah memakainya.
  - **Owner:** `PATCH /admin/users/:id/coins {balance | delta, note?}`, `GET /admin/shop/items`, `PUT /admin/shop/items/:id` (buat/ubah, termasuk harga), `DELETE /admin/shop/items/:id` (menonaktifkan, riwayat tetap utuh).
- **Verified:** email di `OWNER_EMAILS` otomatis verified + akses admin saat masuk Google.

### Admin
Aktif bila `ADMIN_TOKEN` diisi (tidak tampil di `/docs`, 10 request/menit): pengumuman (`POST/DELETE /admin/announcements`, header `x-admin-token`) dan moderasi pengguna/komentar/seri untuk owner (`/admin/users`, `/admin/comments`, ...). Akun owner tidak bisa diblokir/dibisukan/dihapus. Paksa keluar sesi: `POST /admin/users/:id/logout` (satu user) dan `POST /admin/logout-all` (semua user; admin pemanggil tetap masuk, kirim `{"includeSelf":true}` untuk ikut keluar).

## Manajemen storage database (200 MB)

Batas kapasitas dibaca dari `pg_database_size` (tabel + indeks + TOAST) dan dibandingkan dengan `STORAGE_LIMIT_MB` (default 200, hitungan desimal agar konservatif). Kapasitas fisik tetap terbatas: sistem ini memperlambat pertumbuhan, membuang data yang bisa diturunkan ulang, dan memperingatkan lebih awal, bukan membuat database tanpa batas.

| Level | Pemakaian | Tindakan otomatis |
|---|---|---|
| ok / notice | < 80% | crawler penuh; cache chapter seri yang tak dibuka 90/60 hari dibersihkan |
| warning | 80% | crawler ringan (3 halaman, tanpa seed), enrich 50%, batas unggahan foto profil 50%, seri usang 120 hari dibersihkan, peringatan |
| high | 90% | crawler mati, chapter hanya diperbarui untuk seri yang sudah punya chapter, batas unggahan 25%, seri usang 60 hari dibersihkan |
| critical | 95% | tulis katalog dihentikan, unggahan foto profil ditolak (HTTP 507), cache chapter dikosongkan bila `VACUUM FULL` tak muat, `/health` berstatus `degraded` |

Akun, bookmark, pustaka, riwayat baca, total XP, komentar, chat, dan foto profil pengguna tidak pernah dihapus otomatis. Penulisan data akun tetap berjalan di semua level (cadangan 5%). Pembersihan hanya menyentuh data yang bisa diambil ulang dari sumber: chapter seri yang tak dibuka/disimpan siapa pun, seri yang sudah lama hilang dari sumber, statistik view lama, laporan chapter rusak, pengumuman kedaluwarsa, dan buku besar `xp_events` yang lebih tua dari 30 hari (hanya catatan anti-dobel XP; total XP, level, dan streak tetap).

Penghematan permanen: crawler dan enrich hanya menyimpan metadata seri + genre (daftar chapter hanya disimpan untuk seri yang dibuka pengguna, dipanaskan warmer, atau dipantau push); upsert katalog tidak menulis ulang baris yang tak berubah (jeda 10 menit untuk `last_seen_at`); foto profil identik tidak ditulis ulang; indeks `series_norm_title_idx` yang redundan dihapus; autovacuum tabel panas dipercepat (migrasi 038).

Fitur yang dihapus karena membengkakkan database dan tidak cukup berguna (migrasi 039): stiker (tabel `stickers`, endpoint `/stickers/*`; pesan yang hanya berisi stiker diganti `[stiker dihapus]`), background header profil (kolom `header_*`, `/auth/me/header`, `/users/:id/header`), foto profil GIF (unggahan baru ditolak; GIF lama tetap tampil), dan pembelian Premium (`/premium/plans`, `/premium/orders*`, tabel `premium_orders` dihapus bila tak ada pesanan lunas, kalau ada riwayat lunas tabelnya dipertahankan). Premium kini diberikan admin dan hanya membuka badge, bonus XP, tema, dan frame (`PATCH /auth/me/style`).

### Penghematan jangka panjang (migrasi 042)

Di database ini ukuran *index* lebih besar dari datanya, jadi yang dihemat adalah index dan penulisan ulang baris:

- `chapters_ref_idx` (btree teks panjang) diganti indeks **hash** ±3x lebih kecil; `chapters_series_number_idx` dan `series_needs_detail_idx` (salinan penuh indeks lain) dihapus. Tiap chapter kini punya 3 entri indeks, bukan 4 yang lebar.
- Upsert katalog hanya menyentuh `last_seen_at` sekali per **3 hari** (dulu tiap 10 menit, jadi crawler 6 jam sekali menulis ulang SEMUA baris seri beserta semua indeksnya). Seri yang benar-benar berubah (chapter baru, judul, cover) tetap langsung diperbarui.
- Retensi lebih pendek untuk data yang bisa diturunkan ulang: statistik view 35 hari, ledger XP 30 hari (tidak pernah memotong season yang sedang berjalan), cache chapter seri yang tak dibuka 21/14/7/3/1 hari (ok/notice/warning/high/critical).
- **Compact**: VACUUM biasa tidak mengecilkan indeks. Maintenance otomatis menjalankan `REINDEX` per indeks (terkecil dulu, hanya bila sisa kapasitas cukup untuk salinan barunya): sekali setelah upgrade, tiap 14 hari, dan tiap 24 jam saat level warning ke atas. Manual: `POST /v1/admin/storage/maintain {"mode":"compact"}`.
- Ramalan "kritis ±N jam" memakai tren 12 jam terakhir, bukan rata-rata sejak awal, jadi lonjakan crawler yang sudah mendatar tidak terbaca sebagai pertumbuhan permanen.

### Pindah database / naik paket

Ukuran batas hanya dari env `STORAGE_LIMIT_MB`; naik paket = ubah angka itu. Pindah host:

1. `npm run backup` di server lama (atau `GET /v1/admin/storage/export`).
2. Isi `DATABASE_URL` baru, jalankan API sekali: semua migrasi membuat skema otomatis di database kosong.
3. `npm run restore -- backups/koyami-....ndjson.gz` mengisi data pengguna. Katalog komik tidak perlu dipindah: crawler mengisinya lagi sendiri.

Pemantauan: pemeriksaan tiap menit, level + ramalan waktu menuju kritis (sampel per jam), peringatan ke log, riwayat `storage_events`. Pembersihan rutin tiap 6 jam (tiap 30 menit saat level warning ke atas).

| Endpoint admin (owner JWT atau `x-admin-token`) | Fungsi |
|---|---|
| `GET /v1/admin/storage` | pemakaian, level, kebijakan aktif, tabel terbesar, indeks terbesar, pemakaian blob, ramalan, daftar backup |
| `GET /v1/admin/storage/events` | riwayat level, pembersihan, backup |
| `POST /v1/admin/storage/maintain` `{mode: "auto"\|"aggressive"\|"compact"}` | jalankan pembersihan sekarang; `compact` = pembersihan + bangun ulang indeks (mengecilkan file) |
| `POST /v1/admin/storage/backups` | buat backup sekarang |
| `GET /v1/admin/storage/export` | backup langsung diunduh (juga untuk serverless) |
| `GET /v1/internal/storage/cron` | cron Vercel (header `Authorization: Bearer $CRON_SECRET`) |
| `GET /v1/internal/champions/cron` | cron Vercel harian (00.05 WIB), header sama: membekukan Top 3 season yang baru selesai (bila ada) + kirim push juara |

Backup: tiap 24 jam ke `BACKUP_DIR` (snapshot konsisten, NDJSON gzip, diverifikasi setelah ditulis, simpan 7 harian + 4 mingguan). Isinya data pengguna dan kurasi admin (users termasuk foto, komentar, vote, XP, streak, riwayat, pustaka, pengumuman, gambar chapter hasil perbaikan); katalog komik tidak dicadangkan karena bisa diambil ulang. Volume Docker ikut server yang sama, jadi unduh salinan ke luar server secara berkala (`/admin/storage/export`). Serverless tidak punya disk tetap: pakai endpoint export dari cron eksternal. Manual: `npm run backup`. Pulihkan ke database kosong atau yang sudah ada (hanya mengisi baris yang hilang, tidak menimpa): `npm run restore -- backups/koyami-AAAAMMDD-JJMMDD.ndjson.gz`.

## Cara kerja singkat
- **Cache:** L1 di memori + Redis, stale-while-revalidate + singleflight; Redis mati = cache dilewati, API tetap jalan. Respons gzip + ETag + `Cache-Control`/`s-maxage`. Rate limit di memori (300/menit per IP).
- **Fallback:** list memanggil semua provider paralel dan hanya menunggu provider lambat `listGraceMs`; detail/chapter yang gagal dicari di provider lain (judul ternormalisasi, chapter dicocokkan lewat nomor). Circuit breaker per provider (5 gagal → buka 30 dtk). Tanpa Redis, detail dilayani dari PostgreSQL.
- **Warmer** (server biasa): mengisi cache/DB berkala, crawl katalog genre, prefetch chapter berikutnya.
- **Database:** `migrations/*.sql` transaksional dengan advisory lock; pool 10 (Vercel 2), `statement_timeout` 8 dtk. Jangan ubah nama/isi migration yang sudah dijalankan.
- **Shinigami:** domain situs & API ditulis langsung di `src/providers/shinigami.ts` (`BASE`, `API`).
- **Kiryuu:** scraping HTML (tanpa browser headless), prioritas terendah. Domain lewat env `KIRYUU_BASE` (default `https://v8.kiryuu.to`). Bila Cloudflare menampilkan tantangan, isi `KIRYUU_COOKIE` (`cf_clearance=...`) dan `KIRYUU_UA` (User-Agent browser yang sama). Pencarian menggabungkan (1) modal `admin-ajax.php?action=search` (nonce dari beranda; hasil paling relevan), (2) katalog Advanced Search `admin-ajax.php?action=advanced_search` (POST FormData; nonce `search_nonce` dari `action=get_nonce`; 1 halaman API = 2 halaman upstream, jadi hasil banyak) dan (3) pencarian WordPress `/?s=` sebagai cadangan; duplikat dibuang. Katalog yang sama dipakai untuk `latest` halaman > 1 serta `browse` (filter genre/tipe/status + sortir) dan `listGenres` (dibaca dari `searchTerms` situs).

## Juara season (Top 3)

Tiap season berganti (60 hari ≈ 2 bulan, 00.00 WIB), tiga teratas papan XP season yang baru selesai dibekukan ke tabel `season_winners` (migrasi `045`; `weekly_winners` lama dibiarkan sebagai arsip) oleh `SeasonChampions`: timer 10 menit di server biasa, atau cron `/v1/internal/champions/cron` di serverless. Tiap juara dikirimi push data-only `type=toprank` (`rank`, `weekXp` = XP season, `season`) ke topic pribadi `u_<id>` (app subscribe saat login); push yang gagal dicoba lagi selama 3 hari, yang sudah terkirim tidak diulang. Riwayatnya publik di `GET /v1/users/:id/champions`. Tag `topRank` (1-3) di komentar, chat, dan profil diambil dari papan season berjalan.

**Pencarian & genre lengkap:** `/v1/search` menunggu semua provider lebih lama (`searchGraceMs`/`searchTimeoutMs`), menggabungkan hasil live Shinigami + Lumos (API + katalog) + Kiryuu, lalu menambahkan seri tersimpan di DB yang belum muncul. Crawler (`warmer.crawl`) kini menarik katalog LENGKAP tiap provider (`catalog()`, `catalogPages`) dan semua genre yang dikenal (`genrePages`), sehingga `/v1/genres` & `/v1/genres/{slug}/series` memuat isi ketiga provider.

## Bot Telegram admin
Env: `TELEGRAM_BOT_TOKEN`, `TELEGRAM_ADMIN_IDS` (id angka, pisah koma). Bot memakai long polling, hanya membalas id di daftar admin. Kirim `/help` untuk daftar perintah. Backup otomatis ke Telegram tiap `TELEGRAM_BACKUP_HOURS` jam (default 12, 0 = mati); backup lama di chat dihapus otomatis.

> **Catatan nama:** "Premium" kini bernama **Koyami Plus** di semua teks yang tampil ke pengguna (migrasi `077` mengganti nama item Shop). Nama teknis (`premium`, `premium_until`, `PREMIUM_REQUIRED`, endpoint) sengaja tidak diubah supaya app lama tetap kompatibel.

## Katalog 18+ (Premium)

Aktifkan dengan env `KANZENIN_ENABLED=1` (default mati). `KANZENIN_BLOCK_SLUGS=slug-a,slug-b` untuk memblokir judul tertentu.

| Method | Path | Keterangan |
|---|---|---|
| GET | `/v1/premium/adult` | `{ premium, show, confirmed }` |
| PUT | `/v1/premium/adult` | `{ "show": true, "confirmAdult": true }` |
| GET | `/v1/adult/series?page=1&q=` | Daftar |
| GET | `/v1/adult/series/:slug` | Detail + chapter |
| GET | `/v1/adult/series/:slug/chapters/:chapter` | Gambar |

Semua butuh Bearer token. `/v1/adult/*` membalas 404 bila bukan premium, toggle mati, atau usia belum dikonfirmasi.
Seri `kanzenin:` tidak masuk katalog umum, riwayat baca, favorit, pustaka, atau notifikasi.
Hanya format manhwa tanpa istilah yang mengarah ke anak/sekolah yang ditampilkan (`src/adult/filter.ts`).
