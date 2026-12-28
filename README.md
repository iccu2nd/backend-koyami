# Koyami

Aplikasi baca komik (Jetpack Compose) untuk backend **Unified Scraper API**. Font Poppins, ikon & logo dari aset Koyami.

## Build di GitHub (APK)
1. Push proyek ini ke repo GitHub.
2. **Settings → Secrets and variables → Actions → Variables → New repository variable**
   `API_BASE_URL` = URL backend, diakhiri `/` (mis. `https://api-kamu.vercel.app/`).
   Memakai `http://` (VPS tanpa SSL) juga bisa; cleartext otomatis diaktifkan.
3. Tab **Actions → Build APK → Run workflow** (atau cukup push ke `main`). APK ada di *Artifacts* → `Koyami-apk`.
4. Rilis: `git tag v1.0.0 && git push --tags` → APK otomatis dilampirkan ke **Releases**.

### Tanda tangan rilis (disarankan)
Tanpa keystore, APK ditandatangani debug key (tetap bisa dipasang, tapi update dari build dengan key lain harus uninstall dulu, dan itu menghapus komik unduhan pengguna). Karena itu build rilis di CI sekarang GAGAL bila keystore atau `-PVERSION_CODE` tidak ada (override: `-PALLOW_UNSAFE_RELEASE=true`).
Untuk key tetap, buat sekali lalu simpan sebagai *Secrets*:
```bash
keytool -genkeypair -v -keystore koyami.jks -alias koyami -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 koyami.jks        # macOS: base64 -i koyami.jks
```
Secrets: `KEYSTORE_BASE64` (hasil base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS` (`koyami`), `KEY_PASSWORD`. **Simpan file `.jks` dengan aman** — kalau hilang, update tidak bisa menimpa instalasi lama.

## Build lokal
```bash
./gradlew assembleRelease -PAPI_BASE_URL=https://api-kamu.vercel.app/
```
Butuh JDK 17 dan Android SDK (platform 34). Hasil: `app/build/outputs/apk/release/app-release.apk`.

## Catatan
- Font: `app/src/main/res/font/poppins_*.ttf` (Poppins, lisensi SIL OFL).
- Ikon: `res/mipmap-*` (adaptive + legacy), logo header: `res/drawable-nodpi/logo.png`, `playstore-icon.png` (512 px).
- Warna dasar/aksen ada di `Ui.kt` (`Bg`, `CardBg`, `Accent`, `OnAccent`); tema saat ini hitam-putih (Accent = putih).
- Stiker komentar (kembali, desain baru; backend migrasi 048): katalog hanya berisi URL, ditambah owner lewat tab **Stiker** di Panel Admin (tempel URL https → pratinjau → tambah). Komentar menyimpan URL stikernya saja; gambar diambil langsung dari URL itu (di-cache Coil, didekode kecil). Kode: `Stickers.kt`, `Social.kt` (komentar), `Chat.kt` (`ComposerBar`), `Admin.kt`. Chat publik belum mendukung stiker.
- Fitur yang dihapus bersama backend (migrasi 039, tidak termasuk stiker komentar di atas): background header profil, foto profil GIF, dan layar pembelian Premium. Premium kini diberikan admin dan hanya membuka badge, bonus XP, serta tema dan frame avatar (menu Akun, hanya tampil untuk akun Premium).
- Update aplikasi: `AppUpdate.kt` hanya memberi tahu versi baru (membaca `UPDATE_URL`) dan membuka link unduhan di browser. Aplikasi tidak memasang APK sendiri dan tidak memakai izin `REQUEST_INSTALL_PACKAGES`.
- Pembaca chapter: hasil dekode halaman disimpan di `TileStore` (Tiles.kt) dengan batas memori, 3 halaman berikutnya didekode lebih awal (`warmReaderImages`), dan dekode berjalan di 3 thread berprioritas rendah. Tinggi halaman yang sudah pernah dilihat diingat supaya scroll tidak melompat.

- Posisi baca (halaman/persen per chapter) disimpan hanya di perangkat lewat `ReadPos.kt` (SharedPreferences `read_pos`, maksimal 300 chapter terbaru) dan tidak dikirim ke server. Chat: geser pesan untuk membalas dipantau di pass Initial (`SwipeReplyRow`); pindah tab Public Chat/Teman hanya lewat ketuk tab, tidak lagi dengan geser.
- Persen baca (`ReadPos.label`) tampil di tombol "Lanjutkan" halaman detail, rak "Lanjutkan Membaca" di Beranda, serta Pustaka (bookmark dan riwayat).
- Shop: tiap item "Efek Kartu Profil" punya ikon mata (pojok kanan atas) untuk pratinjau; membuka `UserPreviewPopup` milik pengguna dengan `cardOverride` = efek yang dipilih (tanpa membeli/memasang).
- Navigasi utama memakai bilah pil animasi (`PillNav` di `MainActivity.kt`): ketuk untuk pindah, atau tahan/geser di bilah lalu lepas. Geser di tengah layar tidak lagi memindah tab.

- Top Pembaca di Beranda: terisi seketika dari papan Season di memori/disk (`topReadersCached` di `Screens.kt`), lalu disegarkan dari jaringan; bila gagal memuat, daftar yang sedang tampil dipertahankan (tidak dikosongkan).
- Warna dan bentuk bubble chat diatur di Profil > Tampilan Chat (`ChatSettings.kt`, menu Akun di antara Keamanan & Akun dan Bahasa): satu pratinjau berisi dua bubble kosong (tanpa teks) karena pengaturannya berlaku di Public Chat dan chat teman, warna siap pakai termasuk biru/hijau iPhone, slider hanya muncul lewat lingkaran pelangi, dan bentuk Bawaan/Bulat/Tajam/iPhone/Flick (sudut iPhone radius 14dp, bukan pil; `ChatShape` di `ChatColor.kt`). Flick (enum `TopTail`) = `TopTailBubbleShape`: ekor segitiga kecil (5 x 7 dp, diukur dari screenshot acuan) di sudut atas pesan pertama kelompok (kiri untuk orang lain, kanan untuk pesanmu), ruang ekor disisakan di semua bubble lewat `ChatShape.tailSide()`; di chat teman "pesan pertama kelompok" dihitung dari pengirim pesan di bawahnya; warna hanya untuk pesanmu, bentuk untuk semua bubble, tersimpan di perangkat (`ChatColor`, `ChatShape`).
- Layar Privasi memakai gaya yang sama dengan Pengaturan Aplikasi (`SetHeader`, `SetCard`, `SetSwitch` di `Settings.kt`, internal): judul bagian di atas, isi dalam kartu membulat.
- Getaran halus: `rememberTick()` di `Effects.kt` (satu "tik" ringan) dipakai di semua `Switch`, tombol Favorit dan Koleksi di Detail, pasang dan beli item di Shop, ketukan pindah tab, dan semua pilihan di Tampilan Chat. Untuk konfirmasi yang lebih tegas tetap `rememberBuzz()`.
- Animasi masuk bertahap (`Stagger`, `rememberStagger`, `Modifier.staggerIn` di `Effects.kt`): dipakai di Library (Bookmark, folder, Riwayat) dan baris peringkat 4+ di Ranking. Hanya 8 item pertama, jeda 50 ms, sekali per layar/tab; tidak mengulang saat menggulir atau data diperbarui.
- Navbar bawah lebih ringan: pil mengikuti jari lebih sigap saat digeser (stiffness 1000 vs 420 saat berpindah), mode geser aktif setelah 150 ms (sebelumnya 220), getar `navTick` lebih lembut (8 ms, amplitudo 60).
- Efek baru: halaman kosong yang hidup (`EmptyState.kt`: ikon melayang dan bergoyang pelan, dipakai di Pustaka, Notifikasi, riwayat komentar) dan "pop" ikon di tombol Favorit/Koleksi (`PillButton` di `Detail.kt`; hanya bila ikon berganti dalam 1,5 detik setelah ketukan).
