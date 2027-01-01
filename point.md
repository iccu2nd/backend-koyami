# Point Diskusi

## Konteks
- Proyek: Koyami (app Android baca komik, Kotlin + Jetpack Compose)
- Source terakhir yang diupload: koyami_app_home_v59.zip
- Gaya kerja: Bahasa Indonesia santai, tanpa komentar kode, file individual, kode ringkas

## 2026-12-22

1. Hapus daun laurel di kiri-kanan foto juara 1 (Leaderboard)
   - File: app/src/main/java/id/koyami/app/Leaderboard.kt (fungsi Champion)
   - Loop laurel dan import withTransform dihapus
   - Mahkota, glow, bintang kecil, dan medali angka tetap ada
   - Status: selesai diedit, belum dites build
2. Filter Leaderboard jadi 2 tab saja: XP dan Level
   - Pill hitung mundur season dihapus (fungsi ScopeTabs)
   - Notifikasi "Season segera berakhir" tidak diubah
   - Status: selesai diedit, belum dites build
   - Leaderboard.kt terbaru sudah mencakup poin 1 dan 2
3. Tanya: apakah tab XP = XP bulan ini?
   - Bukan. Tab XP = XP season berjalan (60 hari, lalu reset)
   - Tab Level = total XP sepanjang waktu (tidak reset)
4. Tanya: apakah XP direset dari 0?
   - Ya, hanya XP season (tab XP), tiap 60 hari
   - Total XP dan level tidak direset
5. Tanya: XP itu apa?
   - Experience Points, poin dari aktivitas: baca chapter, komentar, buka aplikasi tiap hari
6. Tanya: apakah XP per season dicatat?
   - App menampilkan riwayat juara Top 1-3 (season, rank, XP) dan jumlah season diikuti di profil
   - Penyimpanan XP tiap user per season ada di backend, belum dicek (tidak ada di zip app)
7. Profil: hapus tombol Pratinjau Profil (ProfileMenu.kt, MainActivity.kt, UserProfile.kt)
   - Ketuk kartu profil paling atas = tampilan dari sudut pandang orang lain
   - Titik tiga di profil sendiri = langsung ke edit profil (profile/edit)
   - Favorit yang disembunyikan ikut tersembunyi di tampilan tersebut
   - Status: selesai diedit, belum dites build
8. Menu tab Profil (Aktivitas, Akun, Lainnya) dikecilkan sedikit (ProfileMenu.kt)
   - Teks 17 -> 15sp, ikon 23 -> 20dp, padding baris 16 -> 13dp
   - ProfileMenu.kt terbaru sudah mencakup poin 7 dan 8
9. Reader: desain pemisah chapter baru + Infinite scroll masuk di bawah "Lanjut chapter otomatis" (Detail.kt)
   - Pemisah: ikon centang, "Chapter N selesai", garis, "Chapter N+1"
   - Toggle Infinite scroll hanya muncul kalau Lanjut otomatis ON dan mode Gulir
   - Status: selesai diedit, belum dites build
10. Reader menu "Atur" dirapikan (Detail.kt)
   - Seksi: Pindah chapter, Kontrol, Layar, Data
   - Saat Infinite scroll aktif, tombol Langsung / 3 dtk / 5 dtk jadi abu-abu (nonaktif), tidak disembunyikan
   - Detail.kt terbaru sudah mencakup poin 9 dan 10
11. Ganti logo APK jadi K dari daun semanggi + animasi intro
   - Ikon launcher, ikon bertema Android 13, ikon notifikasi, logo.png (About & dialog update)
   - Animasi intro (Intro.kt): 4 kelopak mekar berputar dari tengah, gelombang, kilau, lalu nama KOYAMI muncul
   - File: koyami_logo_baru.zip (ekstrak ke root project, timpa file lama)
   - Status: selesai, belum dites build
12. Animasi intro dirombak jadi lebih rapi (Intro.kt)
   - Garis logo digambar dari tengah, lalu terisi, logo naik, nama muncul
   - Tanpa efek membal, putar, gelombang, dan kilau
   - Intro.kt terbaru sudah masuk di koyami_logo_baru.zip
13. Zip project lengkap: koyami_app_home_v60.zip (berisi semua perubahan poin 1-12, belum dites build)
14. Pil level dan warna bubble chat (dari 2 screenshot: Public Chat Koyami + referensi Wibuku)
   - Pil level dan "Top N Season" di Public Chat diperkecil (Chat.kt: 12 -> 10, 9 -> 8)
   - Pil level: ada ikon batang emas + "Lv. N", gradasi kiri terang ke kanan gelap sesuai warna peran, tanpa garis tepi, cahaya, dan animasi (Xp.kt, berlaku di semua tempat)
   - Pil "Top N Season": garis tepi dihapus (Leaderboard.kt, berlaku di semua tempat)
   - Deskripsi peran yang menyebut bingkai dihapus kalimatnya (Roles.kt, terjemahan di assets/i18n.txt)
   - Bubble orang lain: abu kebiruan -> abu gelap netral #262628 ala iPhone (Chat.kt, DirectChat.kt, ChatSettings.kt)
   - Belum diubah: pil PLUS masih bergaris
   - Status: selesai diedit, belum dites build

15. Zip project lengkap: koyami_app_home_v61.zip (berisi perubahan poin 1-14, belum dites build)
16. Font app diganti dari Urbanist ke SF Pro Text (gaya iPhone/WhatsApp)
   - Hanya 4 weight: Regular, Medium, Semibold, Bold (sudah dikecilkan/subset)
   - Pesan chat: Regular 15.5sp; nama: Semibold
   - Catatan: lisensi Apple tidak mengizinkan SF Pro di app Android; alternatif aman: Inter
   - Status: selesai diedit, belum dites build
17. Zip project: koyami_app_home_v62.zip (poin 1-16)
18. Font SF Pro dibatalkan (hasilnya jelek), kembali ke Urbanist
   - Ukuran dan ketebalan teks chat juga kembali seperti poin 1-14
19. Zip project terbaru: koyami_app_home_v63.zip (belum dites build)
20. Ikon di awal pil level diganti jadi lencana peran (RoleBadge) sesuai level (Xp.kt)
21. Zip project terbaru: koyami_app_home_v64.zip (belum dites build)
22. Font app diganti ke Poppins
   - File dari Poppins_Android_Fonts.zip tidak lengkap (tanda baca seperti ' ( ) % - tidak ada), jadi dipakai Poppins lengkap: Regular, Medium, Bold
   - SemiBold memakai Medium, ExtraBold memakai Bold
23. Zip project terbaru: koyami_app_home_v65.zip (belum dites build)
24. Semua teks app pakai Poppins Bold, tidak ada yang tipis (Ui.kt)
25. Zip project terbaru: koyami_app_home_v66.zip (belum dites build)
26. Semua teks diganti dari Poppins Bold ke Poppins Medium (Ui.kt)
27. Zip project terbaru: koyami_app_home_v67.zip (belum dites build)
28. Semua teks pakai Poppins SemiBold (poppins_semibold.ttf)
   - Huruf dan angka dari Poppins-SemiBold.ttf kiriman, tanda baca yang tidak ada dilengkapi dari Poppins Medium
29. Zip project terbaru: koyami_app_home_v68.zip (belum dites build)
30. Semua teks kembali pakai Poppins Bold (keputusan terakhir soal font)
31. Zip project terbaru: koyami_app_home_v69.zip (belum dites build)

32. Ditanya: apakah ada FontWeight di Public Chat? (v69)
   - Ada di Chat.kt (Bold, ExtraBold, SemiBold, Normal), tapi tampilannya sama tebal karena semua weight di Ui.kt diarahkan ke poppins_bold (sesuai poin 30)
   - Belum ada perubahan kode

33. Ditanya: apakah pesan Public Chat ditebalkan?
   - Tampil tebal (Bold), karena semua teks app memakai poppins_bold; belum ada perubahan kode

34. FontWeight di teks pesan Public Chat dihapus (Chat.kt: caption pesan dan mention), tampilan tetap Poppins Bold
35. Zip project terbaru: koyami_app_home_v70.zip (belum dites build)

36. Semua pemakaian fontWeight di teks app dihapus (tampilan sama, tetap Poppins Bold); deklarasi font di Ui.kt dan parameter di I18n.kt dibiarkan
37. Zip project terbaru: koyami_app_home_v71.zip (belum dites build)

38. Screenshot halaman baca: huruf C dan s pada tombol Comments terpotong sudut bulat; BarButton (Detail.kt) diberi padding samping 6dp
39. Zip project terbaru: koyami_app_home_v72.zip (belum dites build)

40. Foto developer di Tentang Koyami sering terunduh ulang: sekarang disimpan permanen di filesDir, diunduh sekali saja (AboutScreen.kt)
41. Zip project terbaru: koyami_app_home_v73.zip (belum dites build)

42. Ikon Koyami Plus (PremiumBadge di Xp.kt) diganti dari segi enam emas jadi berlian biru berfaset; berlaku di semua tempat ikon Plus tampil
43. Zip project terbaru: koyami_app_home_v74.zip (belum dites build)

44. Semua pil Plus (PlusPill, PlusTag, PlusChip) jadi latar biru diamond penuh, teks putih, tanpa kuning
45. Zip project terbaru: koyami_app_home_v75.zip (belum dites build)

46. Ditanya: nama lebih bagus Plus atau Premium? Saran: tetap "Koyami Plus" (belum ada keputusan atau perubahan kode)
47. Ditanya: kapital semua atau di awal saja? Saran: "PLUS" di pil kecil, "Koyami Plus" di label dan kalimat (sama seperti sekarang, tanpa perubahan kode)
48. Keputusan: nama "Koyami Plus" diganti jadi "Koyami Premium" (pil "PREMIUM") di semua teks app; nama kode internal tidak diubah
49. Zip project terbaru: koyami_app_home_v76.zip (belum dites build)
50. Tulisan di pil diganti dari "PREMIUM" jadi "Premium" (kapital di awal saja) ; pil Premium di halaman Unduhan juga jadi biru (sebelumnya masih kuning)
51. Zip project terbaru: koyami_app_home_v77.zip (belum dites build)
52. Sisa tulisan "Koyami Plus" di komentar kode juga diganti jadi "Koyami Premium"
53. Zip project terbaru: koyami_app_home_v78.zip (belum dites build)
54. Public Chat: @tag di pesan bisa diketuk dan memunculkan pop up profil (Chat.kt). Hanya untuk user yang pesannya sudah termuat; selain itu tampil pesan singkat. Agar semua tag bisa dibuka perlu endpoint backend cari user dari username
55. Zip project terbaru: koyami_app_home_v79.zip (belum dites build)
56. Pil "Premium" (chat, komentar, header, profil, pengaturan chat) sekarang bisa diketuk dan membuka halaman beli Koyami Premium; di sheet komentar pembaca, sheet ditutup dulu
57. Zip project terbaru: koyami_app_home_v81.zip (belum dites build)
58. Animasi cahaya berjalan Premium dihapus: kilau melintas di pil dan titik cahaya keliling berlian di halaman Premium
59. Zip project terbaru: koyami_app_home_v82.zip (belum dites build)
60. Public Chat: sorotan kotak di @tag dihilangkan; pesan yang men-tag akun sendiri diberi tanda bulat biru "@" di sudut gelembung
61. Zip project terbaru: koyami_app_home_v83.zip (belum dites build)
62. Public Chat: tanda bulat "@" di sudut gelembung diganti latar pil biru di teks @tag akun sendiri, seperti WhatsApp (Chat.kt)
63. Zip project terbaru: koyami_app_home_v84.zip (belum dites build)
64. Beranda dirapikan: sapaan + maskot dihapus (HomeBanner.kt), Spotlight dipendekkan 232 -> 184dp dan diredupkan, menu Event/Teman/Shop/Minigames tanpa kotak, Lanjutkan Membaca naik ke atas Public Chat, baris Public Chat lebih tipis tanpa avatar
65. Zip project terbaru: koyami_app_home_v85.zip (belum dites build)

## 2026-12-23

- Sumber: koyami_app_home_v121.zip (catatan untuk versi v86-v121 tidak ada di file ini)
- Kartu Chat Global di Beranda dirombak (Chat.kt, fungsi ChatPromo)
  - Ikon dalam kotak 44dp, sudut kartu 20dp (sama dengan menu Event/Teman/Shop)
  - Jam pesan terakhir di kanan atas, pil belum dibaca di kanan bawah, panah dihapus
  - Halaman chat di dalamnya tidak diubah
  - Status: selesai diedit, belum dites build
- Lanjut di akun lain: upload point.md + koyami_app_home_v121.zip + Chat.kt terbaru

- Header Beranda: teks pil level (9sp) dan XP (11sp) disamakan dengan angka coin, 12sp (Ui.kt)
  - Status: selesai diedit, belum dites build
  - Lanjut di akun lain: sertakan juga Ui.kt terbaru

- Halaman detail komik: ikon share di sebelah titik tiga (Detail.kt, Ic.kt)
  - Membuka dialog kirim ke teman / Chat Global; item "Kirim ke teman" di menu titik tiga dihapus
- Halaman detail: gambar latar terpotong saat tarik refresh diperbaiki (Ui.kt, Detail.kt)
  - Isi halaman tidak ikut turun saat ditarik, spinner muncul di bar atas sejajar tombol kembali
  - Halaman lain tidak berubah
  - Status: selesai diedit, belum dites build
  - Lanjut di akun lain: sertakan juga Detail.kt, Ic.kt, Ui.kt terbaru

- Bagikan komik di chat: pop up diganti halaman penuh (ComicChat.kt)
  - Tombol kembali, kolom cari, sampul grid 3 kolom; ketuk sampul = pilih (alur kirim tetap sama)
  - Revisi (lebih ringkas): kembali + cari satu baris, judul halaman dan label dihapus, grid 4 kolom, judul 1 baris
  - Status: selesai diedit, belum dites build
  - Lanjut di akun lain: sertakan juga ComicChat.kt terbaru

- Zip project terbaru: koyami_app_home_v122.zip (semua perubahan 2026-12-23, belum dites build)

- Kartu giveaway di Chat Global dirombak total (Giveaway.kt, GiveawayCard)
  - Dipilih model B (amplop merah), coin memakai CoinIcon vektor supaya tajam
  - Merah redup kalau habis / berakhir
  - Status: selesai diedit, belum dites build, masuk zip v123
  - Lanjut di akun lain: sertakan juga Giveaway.kt terbaru

- Animasi amplop terbuka saat tombol Buka ditekan (Giveaway.kt)
  - Tutup terangkat, coin melompat + berputar, coin berhamburan, angka menghitung naik, HP getar
  - Pop up "Dapat X Coins" dihapus, hasil tampil di kartu
  - Status: selesai diedit, belum dites build, masuk zip v123

- Ide efek saat claim coin: coin terbang ke saldo, bunyi cring, tulisan "Hoki!" (belum dikerjakan)
- Dibuat 3 contoh bunyi cring (sintesis sendiri): klasik, berkilau, hujan coin; menunggu pilihan, belum dipasang di app
- Diminta lebih mirip koin asli: dibuat coin_1_jatuh, coin_2_tumpah, coin_3_cling

- Keputusan: tanpa audio
- Zip project terbaru: koyami_app_home_v123.zip (v122 + giveaway amplop dan animasi terbuka, belum dites build)

## Cara lanjut di akun lain
- Upload point.md + koyami_app_home_v123.zip, lalu minta lanjutkan

## 2026-12-23 — Kolase poster di layar login
- Referensi: login Omnime; dipilih: cover diambil otomatis (biar APK ringan), diam (tidak bergerak)
- File: LoginPosters.kt (baru), AuthScreen.kt (kolase + logo turun ke atas judul)
- Poster: DIUBAH, otomatis dari cover komik populer (v1/popular), tidak ditanam di APK; daftar cover disimpan di HP
- Status: selesai diedit, belum dites build
- Zip terbaru: koyami_app_home_v125.zip. Lanjut di akun lain: upload point.md + zip ini

## 2026-12-23 — Perkenalan setelah login Google
- Referensi layar "Choose a username" hanya contoh, gaya pakai Koyami
- Langkah 1 nickname (displayName), langkah 2 genre favorit (1-5), bisa dilewati
- Genre disimpan di HP per akun; rak Rekomendasi di Beranda mengikuti genre
- File: Onboarding.kt (baru), Auth.kt, MainActivity.kt, Screens.kt
- Status: selesai diedit, belum dites build. Zip terbaru: koyami_app_home_v126.zip
- Belum ada: ubah genre dari pengaturan

## 2026-12-23 — Perlu username atau tidak?
- Saran: di perkenalan cukup nickname; username tetap dibuat otomatis di belakang, jangan dihapus total
- Status: menunggu keputusan (kode v126 tidak diubah)

## 2026-12-23 — Username dihapus total (keputusan)
- App: semua tampilan/ubah username dan mention @ di chat dihapus; yang dipakai hanya nama
- Backend (backend-koyami): migration 080_no_username.sql, username tidak dikirim ke app, tidak bisa diubah, notifikasi mention dimatikan
- Kolom username di database tetap ada sebagai pengenal internal (data tidak dihapus)
- Belum dites build / test. Deploy backend dulu, baru rilis app
- Zip terbaru: koyami_app_home_v127.zip + backend-koyami-no-username.zip
- Cek ulang: bot Telegram admin juga tidak menampilkan username lagi. Sisa teks terjemahan & kode mati tidak tampil ke user

## 2026-12-23 — Rapikan file (v128)
- File .kt digabung 84 -> 62: Frames, Login, Coins, Popups, Reading, Histories; hapus banner_mascot.webp dan kode username mati
- PENTING: di repo, hapus dulu folder app/src/main lama sebelum upload, kalau tidak file lama bentrok
- Backend tidak digabung. Belum dites build
- Backend: 25 file route digabung jadi commerce/social/campaigns/activity/browse/misc; tsc tidak menunjukkan error baru (tanpa node_modules, test belum jalan). Upload: hapus dulu folder src lama

## 2026-12-23 — Status online lebih realtime
- Server: ping 15 dtk + putus koneksi mati, jeda offline 10 -> 3 dtk, status tersembunyi tidak disiarkan
- App: status langsung diterapkan dari WebSocket, sinkron saat tersambung ulang
- WebSocket tidak jalan di Vercel serverless; butuh server yang menyala terus
- Belum dites. Zip: koyami_app_home_v129.zip, backend-koyami-realtime.zip

## 2026-12-23 — Kartu profil (v130)
- User ID (nomor member) di bawah nama di tab Profil; PP diberi ring dan warna placeholder lebih terang (ProfileMenu.kt, Social.kt)
- Belum dites build
- Profil: baris statistik jadi satu kartu, Total XP disingkat (UserProfile.kt), belum dites build (v131)
- Profil: streak dipindah dari kartu statistik ke pil di kiri Lv. (UserProfile.kt), belum dites build (v133)
- Profil: nomor member jadi teks #angka di bawah nama, bukan pil (UserProfile.kt), belum dites build (v134)
- Profil: nama 23sp, label peran (Eternal) dihapus dari halaman profil, belum dites build (v136)
- Profil: nama 25sp (v137)
- Profil: desain ulang daftar Sedang dibaca jadi kartu (ReadRow), belum dites build (v138)
- Profil: kartu kotak Sedang dibaca dihapus, daftar polos (v139)
- Profil: baris Sedang dibaca dirapikan, judul 1 baris, tanpa label dan panah (v140)
- v138-v140 rusak (isi UserProfile.kt terduplikasi), jangan dipakai. v141: dipulihkan dari v137, Sedang dibaca jadi grid poster 3 kolom, belum dites build
- v142: Sedang dibaca kembali ke daftar v140 + panah > di ujung, belum dites build
- v143: tab Favorit jadi daftar (FavRow) sama dengan Sedang dibaca, belum dites build
- v144: tab Favorit jadi poster saja, 3 kolom, belum dites build
- v145: sudut poster Favorit 4dp

## 2026-12-23 — Profil (v146)
- Diminta: hapus kotak statistik (Total XP, Komentar, Bergabung) di profil. Dikerjakan: latar kotak dihapus, angka dan garis pemisah tetap (UserProfile.kt)
- Diminta: angka di bawah nama pada tab Profil diganti bio; kalau bio kosong, tidak tampil apa-apa (ProfileMenu.kt)
- Belum dites build. Zip: koyami_app_home_v146.zip

## 2026-12-23 — Pilih nama hanya untuk akun baru (v147)
- Diminta: layar pilih nama sebelum mulai hanya untuk akun yang pertama kali daftar
- Penyebab: dulu dicek dari data di HP, jadi akun lama di HP baru / habis install ulang diminta lagi
- Dikerjakan: cek isNew dari server, cadangan joinedAt < 10 menit (Auth.kt, Login.kt). Layar genre ikut hanya untuk akun baru
- Belum dites build; jika jam HP salah jauh, akun baru bisa tidak diminta. Backend idealnya mengirim isNew di /v1/auth/google

## 2026-12-23 — Lencana koin reader (v148)
- Diminta: besarkan lencana koin di reader, ikon koin penuh
- Dikerjakan: lencana 36 -> 46dp, koin 18 -> 40dp, tidak transparan lagi (Coins.kt). Belum dites build

## 2026-12-23 — Rapikan koin (v149)
- Diminta: rapi, HD, tanpa bug. Koin 40 -> 36dp karena 40dp menimpa cincin ~1dp (Coins.kt)
- Ikon koin digambar dari vektor, jadi tajam. Belum dites build

## 2026-12-23 — Ikon share (v150)
- Diminta: ganti ikon share di detail komik. Tiga titik terhubung -> panah lengkung ke kanan (Ic.kt). Belum dites build

## 2026-12-23 — Kilatan cahaya di level (v151)
- Diminta: remake tampilan level dengan cahaya kilat. Sapuan cahaya tiap 2,4 dtk + garis tepi warna peran, berlaku di semua pil Lv. (Xp.kt). Belum dites build

## 2026-12-23 — Kilatan serentak (v152)
- Diminta: kilatan Lv. bareng pil Premium. Satu modifier koyamiShine berbasis jam frame, 2,4 dtk, untuk pil Lv. dan semua pil Premium (Xp.kt). Pil Premium di profil kini juga berkilat. Belum dites build

## 2026-12-23 — Kilatan mulai Lv. 500 (v153)
- Diminta: kilatan level hanya untuk Lv. 500 ke atas (Xp.kt). Pil Premium tetap berkilat, garis tepi pil tetap di semua level. Belum dites build

## 2026-12-23 — Spil hasil kilatan
- Dibuat preview_level_500.gif (simulasi, bukan hasil build)

## 2026-12-23 — Rancangan profil baru
- Diminta: remake profil karena desainnya sudah ada yang pakai, lihat hasil dulu
- Dibuat rancangan_profil.png: avatar kiri + nama di kanan, bar level, statistik tanpa kotak, tombol Add Teman + chat, tab segmen. KODE BELUM DIUBAH, menunggu persetujuan

## 2026-12-23 — Rancangan profil v2
- Diminta: tidak bergaya AI, rapi, fleksibel. Dibuat rancangan_profil_v2.png: rata kiri, polos tanpa gradasi/pil/kotak, foto di kanan, label jadi teks. KODE BELUM DIUBAH

## 2026-12-23 — Rancangan profil v3 (rombak total)
- v2 dinilai kurang, diminta remake total. Dibuat rancangan_profil_v3.png: foto jadi sampul penuh, nama besar, baris angka, komik terakhir besar + rak poster. KODE BELUM DIUBAH

## 2026-12-23 — Status profil baru
- Rancangan v1, v2, v3 ditolak. Menunggu referensi dari user. Kode profil belum diubah (terakhir v153)

## 2026-12-23 — Rancangan profil v4
- User tidak punya referensi, minta saya yang tentukan. v4: banner blur dari komik terakhir, avatar menimpa banner, tombol sejajar avatar, label asli, statistik satu baris, bar level, grid poster 3 kolom. KODE BELUM DIUBAH

## 2026-12-23 — Rancangan profil v5
- v4 dinilai bagus tapi ada yang kurang. v5 = v4 + bio + Top 3 Andalan (poster bernomor). Top 3 perlu fitur baru: user memilih sendiri (perlu backend) atau sementara 3 favorit teratas. KODE BELUM DIUBAH

## 2026-12-23 — Rancangan profil v6
- Top 3 Andalan dihapus. Diminta: rapi, nyaman dilihat. v6: dasar v4, bar level di atas, statistik 4 kolom sejajar, grid poster. Bio tampil hanya kalau diisi. KODE BELUM DIUBAH, menunggu persetujuan

## 2026-12-23 — Profil v4 diterapkan (v154)
- User memilih v4. UserProfile.kt: banner buram dari komik terakhir (tema Premium diutamakan), foto kiri, tombol sejajar foto, label rata kiri, statistik satu baris, pil Lv. (kilatan tetap) + garis warna peran, grid poster 3 kolom
- Blur banner hanya Android 12+. Belum dites build

## 2026-12-23 — Penyempurnaan profil (v155)
- Diminta: profil lebih rapi & bagus, tidak default; spil hasil
- UserProfile.kt: foto 88dp, nama 28sp, statistik + level jadi satu panel 4 kolom, bar progres XP asli, garis tab pendek, judul komik 2 baris. Belum dites build

## 2026-12-23 — Poles profil (v156)
- Diminta: sempurnakan lagi sedikit
- Garis pemisah antar statistik, keterangan sisa XP / level tertinggi di bawah bar, jarak nama-info dilonggarkan. Belum dites build

## 2026-12-23 — Susun ulang identitas profil (v157)
- User melingkari blok nama s/d panel: penempatan kurang, jangan "AI slop"
- Panel kotak dihapus; nama/info/level di samping foto; garis pemisah jadi progres XP; statistik satu baris polos; tombol teman di bawah statistik. Belum dites build

## 2026-12-23 — Bar progres diperjelas (v158)
- Susunan v157 dinilai bagus, progres kurang terlihat
- Bar 10dp dengan judul (Menuju Lv. / Level maksimal), persen + sisa XP, kilatan Lv. 500+. Belum dites build

## 2026-12-23 — Progres dihapus (v159)
- Diminta: hapus progres. Judul, persen, dan bar XP di profil dibuang; statistik langsung di bawah lencana. Belum dites build

## 2026-12-23 — Format angka XP (v160)
- "28,3 jt" dinilai tidak rapi; diringkas jadi "28jt" (juga "12rb"), dibulatkan ke bawah. Belum dites build

## 2026-12-23 — Profil: kotak statistik setengah lebar
- XP, Teman, Komentar disebar di 66% lebar layar, tanpa kotak (kotak ditolak); tab "Sedang dibaca" jadi "History"; garis kuning pil streak dihapus (UserProfile.kt)
- Belum dites build
- Pil streak: latar abu netral #2B2B2B tanpa garis, seperti contoh screenshot (UserProfile.kt)

## 2026-12-24 — Remake pil Admin
- Sumber: koyami_app_galaxy.zip
- Desain galaksi (bintang, glow ungu) diganti: pil gelap #17151F, garis tepi gradasi prisma ungu-biru-pink, ikon mahkota Owner, teks "Admin" bergradasi, kilatan serentak dengan pil Premium
- File: app/src/main/java/id/koyami/app/Xp.kt (OwnerChip)
- Status: selesai diedit, belum dites build
- Lanjut di akun lain: upload point.md + koyami_app_galaxy.zip + Xp.kt terbaru

## 2026-12-24 — Pil Admin tema blackhole
- Versi prisma ditolak. Diminta: tanpa garis tepi, remake total tema blackhole, rapi, bukan gaya AI
- Ikon blackhole digambar Canvas (cincin cahaya + piringan jingga), kilau mengalir di piringan, latar pil gelap hangat, teks krem
- File: app/src/main/java/id/koyami/app/Xp.kt (BlackHole, OwnerChip)
- Status: selesai diedit, belum dites build

## 2026-12-24 — Opsi ikon pil Admin pakai logo APK
- Dibuat opsi_logo_admin.png: A logo semanggi gradasi jingga, B semanggi di dalam cincin blackhole (saran), C semanggi dengan piringan blackhole
- KODE BELUM DIUBAH, menunggu pilihan. Xp.kt terakhir = versi blackhole

## 2026-12-24 — Warna pil Admin berkesan kasta tertinggi
- Dibuat opsi_warna_admin.png (bentuk B): 1 emas imperial, 2 merah delima + emas (saran), 3 platinum
- KODE BELUM DIUBAH, menunggu pilihan

## 2026-12-24 — Pil Admin final: bentuk B warna merah
- Dipilih: merah delima + emas, logo semanggi APK di dalam cincin blackhole, tanpa garis tepi pil, kilau berputar di cincin
- File: app/src/main/java/id/koyami/app/Xp.kt (AdminSeal, OwnerChip)
- Status: selesai diedit, belum dites build
- Lanjut di akun lain: upload point.md + koyami_app_galaxy.zip + Xp.kt terbaru

## 2026-12-24 — Bug spinner refresh di Explore
- Spinner refresh menimpa chip genre (Action). Penyebab: isi halaman turun 72dp, tapi spinner digeser lagi setinggi header (indicatorTop = barSpace)
- Perbaikan: indicatorTop dihapus di ExploreScreen, spinner muncul di celah atas kolom cari
- File: app/src/main/java/id/koyami/app/Screens.kt
- Status: selesai diedit, belum dites build
- Lanjut di akun lain: sertakan juga Screens.kt terbaru

## 2026-12-24 — Pil level tanpa garis tepi
- Garis tepi pil Lv. dihapus (semua tempat), gradasi warna peran dibuat sedikit lebih terang, teks lebih putih, kilatan Lv. 500+ tetap
- File: app/src/main/java/id/koyami/app/Xp.kt (LvPill; sudah termasuk pil Admin merah)
- Status: selesai diedit, belum dites build

## 2026-12-24 — Zip terbaru
- koyami_app_terbaru.zip (pil Admin merah, spinner Explore, pil Lv. tanpa garis tepi; belum dites build)
- Lanjut di akun lain: upload point.md + zip ini

## 2026-12-24 — Lingkaran putih di pop up profil
- Cahaya lingkaran di kiri atas kartu pratinjau profil dihapus (app/src/main/java/id/koyami/app/Popups.kt, UserPreviewPopup)
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip sudah diperbarui

## 2026-12-24 — Daftar elemen yang masih bergaris tepi
- Hanya info, KODE BELUM DIUBAH. Utama: kartu pratinjau profil + foto (Popups.kt), pil Premium profil (Xp.kt), tombol Favorit/Koleksi (Detail.kt), chapter yang sedang dibaca, podium & baris "Kamu" (Leaderboard.kt), kartu PLUS (PlusScreen.kt), chip saldo & item dipakai (Shop.kt), popup streak (Streak.kt), filter Explore (Screens.kt), Chip (Ui.kt), pesan notice/Coba lagi, warna chat, form admin

## 2026-12-24 — Garis tepi pil Premium
- Hanya pil Premium besar di profil (PlusChip) yang bergaris putih tipis. Dibuat preview_pil_premium.png; menunggu keputusan, KODE BELUM DIUBAH

## 2026-12-24 — Pil Premium profil tanpa garis
- Dipilih: tanpa garis tepi (Xp.kt, PlusChip)
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip sudah diperbarui

## 2026-12-24 — Pil Admin di komentar
- Akun owner di komentar, Public Chat, dan header tampil pil Admin (merah), bukan pil Premium (Social.kt, Chat.kt, Ui.kt, Xp.kt: AdminPill)
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip sudah diperbarui

## 2026-12-24 — Tab History/Favorit menempel saat scroll
- Di profil, baris tab History/Favorit sekarang menempel di atas sejajar tombol < dan titik tiga (UserProfile.kt, stickyHeader)
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip sudah diperbarui

## 2026-12-24 — Teks "#2 • Bergabung Des 2026" tanpa titik
- Opsi: "Member #2 sejak Des 2026" (saran), jarak spasi saja, atau dua baris. KODE BELUM DIUBAH, menunggu pilihan
- Ditambah opsi E: "#2 | Bergabung Des 2026" (garis tipis redup). Menunggu pilihan
- Dipilih opsi E: pemisah garis tipis | menggantikan titik (UserProfile.kt). Selesai diedit, belum dites build; koyami_app_terbaru.zip diperbarui

## 2026-12-24 — Jarak statistik XP/Teman/Komentar
- Dibuat preview_jarak_statistik.png: A agak renggang, B lebih renggang (saran, selebar baris pil), C selebar layar. KODE BELUM DIUBAH, menunggu pilihan
- Dipilih B: statistik dibagi 3 kolom rata selebar baris pil (UserProfile.kt, StatsRow). Selesai diedit, belum dites build; koyami_app_terbaru.zip diperbarui

## 2026-12-24 — Warna nama Premium di chat
- Nama pengguna Premium di Public Chat tidak lagi emas, pakai warna nama biasa (Chat.kt). Selesai diedit, belum dites build; koyami_app_terbaru.zip diperbarui

## 2026-12-24 — Preferensi Premium: pil & efek nama
- Diminta: toggle tampilkan pil Premium + efek nama Premium
- Dibuat preview_efek_nama.gif: Kilau, Aurora, Sakura, Api, Es, Neon (tanpa emas)
- KODE BELUM DIUBAH. Supaya terlihat orang lain perlu backend (simpan efek nama + status pil): tunggu user pilih efek dan upload zip backend-koyami terbaru
- Versi warna-warni ditolak. Diminta gaya Discord: preview_gaya_nama.png (Solid, Gradient, Neon, Toon, Pop; satu warna pilihan user). KODE BELUM DIUBAH, masih butuh zip backend
- Gaya Discord dan versi sebelumnya dihapus. Diminta: gaya seperti foto logo (warna + efek saja, tanpa ikon)
- preview_gaya_nama.png diganti: Angel, Ocean, Velvet, Pastel Wave. Menunggu persetujuan + zip backend-koyami. KODE BELUM DIUBAH

## 2026-12-24 — Gaya nama Premium (Ocean & Pastel Wave) + toggle pil
- Dipilih nomor 2 (Ocean) dan 4 (Pastel Wave)
- App selesai: NameFx.kt (baru), menu Preferensi di Tampilan Koyami Premium, toggle "Tampilkan pil Premium"; efek di chat, komentar, profil, pop up, header
- BELUM: backend. PATCH v1/auth/me/style harus menerima nameFx ("", "ocean", "wave") dan hidePill (boolean); keduanya dikirim di auth/me, user publik, user komentar/chat. Tanpa ini pilihan tidak tersimpan
- Belum dites build. Lanjut di akun lain: upload point.md + koyami_app_terbaru.zip + zip backend-koyami

## 2026-12-24 — Gaya nama & toggle pil dibatalkan
- Semua kode gaya nama (Ocean, Pastel Wave) dan toggle pil Premium dihapus, NameFx.kt dibuang. Dikerjakan nanti
- Perubahan lain tetap ada. koyami_app_terbaru.zip sudah dibuat ulang, belum dites build

## 2026-12-24 — Panel Admin: menu pintasan
- Tab geser diganti halaman pintasan berkelompok (Moderasi, Konten, Event & promo, Sistem), 4 kolom; kembali = balik ke pintasan; lencana jumlah laporan
- File: app/src/main/java/id/koyami/app/Admin.kt
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip diperbarui

## 2026-12-24 — Ketuk untuk gulir: ketukan cepat
- Keluhan: ketuk cepat terasa berhenti-berhenti lalu lompat jauh
- Penyebab: jarak tiap ketukan dijumlahkan dan animasi diulang dari kecepatan nol
- Perbaikan: ketukan beruntun tidak dijumlahkan (maks. satu langkah dari posisi sekarang), kecepatan diteruskan pakai spring (Detail.kt, tapStep). Mode horizontal tidak diubah
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip diperbarui

## 2026-12-24 — Bisa diketuk saat animasi gulir
- Diminta: saat animasi berjalan, layar tetap bisa diketuk (tidak terasa ngebug)
- Perbaikan: animasi ketuk-gulir pakai dispatchRawDelta, sentuhan tidak menghentikannya. Geser jari atau ketuk tengah = animasi berhenti (Detail.kt)
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip diperbarui

## 2026-12-24 — Ikon Coins di layar baca bisa dipencet
- Ikon lingkaran Coins sekarang bisa diketuk, muncul toast progres (%) atau "sudah didapat" (Detail.kt)
- Aksi toast ini pilihan Claude, bisa diganti (mis. buka riwayat Coins)
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip diperbarui
- Dibuat preview_ikon_coins.png (tiruan). Teks toast dipendekkan jadi "Progres Coins X%" supaya tidak menutup ikon

## 2026-12-24 — Ikon Coins diarahkan ke Shop?
- Saran: jangan langsung ke Shop (memutus bacaan, rawan kepencet). Lebih cocok popup kecil berisi progres + tombol "Buka Shop"
- KODE BELUM DIUBAH, menunggu pilihan

## 2026-12-24 — Popup info Coins
- Diminta: yang bagus dan jelas, BUKAN ke Shop
- Ketuk ikon Coins = popup kecil: persen, bar progres, 4 syarat; ketuk di luar untuk menutup. Toast diganti (Detail.kt)
- Status: selesai diedit, belum dites build. koyami_app_terbaru.zip diperbarui

## 2026-12-24 — Ketuk coin buka halaman hadiah seperti screenshot?
- Saran: tidak cocok dari layar baca (halaman penuh memutus bacaan). Cocok sebagai halaman "Hadiah Coins" tersendiri (check-in 7 hari + misi), dibuka dari profil/Shop. Popup kecil tetap di reader
- Check-in dan misi berhadiah butuh backend. KODE BELUM DIUBAH, menunggu pilihan
- Keputusan: halaman hadiah TIDAK dibuat. Popup info Coins tetap dipakai

## 2026-12-24 — Animasi ketuk-gulir dipercepat
- Keluhan: lelet. Spring stiffness 220 -> 700 (Detail.kt). Belum dites build; zip diperbarui

## 2026-12-24 — Ikon Global Chat baru
- Bola dunia diganti dua balon obrolan bertumpuk (GlobalChatIcon di Chat.kt), preview_ikon_chat.png. Belum dites build; zip diperbarui
- Ikon dirapikan (balon belakang transparan, tanpa garis); kode yang diubah dicek manual, build tetap belum dites

## 2026-12-24 — Posisi stiker saat komen
- Cek urutan stiker vs teks di Social.kt (komentar) dan Chat.kt. Tidak ada kode diubah
- Diputuskan: stiker di bawah teks. Chat.kt dan DirectChat.kt diubah (komentar sudah begitu). Belum dites build; zip diperbarui

## 2026-12-24 — Kolom kirim chat pribadi
- Disamakan dengan Global Chat (ComposerBar); posisi foto profil diganti ikon stiker (Chat.kt, DirectChat.kt). Belum dites build; zip diperbarui

## 2026-12-25 — Privasi profil (Profil privat)
- Diminta: "tambahin bisa privasi profil"
- Sudah ada sebelumnya: sembunyikan "Sedang dibaca", Favorit, terakhir dilihat
- Ditambah: saklar "Profil privat" di Pengaturan > Privasi. Bukan teman hanya melihat foto, nama, level, lencana, teman, tombol teman; bio, XP/komentar, juara, riwayat, favorit terkunci
- Asumsi Claude: teman tetap bisa melihat semua (bisa diubah)
- File: migrations/081_profile_private.sql, services/auth.ts, routes/auth.ts, routes/activity.ts, Auth.kt, PrivacyScreen.kt, UserProfile.kt
- Status: belum dites build. Wajib: migrasi 081 + deploy backend DULU, baru rilis APK
- Lanjut di akun lain: upload point.md, koyami_app_privasi.zip, backend_koyami_privasi.zip
- 2026-12-25: diminta lihat hasil tampilan privat (dibuat gambaran tiruan). Diperbaiki: jumlah teman tetap tampil saat terkunci (UserProfile.kt). Belum dites build
- 2026-12-25: Privasi profil jadi 3 pilihan: Publik / Teman / Hanya saya (pemilik selalu bisa melihat). Menggantikan saklar "Profil privat". Jalankan migrasi 081 lalu 082. Belum dites build
- 2026-12-25: ikon gembok di layar terkunci dihapus; teks: 'Akun ini privat' + 'Tambahkan sebagai teman...' (Teman) / 'Isi profil ini hanya bisa dilihat pemiliknya.' (Hanya saya). Belum dites build
- 2026-12-25: popup blokir diberi penjelasan akibatnya; laporan: pilih jenis dulu lalu Kirim (Friends.kt). CATATAN: backend zip yang diunggah tidak punya rute v1/blocks, perlu dicek. Belum dites build
- 2026-12-25: pil Premium di profil tetap tampil untuk admin (Xp.kt: ProfileTags, StatusLabels). Belum dites build
- 2026-12-25: XP tidak disingkat (278283882 tampil penuh) di profil & papan peringkat (UserProfile.kt, Leaderboard.kt). Belum dites build
- 2026-12-25: pil 'Tampilan untuk orang lain' di mode pratinjau dihapus (UserProfile.kt). Belum dites build
- 2026-12-25: loading komik di layar baca diganti cincin + persen (Tiles.kt ComicLoader, Detail.kt 'Memuat chapter…'). Belum dites build
- 2026-12-25: cover komik dapat efek cahaya lewat (shimmer) selama memuat, hilang saat gambar tampil (Ui.kt Img). Belum dites build
- 2026-12-25: detail komik berantakan (screenshot). Usulan: samping cover hanya judul, author, 1 baris rating·status·tipe; genre 1 baris geser di bawah cover. KODE BELUM DIUBAH, menunggu setuju
- 2026-12-25: usulan detail komik rapi disetujui dan dipasang (Detail.kt). Tombol +N genre diganti baris geser. Belum dites build
- 2026-12-25: tombol detail komik dibuat ulang: satu baris (Baca lebar + Favorit & Koleksi bulat) (Detail.kt). Belum dites build
- 2026-12-25: garis tab aktif selebar teks, di profil (History/Favorit) dan detail komik. Belum dites build
- 2026-12-25: diminta "remake tampikan profile & komentar agar sebelum di laporkan ada karna apa". Dibuat satu dialog alasan (profil + komentar), alasan komentar disimpan & tampil di tab Laporan admin. Wajib migrasi 083 + deploy backend. Belum dites build. Catatan: laporan profil (user_reports) belum tampil di panel admin; laporan chat belum pakai alasan
- 2026-12-25: rate limit di layar Privasi. 3 pilihan diganti 1 saklar "Akun privat" (aktif = hanya teman), PATCH /auth/me dinaikkan 10 -> 40/menit, pesan rate limit jadi bahasa Indonesia. Perlu deploy backend + build APK. Belum dites build
- 2026-12-25: saklar "Akun privat" dipindah ke kartu "Profil publik" (baris pertama), bagian "Akun" dihapus. Belum dites build
- 2026-12-25: dialog lapor diberi lingkaran pilihan (radio) sejak awal, terisi saat dipilih (Friends.kt). Belum dites build
- 2026-12-25: diminta "spil hasil", ditampilkan gambaran tiruan dialog lapor + saklar Akun privat (bukan screenshot asli)
- 2026-12-25: chat teman: tombol kirim jadi ikon kirim saja di ujung kanan kolom tulis (ComposerBar, stickerAsAvatar). Global Chat & komentar tidak diubah. Belum dites build
- 2026-12-25: remake tampilan Library (Screens.kt): judul "Pustaka" + jumlah komik + tombol cari, tab garis bawah, kartu riwayat baru (cover lebih lebar, tombol lanjut chapter, hapus ikon X). Belum dites build
- 2026-12-25: diminta "spil hasil" Library, ditampilkan gambaran tiruan tab Riwayat (bukan screenshot asli)
- 2026-12-25: profil sendiri tidak lagi terkunci saat akun privat; ada pil penanda "Akun privat · hanya teman" (UserProfile.kt, routes/activity.ts). Perlu deploy backend + build APK. Belum dites build
- 2026-12-25: ditanya apakah 3 pilihan privasi sudah dihapus: di layar sudah (jadi 1 saklar); nilai "private" (hanya saya) masih ada di backend. Ditawarkan dibersihkan, menunggu jawaban
- 2026-12-25: "Hanya saya" dihapus total (backend + app). Migrasi 084 memindah akun lama ke "hanya teman". Deploy backend + jalankan 084. Belum dites build
- 2026-12-25: teks "Sembunyikan Sedang dibaca" diganti "Sembunyikan History" (PrivacyScreen.kt). Belum dites build
- 2026-12-25: ditanya kurang apa lagi; saran: build dulu, cek fitur blokir di server, laporan profil di panel admin, alasan laporan chat. Menunggu pilihan
- 2026-12-25: blokir dibuat di backend (migrasi 085, /v1/blocks, friends.ts, social.ts): hapus pertemanan, tahan permintaan & pesan. Komentar/Global Chat tidak disaring server. Belum dites
- 2026-12-25: komentar, balasan, Global Chat & pratinjaunya disaring dari user yang diblokir (di app: Social.kt, Chat.kt). Pin & kutipan balasan belum disaring. Belum dites build
- 2026-12-25: blokir disaring juga di pesan sematan, kutipan balasan, jumlah komentar, hitungan belum dibaca; yang diblokir tidak bisa melihat isi profil (auth.ts canView). Deploy backend + build APK. Belum dites
- 2026-12-25: ditanya sekarang kurang apa: build+tes, laporan profil di panel admin, alasan laporan chat. Menunggu pilihan
- 2026-12-25: panel admin dibuat ulang (menu chip di atas, langsung tampil Ringkasan); laporan Global Chat pakai alasan (migrasi 086). Laporan profil di panel admin BELUM. Belum dites build
- 2026-12-25: laporan profil tampil di panel admin (tab Laporan > Profil: alasan, Abaikan, Lihat profil). Deploy backend + build APK. Belum dites build
- 2026-12-25: intro app dibuat ulang, sederhana: logo + KOYAMI fade masuk lalu keluar; putaran semanggi, zoom meledak, dan katakana dihapus (Login.kt, MainActivity.kt). Source: koyami_app_fix10.zip. Belum dites build
- 2026-12-25: diminta "spil hasil" intro baru, dibuat GIF tiruan (bukan rekaman asli)
- 2026-12-25: intro fade sederhana ditolak ("yang lain"). Ditawarkan 3 pilihan: A kelopak muncul satu-satu, B logo geser lalu nama terbuka di samping, C logo terungkap dari bawah + garis. KODE MENUNGGU PILIHAN (sementara masih versi fade)
- 2026-12-25: intro pilihan B dipasang (logo muncul, geser, nama terbuka di samping) di Login.kt; dipakai juga di layar login. Belum dites build
- 2026-12-25: ditanya efek masuk ke dalam manhwa; dibuat contoh intro_manhwa.gif (logo, halaman panel, zoom masuk panel jadi beranda). KODE BELUM DIUBAH, menunggu setuju
- 2026-12-25: user kirim video referensi (intro AniBiPlay); intro diganti mengikuti gerakannya: logo+nama+versi, nama memudar, logo membesar tembus ke beranda (Login.kt, MainActivity.kt). Ganti intro B. Belum dites build
- 2026-12-25: urutan intro diubah: logo, nama terbuka dari samping, tertutup lagi jadi logo saja, lalu memudar sambil membesar (Login.kt). Belum dites build
- 2026-12-25: diminta intro yang cocok dengan efek zoom logo: nama terbuka/tertutup dipercepat, logo mengecil sedikit lalu membesar ke beranda (Login.kt). Belum dites build
- 2026-12-25: diminta 5 contoh intro; dibuat intro_5_contoh.gif (1 nama dari samping, 2 kelopak merapat, 3 logo naik, 4 beranda terlihat di dalam logo, 5 detak 2x). Kode masih versi 1, menunggu pilihan
- 2026-12-25: user pilih contoh nomor 1 (sudah ada di kode). File final: Login.kt + MainActivity.kt. Belum dites build
- 2026-12-25: intro nomor 1 ditambah cahaya lewat di logo+nama dan diperpanjang (total sekitar 3 detik) (Login.kt). Belum dites build
- 2026-12-25: cahaya lewat di intro dibuat gaya premium (kilau emas dua garis) (Login.kt). Belum dites build
- 2026-12-25: cahaya intro diganti putih, logo tidak digelapkan; sinar lewat di latar belakang logo (Login.kt). Belum dites build
- 2026-12-25: cahaya lewat dihapus; intro dibuat lebih luwes: logo memantul masuk sambil sedikit berputar, huruf KOYAMI naik satu-satu, tutup, lalu zoom (Login.kt). Belum dites build
- 2026-12-25: seluruh project dibungkus zip (koyami_app_intro.zip), berisi intro versi luwes. Belum dites build
- 2026-12-25: ditanya tombol "Semua" di Lanjutkan Membaca mengarah ke mana: ke tab Pustaka; tidak ada kode diubah
- 2026-12-25: tombol "Semua" di Lanjutkan Membaca sekarang langsung ke Pustaka > Riwayat (Screens.kt, MainActivity.kt); zip diperbarui. Belum dites build
- 2026-12-25: ditanya apa yang perlu diremake lagi. Saran: build+tes dulu; lalu samakan gaya kartu tab Bookmark/Terunduh/Komentar dengan Riwayat; lalu layar login biar serasi dengan intro. Menunggu pilihan
- 2026-12-25: layar login dibuat ulang: 3 kolom cover bergulir pelan, logo+nama, judul baru, tombol Google & "Lanjut tanpa masuk" berbentuk pil (Login.kt). Zip diperbarui. Belum dites build
- 2026-12-25: remake layar login dibatalkan ("gausah deh"), dikembalikan ke tampilan lama (intro baru tetap). Zip diperbarui. Belum dites build
- 2026-12-25: "remake intro apk lebih bagus lebih enak": intro dihaluskan (Login.kt). Tanpa pantulan/putaran, nama meluncur dari samping logo, lalu tertutup, logo mengecil sedikit dan membesar ke beranda, sekitar 2,5 detik. Beranda dimuat saat logo diam supaya animasi keluar tidak patah. Preview intro_baru.gif (tiruan). Zip: koyami_app_intro_v2.zip. Belum dites build, menunggu pendapat
- 2026-12-25: versi v2 dinilai sama saja, diminta seperti menggambar logo. Login.kt: garis logo digambar per kelopak dengan titik pena, terisi tinta dari tengah, logo mengecil, nama KOYAMI terbuka, tertutup, zoom ke beranda (sekitar 3 detik). Preview intro_gambar.gif (tiruan). Zip: koyami_app_intro_v3.zip. Belum dites build
- 2026-12-25: diminta 3 contoh ide intro lain: 1 tetes tinta jadi logo, 2 balik halaman ke beranda, 3 panel komik menyusun logo (intro_3_ide.gif, tiruan). KODE BELUM DIUBAH (masih versi gambar logo, v3), menunggu pilihan
- 2026-12-25: dipilih tetes tinta, dengan cipratan saat jatuh. Login.kt: tetesan jatuh, cipratan + percikan + riak, logo meresap, nama KOYAMI di bawah, memudar ke beranda (sekitar 2,4 detik; layar login ikut). Preview intro_cipratan.gif (tiruan). Zip: koyami_app_intro_v4.zip. Belum dites build
- 2026-12-26: logo intro diperbesar (96dp ke 180dp, nama 28sp ke 34sp); awal intro & splash Android 12+ kosong tanpa logo, lalu kelopak mekar (Login.kt, ic_splash.xml). Zip: koyami_app_intro_v7.zip. Belum dites build
- 2026-12-26: diminta "spil hasil" intro v7, dibuat GIF tiruan intro_v7.gif (bukan rekaman asli). Kode tidak diubah
- 2026-12-26: optimasi HP kentang (RAM <= 4 GB): shimmer, kilau pil Lv/Premium, animasi frame avatar, segel admin, api streak dibuat diam; cover lebih kecil; cache gambar 20% (Data, Effects, Xp, Frames, Streak, Ui .kt). Zip: koyami_app_v8.zip. Belum dites build; ingat tes pakai APK release, bukan debug
- 2026-12-26: minigames diisi (Minigames.kt): 2048, Cocok Kartu, Tic Tac Toe lawan bot; offline, tanpa hadiah koin. Zip: koyami_app_v9.zip. Belum dites build
- 2026-12-26: Minigames dihapus, diganti menu Tamat (daftar komik tamat, rating tertinggi) di posisi yang sama (Events, MainActivity, Screens .kt). Zip: koyami_app_v10.zip. Belum dites build
- 2026-12-26: menu Tamat ditolak, diganti Statistik (membuka layar statistik baca yang sudah ada). Zip: koyami_app_v11.zip. Belum dites build
- 2026-12-26: ditanya opsi lain pengganti slot ke-4: Unduhan, Rekomendasi, Riwayat, Acak Komik. Menunggu pilihan, kode tidak diubah
- 2026-12-26: minta opsi lain lagi: Jadwal Update, Bingkai Avatar, Chat, Request Komik, atau hapus slot. Menunggu pilihan
- 2026-12-26: menu Statistik diganti Misi harian (baca 5 & 15 chapter, 1 komentar, 1 simpan komik; hadiah koin, diverifikasi server). App: Missions.kt, Data, Events, MainActivity. Backend: coins.ts, commerce.ts (GET /v1/missions, POST /v1/missions/:id/claim), tanpa migrasi. Zip: koyami_app_v12.zip + backend_koyami_misi.zip. Belum dites; deploy backend dulu
- 2026-12-26: diminta tampilan misi, dibuat gambar tiruan misi.png (progres contoh). Kode tidak diubah
- 2026-12-26: banner gambar ditambahkan di atas layar Misi (drawable-nodpi/banner_misi.webp, Missions.kt). Zip: koyami_app_v13.zip. Belum dites build
- 2026-12-26: daftar misi dipercantik (ikon & warna per misi, koin emas, ringkasan jumlah selesai) di Missions.kt. Zip: koyami_app_v14.zip. Belum dites build
- 2026-12-26: misi ditambah jadi 9 (buka app, baca 30, komentar 3, simpan 3, dapat 3 suka). Ubah backend coins.ts + ikon di Missions.kt. Zip: koyami_app_v15.zip + backend_koyami_misi_v2.zip. Belum dites
- 2026-12-26: ikon di awal kartu misi dihapus (Missions.kt). Zip: koyami_app_v16.zip. Belum dites build
- 2026-12-26: perbaikan spotlight beranda nyangkut (Ui.kt: geser otomatis mulai lagi setelah disentuh, posisi tengah dirapikan). Zip: koyami_app_v17.zip. Belum dites build/di HP
- 2026-12-26: tampilan leaderboard dirapikan (Leaderboard.kt: judul lebih kecil, angka XP pakai pemisah ribuan & rata kanan, podium bertingkat). Zip: koyami_app_v18.zip. Belum dites build
- 2026-12-26: dibuat gambar tiruan leaderboard.png (data contoh). Kode tidak diubah
- 2026-12-26: ikon pensil ditambahkan di kiri atas layar profil, membuka edit profil (ProfileMenu.kt). Zip: koyami_app_v19.zip. Belum dites build
- 2026-12-26: ditanya sumber avatar frame bergerak gaya Discord. Saran: jangan pakai aset resmi Discord; pakai komisi (VGen), aset itch.io (cek lisensi), atau dibuat di kode app. Menunggu tema pilihan
- 2026-12-26: ide fitur baru: gulir otomatis, komentar spoiler tersembunyi, request komik, widget lanjut baca. Menunggu pilihan
- 2026-12-26: minta ide lain: kunci aplikasi, tombol volume untuk gulir, pengingat istirahat, rekap bulanan. Menunggu pilihan
- 2026-12-26: minta ide yang lebih berguna: unduh otomatis chapter baru, cadangkan koleksi, tandai dibaca massal, catatan per komik. Menunggu pilihan
- 2026-12-26: minta ide lagi. Saran: build & tes dulu v19 sebelum menambah fitur; ide lain: bagikan panel, komik mirip, mode satu tangan. Menunggu pilihan
- 2026-12-26: diminta kirim file final: koyami_app_v19.zip + backend_koyami_misi_v2.zip. Belum dites build
- 2026-12-26: ditanya cara merapikan menu Event/Teman/Shop/Misi + kartu Chat Global di beranda. Saran: gabung jadi satu kartu (menu di atas, garis tipis, chat di bawah), buang garis pemisah antar ikon, tinggi dipadatkan. File terkait: Events.kt (HomeMenu), Chat.kt (ChatPromo). Source: koyami_app_v19.zip. Kode belum diubah, menunggu persetujuan
- 2026-12-26: diminta lihat hasilnya, dibuat gambar tiruan beranda_rapi.png (kartu digabung). Kode belum diubah
- 2026-12-26: model gabung dinilai kurang. Dibuat pilihan_menu.png: A ikon bulat + chat tipis, B bento (chat besar kiri, menu 2x2 kanan), C grid 2x2 mendatar. Menunggu pilihan, kode belum diubah
- 2026-12-26: diterapkan model A: menu jadi ikon bulat tanpa kotak, Chat Global jadi satu baris tipis (Events.kt, Chat.kt). Jam dan avatar pengirim di kartu chat dihilangkan. Zip: koyami_app_v20.zip. Belum dites build
- 2026-12-26: minta model lain. Dibuat pilihan_menu_2.png: D satu baris (chat di tengah), E chat di atas + menu pil, F daftar dalam satu kartu. Menunggu pilihan. v20 (model A) sudah dibuat tapi belum dipilih
- 2026-12-26: dipilih menu satu baris + Chat Global bentuk pil di bawahnya. Tiruan hasil_pil.png. Kode (v20) belum disesuaikan, menunggu persetujuan
- 2026-12-26: ikon Misi diganti dari bendera jadi target (Ic.kt: Ic.Target, Events.kt). Menu satu baris dalam satu kartu + Chat Global pil diterapkan. Zip: koyami_app_v21.zip. Belum dites build
- 2026-12-26: ikon Misi diganti jadi ikon task/papan ceklis (Ic.Task). Zip: koyami_app_v22.zip. Belum dites build
- 2026-12-26: ditanya apakah Chat Global ada PP user. Avatar pengirim (beserta frame) dipasang lagi di pil (Chat.kt). Zip: koyami_app_v23.zip. Belum dites build
- 2026-12-26: perbaikan kartu event hilang-timbul (data event dipakai bersama beranda & layar Event) dan delay klaim event/misi serta beli Shop: tampilan langsung berubah, server menyusul, dikembalikan kalau gagal (Events, Screens, Shop, Missions .kt). Zip: koyami_app_v24.zip. Belum dites build
- 2026-12-26: tanda misi/event yang sudah diklaim diganti jadi label hijau 'Sudah diklaim' tanpa centang (Missions.kt, Events.kt). Zip: koyami_app_v25.zip. Belum dites build
- 2026-12-26: diminta lihat hasil klaim misi, dibuat tiruan hasil_klaim_misi.png. Kode tidak diubah
- 2026-12-26: warna klaim disesuaikan tema app: tombol Klaim pakai warna aksen, 'Sudah diklaim' abu-abu (Missions.kt, Events.kt). Zip: koyami_app_v26.zip. Belum dites build
- 2026-12-26: popup hadiah saat klaim misi & event (referensi WebComics, warna tema app): RewardPopup.kt, Missions.kt, Events.kt. Tiruan popup_klaim.png. Zip: koyami_app_v27.zip. Belum dites build
- 2026-12-26: popup klaim dirapikan: koin besar dengan logo Koyami + cahaya emas, angka emas (RewardPopup.kt). Tiruan popup_klaim_v2.png. Zip: koyami_app_v28.zip. Belum dites build
- 2026-12-26: unduhan custom (menu 'Pilih sendiri' di detail komik) dan batas akun gratis 1 komik per hari di aplikasi (Downloads.kt). Backend belum diubah: kuota chapter server masih berlaku, perlu koyami_backend. Zip: koyami_app_v29.zip. Belum dites build
- 2026-12-26: ditanya cara kerja ekstensi aplikasi baca komik (gaya Mihon/Tachiyomi): plugin APK terpisah per sumber, berisi scraper yang dipakai aplikasi utama. Belum ada keputusan menerapkannya di Koyami
- 2026-12-26: diminta rapikan tampilan mode tamu (lanjut tanpa masuk). Menunggu screenshot / halaman mana yang dimaksud. Kandidat: banner Pustaka (Screens.kt), Beranda, Profil. Kode belum diubah
- 2026-12-26: rombak semua tampilan mode tamu dengan gaya seragam (GuestUi.kt: GuestCard & GuestBar): header beranda, pustaka, komentar, chat, misi, event, peringkat, teman, profil. Zip: koyami_app_v30.zip. Belum dites build

## 2026-12-27
- Komiku "Gagal di detail: daftar chapter kosong" (tadinya aktif). Penyebab pasti belum terverifikasi, komiku.org tidak bisa diakses dari sandbox
- Health check sekarang mencoba sampai 3 komik, bukan cuma 1 (scraper.ts)
- Domain server: https://koyami12.up.railway.app/ . /health = DB/Redis/storage, /v1/admin/providers/health = cek scraper (token owner)
- Admin > Scraper: ketuk kartu untuk lihat log (komik yang dites, URL, status HTTP, ukuran, judul halaman) + tombol Salin log
- File: backend src/core/trace.ts (baru), src/services/scraper.ts; app Data.kt, Admin.kt. trace.ts dites kecil, sisanya belum di-typecheck/build
- Berikutnya: deploy, build app, Cek ulang, salin log Komiku lalu kirim
- Dibungkus: koyami_backend_v10.zip + koyami_app_v34.zip

- Ditanya: folder test di app (app/src/test) buat apa? Isinya ReadingTest.kt, unit test aturan Coins saat baca (ReadGuard) dan persen progres (readPercent). Tidak ikut masuk APK, boleh dibiarkan. Kode tidak diubah
- File yang diterima: koyami_app_v34.zip + koyami_backend_v11.zip
- Diminta hapus folder test: app/src/test dan dependensi junit dihapus. Belum dites build. Zip: koyami_app_v35.zip
- Ditanya: folder test backend dihapus juga? Ada 21 file test (coins, auth, security, dll). Saran: jangan dihapus. Backend tidak diubah, menunggu keputusan
- Ditanya: supaya Coins user tidak nganggur? Shop sekarang: Premium, frame, tema, kartu. Saran: item sekali pakai (pelindung streak, kuota unduh tambahan, sorot pesan chat), lalu giveaway oleh user dan item edisi terbatas. Kode belum diubah, menunggu pilihan
- Dikerjakan: Pelindung Streak (300 Coins, maks. 2, otomatis terpakai; hari yang diselamatkan ikut dihitung streak) dan Tiket Unduhan (150 Coins = 5 chapter, tidak hangus, dipakai setelah kuota harian habis)
- Batas akun gratis "1 komik per hari" dihapus; berlaku kuota server 20 chapter/hari untuk komik apa saja (DL_QUOTA_LIMIT)
- Backend: migrations/087, services/shield.ts, shop.ts, xp.ts, downloadQuota.ts, commerce.ts. App: Shop.kt, Downloads.kt, Data.kt
- Belum dites build/jalan. Urutan: migrasi 087 + deploy backend, lalu build APK. Zip: koyami_app_v36.zip + koyami_backend_v12.zip
- Diminta: gratis pelindung streak 3x, lebih dari itu beli pakai Coins, reset tiap bulan. Dikerjakan: jatah gratis per bulan kalender (WIB) dipakai dulu, baru pelindung beli (tidak hangus, maks. 2). Migrasi 088. Belum dites. Zip: koyami_app_v37.zip + koyami_backend_v13.zip
- Ditanya: perlu jual boost XP di Shop? Saran: cocok hanya kalau menambah XP level saja, bukan XP season (biar papan peringkat adil). Belum prioritas, tes pelindung streak dan tiket dulu. Kode belum diubah
- Screenshot detail komik: ikon share menimpa tab Comments saat tab menempel. Perbaikan: saat menempel, share disembunyikan dan pindah ke menu titik tiga, tab diberi ruang kanan (Detail.kt). Belum dites build. Zip: koyami_app_v38.zip
- Diminta: pil di komentar (detail komik & chapter) kebesaran, samakan dengan Public Chat. Pil "Top N Season" di komentar 9 -> 7 (Social.kt); pil Lv., Admin, Premium dan kolom tulis sudah sama. Belum dites build. Zip: koyami_app_v39.zip
- Screenshot menu komentar masih kotak. Diganti ke menu membulat seperti Public Chat (KoMenu) dengan ikon (Social.kt). Menu share/titik tiga detail, folder, dan profil juga dibulatkan (Detail.kt, Folders.kt, UserProfile.kt). Belum dites build. Zip: koyami_app_v40.zip
- Diminta: menu di Public Chat agak kebesaran, sesuaikan juga yang lain. KoMenu diperkecil (lebar 210 -> 164dp, teks 15 -> 13sp, ikon 20 -> 17dp, baris lebih rapat, sudut 22 -> 16dp); berlaku di semua menu yang memakainya. Belum dites build. Zip: koyami_app_v41.zip
- Ditanya: titik tiga di profil sudah? Menunya sudah membulat tapi isinya belum ikut mengecil. Isi menu profil, detail komik, dan folder diganti ke KoMenuItem (kecil + ikon). Belum dites build. Zip: koyami_app_v42.zip
- Keputusan: ukuran menu sekarang (v42) sudah pas, jangan diperkecil lagi
- Diminta: remake share komik. Panel baru (Friends.kt, ShareComicDialog): kartu komik, deretan Chat Global + teman (bisa pilih banyak), pesan opsional, tombol Kirim; kalau belum memilih ada Salin tautan dan Aplikasi lain. Ikon share di detail langsung membuka panel ini (Detail.kt). Belum dites build. Zip: koyami_app_v43.zip
- Diminta spil hasil share komik: dibuat gambar tiruan preview_share_komik.png (bukan screenshot asli)
- Diminta: pilih komik di Public Chat (ikon komik) dibuat ringkas. Halaman penuh diganti panel bawah setengah layar: kolom cari + grid cover, ketuk = pilih (ComicChat.kt; berlaku juga di chat teman bila memakai picker yang sama). Belum dites build. Zip: koyami_app_v44.zip
- Diminta: sisa waktu season di atas leaderboard, simpel. Ditambah teks "Sisa N hari" di kanan atas sebelah ikon info, hanya di tab XP (Leaderboard.kt). Belum dites build. Zip: koyami_app_v45.zip
- Diminta: pakai font gg sans (file dikirim user). Poppins (satu file Bold untuk semua ketebalan) diganti gg sans Regular/Medium/SemiBold/Bold; val Poppins -> AppFont (Ui.kt, Chat.kt, Detail.kt, PlusScreen.kt, README.md). Teks biasa jadi lebih tipis dari sebelumnya. Catatan: gg sans font milik Discord, ada risiko lisensi. Belum dites build. Sumber: koyami_app_v53, hasil: koyami_app_v54.zip
- Diminta: balikin font. Kembali ke Poppins (kode sama dengan v53). Zip: koyami_app_v55.zip
- Diminta: Poppins jangan terlalu besar. Semua teks dikecilkan ~8% (MainActivity.kt, TEXT_SCALE = 0.92f; naikkan/turunkan angka ini kalau perlu). Belum dites build. Zip: koyami_app_v56.zip
- Diminta lihat hasil: dibuat gambar tiruan preview_ukuran_font.png (sebelum/sesudah, data contoh, bukan screenshot)
- Ditanya font yang cocok untuk app komik (screenshot beranda). Dibuat pilihan_font.png: Poppins, Outfit, DM Sans, Montserrat, Work Sans, Open Sans. Menunggu pilihan, kode belum diubah
- Dipilih Outfit (nomor 2). Dipasang Regular + Bold (Ui.kt, AppFont), TEXT_SCALE 0.92 -> 0.96 karena Outfit lebih ramping. Belum dites build. Zip: koyami_app_v57.zip
- Outfit dinilai terlalu kecil. Kembali ke Poppins ukuran semula, tanpa pengecilan (kode sama dengan v53). Zip: koyami_app_v58.zip
- Diminta Poppins diperkecil sedikit saja: TEXT_SCALE = 0.96f (4%, MainActivity.kt). Belum dites build. Zip: koyami_app_v59.zip
- Ikon Coins di reader: tombol X (sembunyikan) dihapus dan tidak bisa digeser lagi, posisi tetap di kanan atas (Detail.kt). Saklar 'Ikon Coins' di Settings reader tetap ada. Belum dites build. Zip: koyami_app_v60.zip


## Update 2026-12-27 — ProfileCord bundle integration
- Added Shop frame item `frame_profilecord_bundle` (1,500 Coins) through backend migration `087_profilecord_bundle.sql`.
- Added backend frame allowlist entry `profilecord_bundle`.
- Added static Fire avatar decoration, Totality layered profile header, and Red Mana nameplate to Android resources.
- Integrated custom rendering in `Premium.kt`, `ProfileCord.kt`, and `UserProfile.kt`.
- Kept source manifest/metadata and `NOTICE-ProfileCord.txt`; verify redistribution permissions before public/commercial release.
- APK build not verified: Gradle wrapper could not download Gradle 8.9 because this environment has no network access.

- 2026-12-28: 6 border gambar animasi ditambahkan (tangan, leopard, kelinci, venom, tengkorak, mata): ImageFrames.kt, res/raw, drawable-nodpi. Bergerak di Android 9+ (diam di HP RAM <= 4 GB). Item Shop di backend belum ditambahkan. Belum dites build

## 2026-12-29 — Bundle dibatalkan, bingkai diganti APNG
- Efek profil selayar dan tab Bundle dihapus semua (Shop.kt, UserProfile.kt, Popups.kt kembali seperti sebelumnya, ProfileEffects.kt dan fx_*.webp dibuang)
- 6 bingkai bergerak tidak pakai webp lagi: res/raw/frame_*.png (APNG asli), drawable-nodpi/frame_*_still.png
- Pemutar: library com.github.penfeizhou.android.animation:apng:3.0.5 (ImageFrames.kt, build.gradle.kts). Bergerak di semua Android yang didukung (minSdk 24), diam di HP RAM <= 4 GB
- Di repo, hapus file lama: res/raw/frame_*.webp, drawable-nodpi/frame_{tangan,leopard,kelinci,venom,tengkorak,mata}_still.webp, ProfileEffects.kt, res/raw/fx_*
- Bingkai lain (sakura, momiji, kitsune, angel, coral) tidak diubah, masih webp
- Item Shop 6 bingkai di backend belum ditambahkan. Belum dites build
- Lanjut di akun lain: upload point.md + koyami_app_bingkai.zip

## 2026-12-29 — Diamond dipasang
- Keputusan: 6 bingkai bergerak dibeli pakai Diamond; Rp15.000 = 1400 Diamond
- Harga: Leopard 400, Kelinci 450, Mata 700, Tangan 800, Tengkorak 900, Venom 1000 (diskon Premium tidak berlaku untuk Diamond)
- Backend: migrations/091_diamonds.sql, services/diamonds.ts, shop.ts, coins.ts, commerce.ts, store.ts, backup.ts. Endpoint PATCH /v1/admin/users/:id/diamonds. Tes coins + diamonds lolos; typecheck penuh tidak bisa (tanpa node_modules)
- App: Diamonds.kt (ikon berlian pink-ungu, beda dari ikon Premium biru), Shop.kt, Histories.kt, Data.kt, Admin.kt, AboutScreen.kt. Belum dites build
- Top up manual: tombol "+" di saldo Diamond membuka SociaBuzz, user tulis ID #nomor, admin isi lewat panel (ada tombol +1400)
- Diamond tidak bisa di-giveaway/transfer. Pembelian lama pakai Coins tetap dimiliki
- Urutan rilis: deploy backend (migrasi 090 dan 091) dulu, baru APK
- Lanjut di akun lain: upload point.md + koyami_app_diamond.zip + koyami_backend_diamond.zip

## 2026-12-29 — Pembelian Diamond ditunda
- SociaBuzz dihapus dari top up Diamond; popup sekarang hanya "Pembelian belum dibuka, segera hadir" (Shop.kt, AboutScreen.kt)
- Diamond untuk sementara hanya bisa diisi admin lewat panel
- Baris "Dukung developer" (SociaBuzz) di Tentang Koyami tidak diubah
- Zip app terbaru: koyami_app_diamond.zip; backend tidak berubah

## 2026-12-29 — Ukuran diringankan
- Keluhan: ukuran 14 MB, penyebabnya 6 bingkai APNG (12,5 MB)
- Dikompres: 288px -> 240px, grayscale 8 tingkat (leopard tetap berwarna 16 tingkat), jumlah frame tetap; gambar diam ikut diperkecil
- Zip: koyami_app_diamond.zip. Belum dites build/di HP

## 2026-12-29 — Kartu share profil di chat teman
- Diminta: tampilan seperti kartu share TikTok, tanpa media, "+Ikuti" jadi "View" warna putih
- Profil yang dibagikan sekarang jadi kartu (foto + bingkai, nama, #nomor member, tulisan View); ketuk = buka profil; pratinjau di daftar teman "Profil: nama"
- File: DirectChat.kt. Tidak perlu ubah backend. Belum dites build

## 2026-12-29 — Fix build "Duplicate resources"
- Error GitHub Actions (mergeReleaseResources): file .webp lama 6 bingkai masih ada di repo, bentrok dengan .png baru
- Perbaikan: app/build.gradle.kts (bagian paling bawah) menghapus 12 .webp lama, ProfileEffects.kt, dan res/raw/fx_* sebelum build
- Lebih rapi: hapus file-file itu dari repo, lalu buang blok tersebut
- Belum dites build. Zip: koyami_app_diamond_fix.zip

## 2026-12-29 — Fix error compileReleaseKotlin
- Error: Cannot access Animatable2Compat (supertype APNGDrawable) di ImageFrames.kt
- Perbaikan: tambah implementation("androidx.vectordrawable:vectordrawable-animated:1.2.0") di app/build.gradle.kts
- Error "Duplicate resources" sudah lolos. Fix ini belum dites build. Zip: koyami_app_diamond_fix2.zip

## 2026-12-29 — Pratinjau Frame Leopard di Shop
- Build sudah jalan di HP (screenshot Shop). Diminta: "perbaiki yang tidak pas" pada pratinjau Leopard
- Dibuat pilihan_leopard.png: A sekarang, B foto diperkecil (avatarRatio 0.75 -> 0.68, ImageFrames.kt), C tanpa partikel salju (perlu ubah APNG)
- Menunggu penjelasan bagian mana yang tidak pas, kode belum diubah

## 2026-12-29 — Bingkai disesuaikan ke bulat profil
- Diminta: sesuaikan supaya pas dengan bulat profil, semua bingkai yang tidak pas
- ImageFrames.kt avatarRatio: leopard 0.75 -> 0.80, kelinci/venom/tengkorak/mata 0.83 -> 0.80, tangan 0.83 -> 0.76
- Frame sakura, momiji, kitsune, angel, coral tidak diubah
- Belum dites build. Zip: koyami_app_diamond_fix3.zip (preview: hasil_bingkai_pas.png)

## 2026-12-29 — Popup klaim Coins
- Diminta: popup saat menerima Coins dari bagi-bagi, ikon X di popup klaim misi, popup jangan alay
- RewardPopup.kt dibuat simpel: fade singkat, tanpa pantulan/glow/koin samping, ada ikon X, tidak menutup sendiri (dipakai misi, event, bagi-bagi)
- Popup bagi-bagi muncul setelah tombol "Buka" berhasil (Giveaway.kt, Popups.kt, Missions.kt)
- Belum dites build. Zip: koyami_app_diamond_fix4.zip

## 2026-12-29 — Popup klaim Coins
- Diminta: popup saat menerima Coins dari bagi-bagi, ikon X di popup klaim misi, popup jangan alay
- RewardPopup.kt dibuat simpel: fade singkat, tanpa pantulan/glow/koin samping, ada ikon X, tidak menutup sendiri (dipakai misi, event, bagi-bagi)
- Popup bagi-bagi muncul setelah tombol "Buka" berhasil (Giveaway.kt, Popups.kt, Missions.kt)
- Belum dites build. Zip: koyami_app_diamond_fix4.zip

## 2026-12-29 — Diamond dihapus total
- Keputusan user: Diamond tidak dibutuhkan; 6 bingkai bergerak gratis untuk Premium (tidak dijual, hilang tampil saat Premium habis, kecuali sudah pernah dibeli)
- App: Diamonds.kt dihapus, Shop/Admin/Histories/Data dibersihkan; di Shop bingkai itu berlabel "Premium", tombol "Khusus Premium"
- Backend: diamonds.ts, test diamonds, migrasi 091 dihapus; migrasi baru 092_remove_diamonds.sql (menghapus saldo & riwayat Diamond permanen); shop.ts menandai bingkai bergerak owned untuk Premium
- Di repo, hapus manual: src/services/diamonds.ts, test/diamonds.test.ts, migrations/091_diamonds.sql
- Urutan rilis: deploy backend dulu, baru APK
- Belum dites build / typecheck penuh. Zip: koyami_app_premium.zip + koyami_backend_premium.zip

## 2026-12-29 — Pil Online di popup profil
- Pil hijau "Online" di samping level pada popup profil (Popups.kt, UserProfile.kt)
- Backend: GET /v1/users/:id mengirim `online` (routes/auth.ts, services/auth.ts, app.ts); tidak tampil untuk tamu, profil terkunci/diblokir, atau yang menyembunyikan "terakhir dilihat"
- Perlu WebSocket (tidak jalan di mode serverless). Deploy backend dulu. Belum dites. Zip: koyami_app_online.zip + koyami_backend_online.zip

## 2026-12-29 — Online dipindah ke lingkaran foto
- Pil "Online" diganti titik hijau di kanan bawah foto pada popup profil (Popups.kt). Backend tidak berubah
- Belum dites build. Zip: koyami_app_online2.zip

## 2026-12-29 — Ukuran pil chat & komentar
- Diminta: pil Level dan Top Season jangan gepeng, ukuran pas
- Semua pil (Premium, Admin, Level, Top Season) di Chat Global dan komentar jadi tinggi 20dp (ChatPill di Xp.kt; Chat.kt, Social.kt)
- Belum dites build. Zip: koyami_app_pil.zip

## 2026-12-29 — Rancangan Leaderboard baru
- Diminta: desain leaderboard biar rapi dan bagus
- Dibuat rancangan_leaderboard.png (gambar tiruan): Top 3 tanpa mahkota/kotak bergaris, kolom sama lebar, balok podium beda tinggi berisi nomor + XP; daftar 4+ lebih ringkas, XP satu baris
- Menunggu persetujuan, kode Leaderboard.kt belum diubah

## 2026-12-29 — Leaderboard rapi diterapkan
- Diminta: tab XP/Level tanpa ikon; rancangan diterapkan ke Leaderboard.kt
- Top 3: kolom sama lebar, tanpa mahkota/garis, balok podium berisi nomor + XP; daftar 4+ ringkas; subjudul dihapus
- Belum dites build. Zip: koyami_app_leaderboard.zip

## 2026-12-29 — Tanya emoji iPhone
- Emoji Apple milik Apple, tidak boleh dibundel ke app. Alternatif: Fluent Emoji (MIT), Twemoji (CC BY 4.0), Noto (OFL)
- Belum diputuskan, kode tidak berubah

## 2026-12-29 — Tag user di Chat Global
- Ketik "@" di chat: muncul saran (orang yang pesannya ada di chat), pilih -> "@Nama" biru; ketuk -> popup profil; yang ditag dapat notifikasi
- Disimpan sebagai @[Nama|id] (Chat.kt, ComicChat.kt; backend services/chat.ts). APK lama akan melihat format mentahnya
- Deploy backend dulu. Belum dites. Zip: koyami_app_tag.zip + koyami_backend_tag.zip

## 2026-12-29 — Reaksi emoji di Chat Global
- Tahan pesan: baris 👍 ❤️ 😂 😮 😢 🙏 + tombol "+" (semua emoji). Chip reaksi di dalam gelembung; ketuk = pasang/cabut. Satu reaksi per orang per pesan
- File: Chat.kt, Emoji.kt, Data.kt
- BELUM: backend. Perlu PUT v1/chat/{id}/reaction body {emoji} ("" = cabut), balas data: [{emoji,count,mine}]; GET v1/chat ikut mengirim reactions per pesan. Tanpa ini reaksi ditolak (tidak tersimpan)
- Belum dites build. Lanjut di akun lain: upload point.md + koyami_app_react.zip + zip backend terbaru

## 2026-12-29 — Chat teman: kedutan & tombol kirim
- Animasi posisi item (animateItem) di daftar chat teman dihapus, dugaan penyebab pesan berkedut saat keyboard naik/turun (DirectChat.kt)
- Ikon pesawat diganti tombol panah atas seperti Public Chat: pil putih saat ada teks, abu saat kosong (Chat.kt)
- Belum dites build/di HP. Zip: koyami_app_chatfix.zip (termasuk reaksi; reaksi masih menunggu backend)

## 2026-12-29 — Tab Eksklusif di Shop
- Tab baru "Eksklusif" khusus Premium; 6 bingkai bergerak dipindah ke sana dari tab Bingkai (Shop.kt)
- Item lain (tema dll) nanti ditambahkan user: payload item di backend diberi "premium": true supaya masuk tab ini. Backend juga harus menganggapnya gratis/terkunci untuk Premium (saat ini baru bingkai bergerak)
- Belum dites build. Zip: koyami_app_eksklusif.zip (termasuk reaksi & perbaikan chat teman)

## 2026-12-29 — Ikon Coins selalu tampil
- Diminta: "icon coins default aktif". Saklar sudah default ON; sekarang ikon juga tampil tanpa perlu ketuk layar dulu (Detail.kt)
- Tetap hilang untuk tamu dan chapter yang Coins-nya sudah didapat; bisa dimatikan di Pengaturan reader
- Belum dites build. Zip: koyami_app_coin.zip (berisi semua perubahan sebelumnya)

## 2026-12-29 — Rancangan popup klaim Premium
- Dibuat preview_klaim_premium.png (gambar tiruan): avatar + bingkai bergerak, berlian, "Selamat!", 5 keuntungan, tombol "Pasang bingkai" / "Nanti saja"
- KODE BELUM DIUBAH, menunggu persetujuan dan kapan popup muncul (admin mengaktifkan Premium / redeem kode)

## 2026-12-29 — Halaman Premium & popup klaim
- Popup klaim Premium dipasang (event & redeem kode): berlian, "Selamat!", tombol "Pergi ke Premium" / "Nanti saja" (PlusScreen.kt, Events.kt)
- Halaman Premium dirapikan jadi satu daftar; saat aktif: "Atur Premium kamu" (Warna bubble, Bagi-bagi Coins bisa diketuk)
- Dihapus: layar pilih Tema profil & Frame avatar beserta menunya (termasuk pilih Frame Juara). Tema/frame yang sudah terpasang tetap tampil; bingkai dipasang lewat Shop
- Belum dites build. Zip: koyami_app_premium_page.zip
- 2026-12-29: diminta "spil hasil", dibuat preview_premium.png (tiruan popup + halaman Premium). Kode tidak diubah
- 2026-12-29: user mengirim screenshot "Tampilan Koyami Premium" (bagian yang dimaksud dihapus). Sudah terhapus di koyami_app_premium_page.zip; screenshot masih dari APK lama
- 2026-12-29 (koreksi): layar "Tampilan Koyami Premium" (tema & frame) TIDAK jadi dihapus, itu tujuan tombol "Pergi ke Premium". Layar dan menunya dikembalikan; popup klaim membuka layar ini. Halaman Premium juga punya baris "Tema & frame profil" menuju ke sana
- Belum dites build. Zip terbaru: koyami_app_premium_v2.zip

## 2026-12-29 — Isi layar Tampilan Koyami Premium diganti
- Tema profil & frame avatar lama dihapus dari layar; diganti 6 bingkai bergerak (+ Tanpa), saklar "Tampilkan pil Premium di profil", dan menu Warna bubble chat (Premium.kt)
- BELUM: backend. Saklar pil butuh PATCH v1/auth/me/style menerima hidePill, dan hidePill dikirim di auth/me + user publik. Tanpa ini saklar kembali lagi dan muncul pesan
- Tema/frame lama yang sudah terpasang masih tampil di profil (belum diputuskan)
- Belum dites build. Zip terbaru: koyami_app_premium_v3.zip

## 2026-12-29 — Status backend
- Ditanya: backend tidak disentuh? Betul, di sesi ini zip backend belum diunggah, jadi tidak ada perubahan backend
- Menunggu backend: (1) reaksi Chat Global: PUT v1/chat/{id}/reaction + reactions di GET v1/chat, (2) hidePill untuk saklar pil Premium, (3) item Eksklusif "premium": true (gratis/terkunci untuk non-Premium)

## 2026-12-29 — Backend sudah disesuaikan
- Zip: koyami_backend_react.zip (route reaksi, hidePill, item premium:true untuk frame/theme). Migrasi 093 jalan otomatis saat server start
- Perlu deploy ulang; APK: koyami_app_premium_v3.zip
- Belum dites (typecheck/test tidak bisa dijalankan penuh)

## 2026-12-29 — Ring foto popup profil (perbaikan ulang)
- Perbaikan garis putih sebelumnya tidak terbawa ke zip-zip berikutnya (basis berganti). Sekarang: 1dp, putih 40% (Popups.kt)
- APK terbaru: koyami_app_ring_v2.zip (semua perubahan). Belum dites build
- 2026-12-29: diminta hapus saja garis putih foto popup. Sudah dihapus. APK terbaru: koyami_app_noring.zip

## 2026-12-29 — Getaran seperti WhatsApp
- Tahan pesan / geser balas: satu klik pendek (EFFECT_CLICK); ketukan biasa (saklar, pilih, kirim) tidak bergetar (Buzz.kt, Effects.kt, Chat.kt)
- Belum dites build/di HP. APK terbaru: koyami_app_haptic.zip

## 2026-12-29 — Navigasi bawah lebih terlihat
- Latar bar abu gelap hampir solid, garis tepi tipis, ikon tidak aktif lebih terang (MainActivity.kt)
- Belum dites build. APK terbaru: koyami_app_nav.zip

## 2026-12-29 — Lihat siapa yang bereaksi
- Ketuk chip reaksi: daftar nama + emoji; ketuk baris sendiri untuk mencabut
- Backend: GET /chat/:id/reaction (perlu deploy ulang)
- Belum dites. APK: koyami_app_who.zip, backend: koyami_backend_who.zip
- 2026-12-29: dibuat preview_reaksi.png (tiruan chip + daftar yang bereaksi). Kode tidak diubah

## 2026-12-29 — Lembar reaksi ala WhatsApp
- Ketuk reaksi: lembar bawah berisi jumlah, tombol tambah, chip per emoji (ketuk punyamu = hapus), rincian nama ("Ketuk untuk menghapus")
- Backend sama dengan koyami_backend_who.zip. APK terbaru: koyami_app_sheet.zip. Belum dites build

## 2026-12-29 — Pilih emoji reaksi dari bawah
- Pemilih emoji lain jadi lembar bawah (reaksi cepat + semua emoji per kategori), bukan popup (Emoji.kt)
- APK terbaru: koyami_app_picker.zip. Belum dites build

## 2026-12-29 — Cari emoji jadi ikon
- Kolom cari diganti ikon kaca pembesar di baris kategori; diketuk muncul kolom cari (✕ untuk tutup). Berlaku di panel emoji chat dan lembar reaksi
- APK terbaru: koyami_app_search.zip. Belum dites build

## 2026-12-29 — Bilah atas panel emoji/stiker
- Ikon cari di kiri, pilihan emoji | stiker (ikon) di tengah, gaya WhatsApp (Emoji.kt, Ic.kt); cari hanya untuk emoji
- APK terbaru: koyami_app_tabs.zip. Belum dites build

- 2026-12-29: tombol tambah di lembar reaksi jadi "+" saja. APK terbaru: koyami_app_plus.zip

- 2026-12-29: di daftar reaksi, ketuk orang lain membuka profilnya (baris "Kamu" tetap menghapus reaksi). APK terbaru: koyami_app_profil.zip

## 2026-12-29 — Tampilan Premium jadi menu saja
- Grid bingkai & saklar pil dihapus; menu "Bingkai Premium" (buka Shop tab Eksklusif) dan "Warna bubble chat"; pil Premium selalu tampil
- APK terbaru: koyami_app_menu.zip. Belum dites build

## 2026-12-29 — Daftar reaksi: popup profil
- Ketuk orang lain di daftar reaksi sekarang memunculkan popup profil dulu (bukan langsung ke halaman profil); "Lihat Profil" di popup membuka profil. Baris "Kamu" tetap menghapus reaksi
- File: Emoji.kt, Popups.kt (level/lencana di popup diambil dari profil server bila sudah dimuat)
- Belum dites build. APK terbaru: koyami_app_popup.zip
- Lanjut di akun lain: upload point.md + koyami_app_popup.zip

## 2026-12-29 — Ikon tambah reaksi lebih tipis
- Teks "+" (tampak tebal) diganti ikon garis tipis Ic.PlusThin, di menu tahan pesan dan lembar reaksi (Emoji.kt, Ic.kt)
- Belum dites build. APK terbaru: koyami_app_ikonplus.zip
- Dibuat preview_ikon_tambah.png (gambar tiruan sebelum/sesudah). Kode tidak diubah

## 2026-12-29 — Intro rusak di tengah (dari video)
- Penyebab: logo tampil di splash sistem, memudar ke hitam, lalu intro menggambar ulang dari kecil dengan kelopak berputar/gepeng
- Perbaikan: logo utuh sejak awal tanpa mekar/putar/gelombang, hanya nama KOYAMI yang naik (Login.kt); ikon splash = logo yang sama (ic_splash.xml)
- Belum dites build/di HP. APK terbaru: koyami_app_intro_fix.zip
- Dibuat preview_intro_fix.gif (tiruan intro baru). Kode tidak diubah

## 2026-12-29 — Intro dibuat bergerak lagi
- User tidak mau logo diam. Logo utuh berputar 1x sambil mengecil lalu kembali, kemudian KOYAMI naik (Login.kt)
- Belum dites build/di HP. APK terbaru: koyami_app_intro_putar.zip; preview_intro_putar.gif (tiruan)

## 2026-12-29 — Kembali ke intro mekar, dihaluskan
- Animasi kelopak mekar dipakai lagi (ikon splash kosong seperti awal). Tanpa pantulan & lingkaran, putaran 110 -> 45 derajat, kelopak menyusul lebih rapat (Login.kt)
- Kalau di HP logo utuh masih muncul dulu lalu hilang, rekam lagi
- Belum dites build. APK terbaru: koyami_app_intro_halus.zip; preview_intro_halus.gif (tiruan)

## 2026-12-29 — Intro terasa lemot, dipercepat
- Total sekitar 2,6 dtk -> 1,4 dtk (kelopak, nama, jeda, dan fade dipersingkat) (Login.kt)
- Belum dites build. APK terbaru: koyami_app_intro_cepat.zip; preview_intro_cepat.gif (tiruan)

## 2026-12-29 — Kecepatan intro diambil tengah
- 1,4 dtk terlalu cepat; sekarang sekitar 2 dtk (Login.kt)
- Belum dites build. APK terbaru: koyami_app_intro_pas.zip; preview_intro_pas.gif (tiruan)

## 2026-12-29 — 5 contoh intro
- intro_5_contoh.gif (tiruan): 1 Merapat, 2 Kipas, 3 Sapuan, 4 Terisi, 5 Detak & tembus
- Kode app belum diubah (masih versi mekar 2 dtk, koyami_app_intro_pas.zip), menunggu pilihan

## 2026-12-29 — Contoh intro lebih seru
- 5 contoh pertama dinilai kurang. intro_seru.gif (tiruan): 1 Hantam (garis manga, getar, kilat), 2 Pusaran (titik berputar jadi logo), 3 Tebasan (logo terbelah lalu menyatu)
- Kode app belum diubah, menunggu pilihan

## 2026-12-29 — Contoh intro lain
- intro_seru ditolak. intro_lain.gif (tiruan): 1 Panel komik, 2 Neon jingga, 3 Balik halaman
- Kode app belum diubah, menunggu pilihan atau video referensi

## 2026-12-29 — Contoh intro sesuai konsep app
- Diminta nyambung dengan konsep app. intro_konsep.gif (tiruan): 1 Scroll baca, 2 Buka komik, 3 Koleksi (sampul mengumpul jadi logo)
- Kode app belum diubah, menunggu pilihan

## 2026-12-29 — Contoh intro animasi keren (tanpa unsur komik)
- intro_keren.gif (tiruan): 1 Cairan, 2 Komet, 3 Putar 3D
- Kode app belum diubah, menunggu pilihan

## 2026-12-29 — Dipilih intro Cairan, putih semua
- Tetesan putih meleleh jadi logo lalu KOYAMI muncul, total sekitar 2,4 dtk (Login.kt)
- Efek menyatu (blur) hanya Android 12+; di bawahnya tetesan bergerak biasa
- Belum dites build/di HP. APK terbaru: koyami_app_intro_cairan.zip; preview_intro_cairan.gif (tiruan)

## 2026-12-29 — Intro dibuat sederhana
- Diminta yang simpel: logo memudar masuk sambil sedikit membesar, nama memudar masuk, lalu ke beranda; sekitar 1,5 dtk (Login.kt). Menggantikan cairan
- Belum dites build. APK terbaru: koyami_app_intro_simpel.zip; preview_intro_simpel.gif (tiruan)

## 2026-12-29 — Intro tengah-tengah (tidak terlalu simpel)
- Kelopak membuka seperti kipas, logo berdenyut sekali, nama naik huruf demi huruf; sekitar 2 dtk (Login.kt)
- Belum dites build. APK terbaru: koyami_app_intro_sedang.zip; preview_intro_sedang.gif (tiruan)

## 2026-12-29 — Ditanya konsep intro lain
- Ditawarkan: 1 Jendela (beranda terlihat lewat bentuk logo), 2 Daun jatuh, 3 Origami, 4 Logo pindah ke beranda
- Menunggu pilihan; kode terakhir = koyami_app_intro_sedang.zip (belum dites build)

## 2026-12-29 — Intro daun jatuh
- Dipilih daun jatuh: kelopak melayang turun, mendarat jadi logo, lalu KOYAMI naik; sekitar 2,4 dtk (Login.kt)
- Belum dites build. APK terbaru: koyami_app_intro_daun.zip; preview_intro_daun.gif (tiruan)

## 2026-12-29 — Intro dikembalikan ke versi asli
- Login.kt, ic_splash.xml, themes.xml (v31) sama persis dengan koyami_app_menu.zip
- Tetap ada: popup profil di daftar reaksi, ikon tambah reaksi tipis
- Belum dites build. APK terbaru: koyami_app_intro_asli.zip


## 2026-12-30 — Tag di Global Chat
- Tag yang dipilih dari daftar berwarna biru di kolom tulis
- @nama yang diketik manual tidak jadi tag; tag yang teksnya diubah batal
- BELUM dites build

## 2026-12-30 — Beranda, baris Chat Global
- Garis pemisah tipis setelah judul
- Nama pengirim memakai warna yang sama dengan di chat
- BELUM dites build

## 2026-12-30 — Tur reader untuk pengguna baru
- File baru ReaderTour.kt, 5 langkah, sekali saja, hanya instalasi baru
- BELUM dites build

## 2026-12-30 — Build gagal di Kanzenin.kt
- Semua error yang terlihat di log ada di Kanzenin.kt (adultState, adultShow, adultList, adultDetail, adultChapter tidak ditemukan)
- Kanzenin.kt tidak ada di zip tur reader dan tidak dipakai file lain: diduga sisa file lama di repo
- Solusi: hapus app/src/main/java/id/koyami/app/Kanzenin.kt di repo, lalu build ulang. Kode di zip tidak diubah
- Kalau fiturnya masih dipakai, upload versi source yang berisi Kanzenin.kt beserta fungsi adult*

## 2026-12-30 — Coin reader pindah ke kiri
- Ikon coin dan pop up-nya pindah ke kiri atas (Detail.kt)
- Navigasi tampil: coin di bawah bar atas. Navigasi hilang: coin naik ke dekat tepi atas, dengan animasi
- BELUM dites build

## 2026-12-30 — Istilah tur reader
- Tampilan sorot + kotak penjelasan disebut coach marks (product tour / spotlight tutorial)

## 2026-12-30 — Perlu coach marks lain?
- Saran: cukup tambah 1 langkah ikon coin di tur reader; halaman lain tidak perlu
- Menunggu keputusan, kode belum diubah

## 2026-12-30 — Coach mark coins
- Tambah langkah ke-6 di tur reader: coins didapat sambil membaca, bisa ditukar di Shop, ketuk untuk lihat progres
- Kalau ikon coin tidak tampil (tamu, sudah diklaim, dimatikan), langkah ini dilewati
- File: ReaderTour.kt, Detail.kt, assets/i18n.txt. BELUM dites build
- Catatan: tur hanya muncul di instalasi baru yang belum pernah melihatnya

## 2026-12-30 — Saran kekurangan app
- 1: pastikan build lolos dan tes di HP (banyak perubahan belum dites)
- 2: ubah genre favorit dari Pengaturan (belum ada)
- 3: terjemahan Melayu, Spanyol, Jepang banyak yang masih Inggris
- Menunggu pilihan, kode belum diubah

## 2026-12-30 — Pop up hadiah diperkecil
- RewardPopup.kt: kartu 260dp (tidak selebar layar), tombol bulat centang sebagai konfirmasi, ikon X diganti tombol itu
- Berlaku di Misi Harian, Event, dan claim giveaway di Public Chat (semua memakai pop up yang sama)
- BELUM dites build

## 2026-12-30 — Perlu pengenalan coin terpisah?
- Saran: tidak perlu, sudah ada di langkah tur reader
- Tulisan "Tukar di Shop" di pop up hadiah: tidak usah (diputuskan)

## 2026-12-30 — Efek kecil dan penyesuaian
- Efek: pop up hadiah muncul membal kecil + getar saat diterima
- Sesuaikan: koin "K" di banner Misi Harian ganti ke koin semanggi; istilah "koin" dan "Coins" diseragamkan
- Menunggu pilihan, kode belum diubah

## 2026-12-30 — Favorit gaya poster
- Referensi: poster minimalis (sampul, judul besar, genre, author)
- Bisa dibuat. Data tersedia: judul, sampul, genre, author, tipe, status, rating, chapter. Tidak ada: tahun, penerbit, karakter
- Dibuat preview_favorit_poster.png. Menunggu pilihan: tampil saat poster Favorit diketuk, atau daftar Favorit langsung jadi poster. Kode belum diubah

## 2026-12-30 — Font poster
- Bisa sama: font referensi terlihat seperti Oswald (gratis, lisensi OFL boleh dipakai di app)
- Menunggu user upload Oswald-Bold.ttf, Oswald-Regular.ttf, Oswald-Light.ttf. Hanya dipakai di kartu poster

## 2026-12-30 — Poster worth it?
- Saran: tidak untuk tampilan tab Favorit; lebih berguna sebagai "Bagikan sebagai poster" di halaman detail. Menunggu keputusan

## 2026-12-30 — Bagikan sebagai poster
- Tidak butuh backend, gambar 1080x1920 dibuat di HP
- Halaman detail > Bagikan > tombol Poster (muncul saat belum memilih teman)
- File: SharePoster.kt (baru), Friends.kt, Detail.kt, res/xml/update_paths.xml, assets/i18n.txt
- Font sementara sans-serif-condensed bawaan Android, diganti Oswald kalau file sudah dikirim
- BELUM dites build

## 2026-12-30 — Bagikan sebagai poster
- Tidak butuh backend, gambar 1080x1920 dibuat di HP
- Halaman detail > Bagikan > tombol Poster (muncul saat belum memilih teman)
- File: SharePoster.kt (baru), Friends.kt, Detail.kt, res/xml/update_paths.xml, assets/i18n.txt
- Font sementara sans-serif-condensed bawaan Android, diganti Oswald kalau file sudah dikirim
- BELUM dites build

## 2026-12-30 — Watermark poster
- Watermark logo + "Koyami" dibuat kecil dan samar (35%) di kanan bawah (SharePoster.kt). BELUM dites build

## 2026-12-30 — Preview poster
- Dibuat preview_poster_hasil.png (tiruan, bukan hasil build)
- Logo watermark sempat jadi kotak polos, sudah diperbaiki (SharePoster.kt)

## 2026-12-30 — Poster disamakan dengan referensi
- Diminta font dan tampilan 100% sama. Tata letak disamakan (sampul persegi, judul, label diikuti isi)
- Font: SharePoster.kt membaca assets/fonts/Oswald-Bold.ttf, Oswald-Regular.ttf, Oswald-Light.ttf; kalau belum ada pakai font bawaan
- Menunggu file Oswald dari user. Tahun dan karakter tidak ada datanya. BELUM dites build

## 2026-12-30 — Zip project
- koyami_app_poster.zip: semua perubahan hari ini (coin kiri, coach mark coin, pop up hadiah, poster). BELUM dites build
- Kanzenin.kt di repo tetap harus dihapus manual
- Lanjut di akun lain: upload point.md + koyami_app_poster.zip

## 2026-12-30 — Build gagal: coinShow
- Detail.kt:1332 Unresolved reference coinShow (dipakai di luar blok). Definisinya dipindah ke luar blok
- Friends.kt: baris pesan gagal poster dirapikan supaya aman dikompilasi
- koyami_app_poster.zip diperbarui. BELUM lolos build (menunggu hasil)

## 2026-12-30 — Fitur poster dihapus
- User menilai jelek. SharePoster.kt dihapus, tombol Poster dan perubahan terkait dibatalkan (Friends.kt, Detail.kt, update_paths.xml, i18n.txt)
- Zip terbaru: koyami_app_tanpa_poster.zip (coin kiri, coach mark coin, pop up hadiah). BELUM dites build
- Di repo: hapus manual SharePoster.kt dan Kanzenin.kt kalau ada

## 2026-12-30 — Daftar harga Premium
- Diminta: daftar harga paket di menu Premium supaya pembeli bisa memilih
- Sudah dicek: PlusScreen.kt hanya punya tombol "Beli Koyami Premium" (lewat admin), belum ada harga
- Menunggu harga dan durasi paket dari user. Kode belum diubah
- Lanjut di akun lain: upload point.md + koyami_app_tanpa_poster.zip
- Permintaan: harga standar, tidak memberatkan karena app masih baru
- Dipasang (PlusScreen.kt): 7 hari Rp3.000, 1 bulan Rp10.000 (terpilih awal), 3 bulan Rp25.000, 1 tahun Rp80.000
- Tombol beli mengikuti paket terpilih, tetap membuka profil admin. Daftar harga hanya tampil untuk yang belum Premium
- Status: belum dites build. Zip: koyami_app_harga.zip
- Lanjut di akun lain: upload point.md + koyami_app_harga.zip
- Paket 7 hari dihapus. Tersisa 1 bulan Rp10.000 (terpilih awal), 3 bulan Rp25.000, 1 tahun Rp80.000. Belum dites build
- Ditambah paket 6 bulan Rp45.000. Daftar: 1 bulan Rp10.000, 3 bulan Rp25.000, 6 bulan Rp45.000, 1 tahun Rp80.000. Belum dites build
- Ditambah bonus Coins per paket: 1 bulan 100, 3 bulan 350, 6 bulan 800, 1 tahun 2.000 (PlusScreen.kt). Hanya tampilan; admin mengirim bonus manual lewat kode redeem Coins. Belum dites build
- Diminta spil hasil: dibuat gambar tiruan preview_premium_harga.png (bukan screenshot asli). Kode tidak diubah
- Diminta remake desain menu Premium, jangan AI slop. Dipasang (PlusScreen.kt): judul ringkas, deretan 6 bingkai asli, paket jadi satu daftar dengan pilihan bulat + harga per bulan, keuntungan satu baris, tombol biru. Preview: preview_premium_baru.png (tiruan). Menunggu pendapat, belum dites build
- Diminta: lebih jelas dan rapi, tidak aneh. Versi sederhana dipasang (PlusScreen.kt): bingkai dibuang, judul di tengah, 4 kartu paket dengan centang, daftar "Yang kamu dapat", muat satu layar. Harga per bulan dihapus. Preview: preview_premium_rapi.png (tiruan). Belum dites build
- User kirim screenshot halaman langganan WhatsApp sebagai referensi (bukan untuk ditiru persis). Dipasang: judul tengah, paket 2x2, daftar fitur dalam satu kotak bergaris dengan ikon dan panah (ketuk = penjelasan), tombol bulat. Preview: preview_premium_referensi.png (tiruan). Belum dites build
- Diminta: pilihan durasi yang bagus. Paket 2x2 diganti selektor satu baris (1/3/6 bulan, 1 tahun), harga besar, masa aktif + bonus Coins, persen hemat (17/25/33%). Preview: preview_premium_selektor.png (tiruan). Belum dites build
- Diminta selektor lain: dibuat pilihan_selektor.png (A daftar satu kotak, B dropdown, C geser durasi). Kode tidak diubah, menunggu pilihan
- Ditanya: worth it kalau dikunci 1 bulan saja? Saran: ya untuk tahap awal (tampilan bersih), kekurangannya perpanjangan manual tiap bulan. Kode belum diubah, menunggu keputusan
- Keputusan: paket dikunci 1 bulan saja (Rp10.000, 30 hari, bonus 100 Coins). Selektor dan paket lain dihapus dari PlusScreen.kt; tombol "Beli Koyami Premium". Preview: preview_premium_1bulan.png (tiruan). Belum dites build
- Diminta balik ke per paket: 4 paket (1/3/6 bulan, 1 tahun) dengan selektor satu baris dipasang lagi (PlusScreen.kt). Tampilan sama dengan preview_premium_selektor.png. Belum dites build
- Selektor satu baris ditolak. Dipasang pilihan A: daftar paket dalam satu kotak dengan bulatan pilih + bonus Coins. Preview: preview_premium_daftar.png (tiruan). Belum dites build
- Ditanya ide yang bagus. Saran: bentuk daftar, 3 paket (1 bulan, 3 bulan, 1 tahun), label "Paling hemat" di 1 tahun. Menunggu persetujuan, kode belum diubah
- Diminta: hapus keterangan, pilihan paket berbentuk kotak. Dipasang 3 kotak berjajar (1 bulan Rp10.000, 3 bulan Rp25.000, 1 tahun Rp80.000), 6 bulan dibuang, bonus Coins satu baris di bawah kotak. Preview: preview_premium_kotak.png (tiruan). Belum dites build
- User kirim referensi "Wibuku Premium" (bagian pilih paket), diminta buat seperti itu. Dipasang: 4 kartu (6 bulan kembali), hari aktif, pil bonus coin, harga, label Hemat 17/25/33%, label Best di 6 bulan (terpilih awal). Harga tetap harga Koyami. Preview: preview_premium_kartu.png (tiruan). Belum dites build
- Diminta: jangan persis referensi, sesuaikan dengan desain kotak fitur di bawah. Paket jadi satu kotak bergaris dengan pemisah: bulatan pilih, nama (+Best), coin bonus, harga, Hemat. Preview: preview_premium_serasi.png (tiruan). Belum dites build
- Diminta: jangan disamakan semua, tetap kotak tapi beda. Dipasang: kotak paket 2x2 (angka bulan besar, harga, Hemat, pita bonus coin di bawah; dipilih = biru; Best di 6 bulan). Kotak fitur tetap. Preview: preview_premium_tiket.png (tiruan). Belum dites build

## 2026-12-30 — Masa berakhir Premium & ikon menu
- Diminta: di "Tampilan Koyami Premium" tampilkan kapan Premium berakhir, dan ikon ">" disamakan dengan menu lain
- Premium.kt: di bawah pil Premium ada "Premium berakhir <tanggal> · N hari lagi" (permanen: "Premium aktif tanpa batas waktu"); teks "›" diganti Ic.Right
- i18n.txt: 2 baris terjemahan baru. Backend tidak diubah (premiumUntil sudah dikirim)
- Status: belum dites build. Zip: koyami_app_masa_premium.zip
- Lanjut di akun lain: upload point.md + koyami_app_masa_premium.zip (+ koyami_backend_update.zip)
- 2026-12-30: diminta spil hasil: dibuat preview_masa_premium.png (tiruan dari screenshot, tanggal hanya contoh). Kode tidak diubah

## 2026-12-30 — Kartu Premium dirapikan
- User tidak suka pemisah "•"/"·" dan minta kartu atas dirapikan
- Premium.kt: baris "Premium berakhir … · … hari lagi" diganti garis pemisah + baris "Berakhir" dan "Sisa waktu" (permanen: "Masa aktif: Tanpa batas"); kotak avatar 140→128dp
- Preview: preview_premium_rapi_v2.png (tiruan). Belum dites build. Zip: koyami_app_masa_premium.zip
- 2026-12-30: garis pemisah di kartu Premium dihapus (diganti jarak). Preview diperbarui, belum dites build
- 2026-12-30: ditanya info apa yang enak ditambah di kartu Premium. Disarankan tombol Perpanjang saat sisa 7 hari; menunggu keputusan, kode belum diubah
- 2026-12-30: disetujui: tombol "Perpanjang" (sisa <= 7 hari, membuka halaman Premium yang kini menampilkan paket) dan baris "Nomor member" di kartu Premium (Premium.kt, PlusScreen.kt, i18n.txt). Belum dites build. Zip: koyami_app_masa_premium.zip
- 2026-12-30: garis pemisah "Chat Global | nickname" di Beranda kepanjangan: tinggi 22dp -> 12dp (Chat.kt). Belum dites build. Zip: koyami_app_masa_premium.zip
- 2026-12-30: user minta dua garis tipis di kartu Premium (di atas "Berakhir" dan di atas tombol Perpanjang): dipasang (Premium.kt). Belum dites build
- 2026-12-30: ditanya apakah 22dp -> 12dp terlalu banyak. Dijawab: turun sekitar 45%; opsi tengah 16dp, menunggu pilihan
- 2026-12-30: garis "Chat Global | nickname" diturunkan sedikit saja: 18dp (asal 22dp). Belum dites build
- 2026-12-30: user bilang "garis itu" kurang rapi; ditanyakan garis yang mana (Chat Global atau kartu Premium), minta screenshot. Kode belum diubah
- 2026-12-30: garis yang kurang rapi = kartu Premium. Jarak atas-bawah kedua garis disamakan (Premium.kt). Belum dites build
- 2026-12-30: ditanya tombol Perpanjang yang bagus: dibuat pilihan_tombol.png (A biru, B garis tepi, C teks saja), disarankan A. Menunggu pilihan, kode belum diubah
- 2026-12-30: dipilih tombol Perpanjang biru Premium (PlusBlue, sudut 10dp, teks putih). Dipasang di Premium.kt. Belum dites build
- 2026-12-30: menu di bawah kartu diperbesar sedikit: teks 14->16sp, padding baris 16->18dp (Premium.kt). Belum dites build
- 2026-12-30: menu dinilai kegedean: teks jadi 15sp (asal 14), padding baris kembali 16dp. Belum dites build
- 2026-12-30: diminta kecilkan lagi: teks menu 14.5sp. Belum dites build
- 2026-12-30: rak "Lanjutkan Membaca" di Beranda diubah seperti referensi: kartu foto mendatar, "Baca Ch. N" di atas foto, progres di tepi bawah, judul di kotak bawah (Ui.kt). Total chapter tidak ditampilkan (data belum disimpan). Belum dites build
- 2026-12-30: remake halaman Explore: judul "Jelajah" + ikon filter, kolom cari kotak membulat, genre jadi tab teks bergaris bawah, judul/chapter/rating di bawah cover (Screens.kt, Ui.kt). Preview tiruan: preview_explore.png. Belum dites build
- 2026-12-30: remake Explore DIBATALKAN atas permintaan user; Screens.kt dan grid kembali seperti semula. Perubahan lain tetap

## 30 Des 2026 — Build GitHub Actions gagal (app-koyami)
- Error: `compileReleaseKotlin`, "Conflicting declarations: val Line" di PlusScreen.kt (36, 73, 105, 119).
- Penyebab: `Line` ada di Ui.kt (publik, 0xFF3A3A3A) dan di PlusScreen.kt (private, 0xFF2E2E32), satu package.
- Perbaikan: di PlusScreen.kt diganti nama jadi `PlusLine` (warna tetap).
- Status: menunggu build ulang di GitHub Actions.

## 30 Des 2026 — Tab Komentar di profil
- Diminta: profil ada tab Komentar.
- Dibuat: tab ketiga (History, Favorit, Komentar) di profil sendiri, pakai `v1/comments/mine` yang sudah ada. Ketuk komentar membuka seri/chapter. File: UserProfile.kt, MainActivity.kt.
- Hanya terlihat oleh pemilik akun. Kalau orang lain juga harus bisa lihat, perlu endpoint backend `v1/users/{id}/comments` (butuh zip backend).
- Status: belum dites build. Perbaikan bentrok `Line` juga belum dikonfirmasi lolos build.

## 30 Des 2026 — Komentar bisa disembunyikan + perbaikan bahasa
- Tab Komentar sekarang tampil juga di profil orang lain; pemilik bisa menyembunyikan lewat Privasi > Sembunyikan Komentar.
- Backend: migrasi 096_comments_hidden.sql; `commentsHidden` di auth; `/users/:id/comments` sekarang cek akun privat, blokir, dan sembunyikan (sebelumnya terbuka).
- Bahasa (assets/i18n.txt): 115 baris ms/es/ja yang masih berbahasa Inggris diterjemahkan, plus teks yang belum ada di tabel. Panel Admin tidak diterjemahkan.
- Urutan pasang: deploy backend + jalankan migrasi dulu, baru rilis app.
- Status: belum dites build / belum dites jalan.

## 30 Des 2026 — Cegah inflasi coins (dipasang, user serahkan pilihan)
- Batas coins chapter 100 per hari WIB (Premium ikut pengali). Ubah di core/coins.ts `chapterDailyCap`.
- Item musiman: migrasi 097_shop_limited.sql, `availableUntil` (epoch ms, null = selamanya) di PUT /admin/shop/items/:id. Lewat waktu: tidak bisa dibeli, pemilik lama tetap punya.
- Saldo lama tidak diubah. Pajak giveaway dan barang habis pakai belum dipasang.
- Belum dites jalan.
- Koreksi: batas 100 membuat misi "Baca 30 chapter" tidak bisa selesai (misi dihitung dari transaksi coins chapter). Dinaikkan ke 160. Misi harian sendiri bisa memberi sampai 105 coins.

## 30 Des 2026 — Coins: tidak kikir, tidak cepat inflasi
- Chapter per hari: penuh (3–5) sampai 120 coins, lalu 1 per chapter sampai 200. Premium: 180 / 300, lalu 2 per chapter.
- Misi, buka app, streak tidak dikurangi; giveaway tidak dipajaki; saldo lama tetap.
- Penguras: item musiman, saran harga 2000–5000 coins.
- Menggantikan batas 160. Belum dites jalan.

## 30 Des 2026 — Premium hadiah lewat kode redeem
- App: halaman Premium ada "Beli sebagai hadiah" (pesan WA beda) dan "Punya kode? Tukar".
- Kode Premium bisa membawa bonus Coins (migrasi 100_redeem_bonus.sql, redeem.ts, Panel Admin tab Redeem).
- Masa berlaku kode default 90 hari.
- Sudah ada sebelumnya: hari Premium ditambahkan (tidak tertimpa), redeem dibatasi 8x per menit.
- PENTING: saklar Premium di Admin > User = permanen. Paket berbayar pakai kode, juga untuk beli sendiri.
- Urutan pasang: deploy backend + migrasi dulu, baru rilis app. Belum dites build / jalan.

## 1 Jan 2027 — R2 dihapus (user tidak mau R2)
- Backend: `src/services/r2.ts` dihapus; avatar kembali disimpan di database; variabel `R2_*` dibuang dari `.env.example`.
- Batas ganti foto 3x sehari (hanya berlaku saat pakai R2) ikut dihapus.
- App Android tidak diubah (tidak ada kode R2 di app).
- Foto yang sudah terlanjur diunggah ke R2: jalankan sekali `scripts/pulihkan-avatar.mjs` SEBELUM bucket dihapus. Kalau R2 tidak pernah diisi, abaikan.
- Status: belum dites build / jalan.

## 1 Jan 2027 — Diskusi: foto pakai CDN, worth it?
- Saran: foto tetap di database, CDN (mis. Cloudflare proxy gratis) dipasang di depan backend sebagai cache. Tanpa ubah kode.
- Perlu aturan cache untuk path `*/users/*/avatar` (URL tidak berekstensi gambar).
- Catatan: foto lama yang dihapus masih bisa ada di cache; purge bila perlu.
- Status: menunggu keputusan user; belum dipasang.

## 1 Jan 2027 — Diskusi: simpan foto pakai uploader
- User ingin foto disimpan lewat uploader. Bisa: backend unggah ke uploader, database simpan URL, endpoint avatar redirect (app tidak diubah).
- Menunggu: nama uploader / dokumentasi API-nya. Kode belum diubah.

## 1 Jan 2027 — Diskusi: uploader bagus dan permanen
- Saran: Cloudinary (API resmi, paket gratis 25 credit, tanpa kartu kredit). ImgBB tidak disarankan untuk foto user.
- Tidak ada layanan yang menjamin permanen; simpan cadangan foto.
- Status: menunggu user setuju dan punya akun Cloudinary; kode belum diubah.

## 1 Jan 2027 — Daftar Cloudinary
- User sedang daftar akun Cloudinary; di pertanyaan awal disarankan pilih "Integrate Cloudinary with my tech stack".
- Berikutnya: isi Cloud name, API key, API secret di `.env` backend; pasang kode unggah (belum dikerjakan).

## 1 Jan 2027 — Diskusi: apakah Cloudinary worth it?
- Saran: untuk foto profil saja belum perlu; database + cache CDN cukup. Worth it bila database hampir penuh, traffic foto membebani server, atau mau unggah gambar lain.
- Status: menunggu keputusan user.

## 1 Jan 2027 — Penjelasan bandwidth
- Bandwidth = jumlah data terkirim per periode; foto 300 KB dibuka 1.000 kali = sekitar 300 MB.

## 1 Jan 2027 — Diskusi: paket gratis cukup untuk berapa user?
- Tidak dibatasi jumlah user app; dibatasi 25 credit. Contoh: 10 GB simpan (~33.000 foto 300 KB) + 10 GB bandwidth (~33.000 kali buka per 30 hari).
- "3 user" di paket gratis = akun pengelola dashboard.

## 1 Jan 2027 — Giveaway, suka harian, dan celah
- Bug giveaway: GET /chat tidak mengirim `giveaway.mine`, jadi kartu yang sudah diambil tampil "Buka" lagi. Sekarang dikirim; klaim ulang selalu 409.
- Giveaway yang sudah selesai/berakhir dan dibuat sebelum hari ini (WIB) dihapus beserta pesan chat-nya.
- Suka profil: bisa lagi tiap hari (reset 00.00 WIB). Total di `users.likes_count`; baris `profile_likes` lebih dari 7 hari dibersihkan. Migrasi 101.
- Celah: XP "read" dibatasi 300 chapter per hari (sebelumnya praktis tanpa batas); token WebSocket disamarkan di log.
- Belum ditangani: hapus akun lalu daftar lagi bisa menukar kode redeem/event dua kali.
- SQL baru dan migrasi dites di Postgres 16. Tes: 184 lulus, 5 gagal (sama dengan sebelum perubahan). Belum dites jalan penuh.
