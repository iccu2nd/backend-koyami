# Koyami Backend

REST API (Node 22 + TypeScript + Fastify) untuk aplikasi Koyami: agregator komik dari **Shinigami**, **Lumos**, **Kiryuu**, dan **Luvyaa** dengan format data seragam, fallback otomatis antar provider, cache Redis (stale-while-revalidate), dan PostgreSQL sebagai data utama. Dokumentasi interaktif di `/docs`.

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
| `GET /providers`, `GET /health` | status provider/breaker, cek PostgreSQL & Redis |

Id unified: `<provider>:<id asli>` (`shinigami:<uuid>`, `lumos:<slug>`; `kiryuu:<slug>`; `luvyaa:<slug>`; chapter Lumos/Kiryuu/Luvyaa `<provider>:<slug>:<chapter-slug>`). Sukses `{ data, meta }`, error `{ error: { code, message } }`.

### Akun, profil, komunitas
- **Login:** hanya Google (`POST /auth/google`, `GET /auth/me`, `GET /auth/config`); tanpa login = pengunjung (data hanya di perangkat). JWT HS256 90 hari. Isi `GOOGLE_CLIENT_ID` (client type *Web*; buat juga client *Android* untuk `id.koyami.app` + SHA-1 keystore rilis yang tetap).
- **Profil:** `PATCH /auth/me` (`displayName` ≤30, `username` sekali per 7 hari → `429 USERNAME_COOLDOWN`, `bio` ≤150 & 3 baris); avatar JPEG ≤300 KB lewat `PUT/DELETE /auth/me/avatar`, publik `GET /users/:id/avatar?v=`; profil publik `GET /users/:id`; hapus akun `DELETE /auth/me?confirm=HAPUS`.
- **XP & level:** aturan di `src/core/xp.ts` (baca +10, komentar +5, pustaka +3, buka harian +5, disukai +1; batas harian WIB). App melapor `POST /xp/event {type: read|bookmark|daily, ref}`; peringkat mingguan `GET /xp/leaderboard`. **Streak membaca:** hari WIB tempat pengguna membaca ≥1 chapter dicatat di `read_days` (migrasi 030); `POST /xp/event` dan `GET /xp/streak` mengembalikan `{current, readToday}` (streak masih hidup bila kemarin membaca dan hari ini belum).
- **Komentar:** `GET/POST /comments` (target `s:<id seri>` / `c:<id chapter>`, ≤1000 karakter, 10/menit per IP), balasan 1 tingkat, vote `PUT /comments/:id/vote`, riwayat `GET /comments/mine`, lapor `POST /comments/:id/report` (login; satu laporan per pelapor, tabel `comment_reports` migrasi `044`, ikut terhapus bersama komentarnya). Balasan komentar dan balasan chat dikirim sebagai push data-only (`commentreply` / `chatreply`) ke topic pribadi `u_<id>`.
- **Global Chat:** `GET /chat` (publik, 200 pesan terakhir lama→baru), `POST /chat` (login, 1–500 karakter; `replyTo` opsional = id pesan yang dibalas, kutipan disimpan di kolom `reply_*` lewat migrasi `032_chat_reply.sql`), `POST /chat/:id/report` (login; satu laporan per pelapor, tersimpan di `chat_reports` migrasi `043`, ikut terhapus bersama pesannya), `DELETE /chat/:id` (milik sendiri; owner bebas). Tabel `chat_messages` otomatis dipangkas ke 200 baris tiap ada pesan baru (migrasi `031_chat.sql`).
- **Riwayat baca & pustaka:** `PUT /reading`, `GET /users/:id/reading`, `POST /library/sync` (maks. 1500 seri/akun).
- **Notifikasi:** `GET /notifications/unread` → `{ count, notif, info }`, `POST /notifications/read?kind=notif|info|all`.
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
- Retensi lebih pendek untuk data yang bisa diturunkan ulang: statistik view 35 hari, ledger XP 30 hari, cache chapter seri yang tak dibuka 21/14/7/3/1 hari (ok/notice/warning/high/critical).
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
| `GET /v1/internal/champions/cron` | cron Vercel mingguan (Senin 00.05 WIB), header sama: membekukan Top 3 minggu lalu + kirim push juara |

Backup: tiap 24 jam ke `BACKUP_DIR` (snapshot konsisten, NDJSON gzip, diverifikasi setelah ditulis, simpan 7 harian + 4 mingguan). Isinya data pengguna dan kurasi admin (users termasuk foto, komentar, vote, XP, streak, riwayat, pustaka, pengumuman, gambar chapter hasil perbaikan); katalog komik tidak dicadangkan karena bisa diambil ulang. Volume Docker ikut server yang sama, jadi unduh salinan ke luar server secara berkala (`/admin/storage/export`). Serverless tidak punya disk tetap: pakai endpoint export dari cron eksternal. Manual: `npm run backup`. Pulihkan ke database kosong atau yang sudah ada (hanya mengisi baris yang hilang, tidak menimpa): `npm run restore -- backups/koyami-AAAAMMDD-JJMMDD.ndjson.gz`.

## Cara kerja singkat
- **Cache:** L1 di memori + Redis, stale-while-revalidate + singleflight; Redis mati = cache dilewati, API tetap jalan. Respons gzip + ETag + `Cache-Control`/`s-maxage`. Rate limit di memori (300/menit per IP).
- **Fallback:** list memanggil semua provider paralel dan hanya menunggu provider lambat `listGraceMs`; detail/chapter yang gagal dicari di provider lain (judul ternormalisasi, chapter dicocokkan lewat nomor). Circuit breaker per provider (5 gagal → buka 30 dtk). Tanpa Redis, detail dilayani dari PostgreSQL.
- **Warmer** (server biasa): mengisi cache/DB berkala, crawl katalog genre, prefetch chapter berikutnya.
- **Database:** `migrations/*.sql` transaksional dengan advisory lock; pool 10 (Vercel 2), `statement_timeout` 8 dtk. Jangan ubah nama/isi migration yang sudah dijalankan.
- **Shinigami:** domain situs & API ditulis langsung di `src/providers/shinigami.ts` (`BASE`, `API`).
- **Kiryuu:** scraping HTML (tanpa browser headless), prioritas terendah. Domain lewat env `KIRYUU_BASE` (default `https://v7.kiryuu.to`). Bila Cloudflare menampilkan tantangan, isi `KIRYUU_COOKIE` (`cf_clearance=...`) dan `KIRYUU_UA` (User-Agent browser yang sama). Pencarian menggabungkan (1) modal `admin-ajax.php?action=search` (nonce dari beranda; hasil paling relevan), (2) katalog Advanced Search `admin-ajax.php?action=advanced_search` (POST FormData; nonce `search_nonce` dari `action=get_nonce`; 1 halaman API = 2 halaman upstream, jadi hasil banyak) dan (3) pencarian WordPress `/?s=` sebagai cadangan; duplikat dibuang. Katalog yang sama dipakai untuk `latest` halaman > 1 serta `browse` (filter genre/tipe/status + sortir) dan `listGenres` (dibaca dari `searchTerms` situs).

## Juara mingguan (Top 3)

Tiap Senin 00.00 WIB, tiga teratas papan XP minggu yang baru selesai dibekukan ke tabel `weekly_winners` (migrasi `040`) oleh `WeeklyChampions`: timer 10 menit di server biasa, atau cron `/v1/internal/champions/cron` di serverless. Tiap juara dikirimi push data-only `type=toprank` ke topic pribadi `u_<id>` (app subscribe saat login); push yang gagal dicoba lagi selama 3 hari, yang sudah terkirim tidak diulang. Riwayatnya publik di `GET /v1/users/:id/champions`. Tag `topRank` (1-3) di komentar, chat, dan profil diambil dari papan minggu berjalan.

- **Luvyaa:** scraping HTML tema WordPress "MangaReader" (tanpa browser headless di API), prioritas terendah. Domain lewat env `LUVYAA_BASE` (default `https://v6.luvyaa.co`). Seri `/<slug>/`, chapter `/<slug>-chapter-<n>/`; pencarian `/?s=`, daftar + filter `/manga/page/N/?genre[]=&status=&type=&order=` (dipakai `latest`, `catalog`, `browse`, `listGenres`). Gambar chapter dibaca dari `ts_reader.run({...})` (cadangan: `#readerarea`), prev/next hanya chapter seri yang sama.
  **Tantangan Cloudflare** (`HTTP 403 [cf-mitigated: challenge]`): situs ini memakainya. Dua cara (`src/providers/cf.ts`):
  1. **`LUVYAA_SOLVER_URL`** (disarankan) = alamat [FlareSolverr](https://github.com/FlareSolverr/FlareSolverr) (browser sungguhan di service terpisah, mis. `http://flaresolverr.railway.internal:8191`; di docker compose sudah ada service `flaresolverr`). Tantangan dibuka SEKALI (banyak request bersamaan menunggu satu solver), `cf_clearance` + User-Agent solver disimpan dan dipakai ulang oleh fetch biasa. Bila situs tetap menolak cookie itu (terikat IP/TLS), halaman GET diambil lewat solver dan mode itu dipertahankan 10 menit. Solver gagal -> jeda 20 detik sebelum dicoba lagi. `LUVYAA_SOLVER_TIMEOUT_MS` (default 45000).
  2. `LUVYAA_COOKIE` (`cf_clearance=...`) + `LUVYAA_UA` (User-Agent browser yang sama): sering gagal di server karena cookie terikat IP pembuatnya.
  Gambar chapter ada di CDN terpisah (mis. `img1.cdn-nyaa.link`) dan dimuat app langsung dengan `imageHeaders` (referer situs).

**Pencarian & genre lengkap:** `/v1/search` menunggu semua provider lebih lama (`searchGraceMs`/`searchTimeoutMs`), menggabungkan hasil live Shinigami + Lumos (API + katalog) + Kiryuu + Luvyaa, lalu menambahkan seri tersimpan di DB yang belum muncul. Crawler (`warmer.crawl`) kini menarik katalog LENGKAP tiap provider (`catalog()`, `catalogPages`) dan semua genre yang dikenal (`genrePages`), sehingga `/v1/genres` & `/v1/genres/{slug}/series` memuat isi semua provider.
