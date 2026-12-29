# Avatar Decorations — integrasi Koyami

- Ditambahkan 9 dekorasi avatar dari `Avatar-Decorations.zip`: Berry Bunny, Cat Ears Noir, Hunny Bunnies, Lone Wolf, Lunar Wolf, Neon Cat Hoodie, Pochacco, Ribbon Kitten, dan Rose Filigree.
- Android: PNG statis berada di `app/src/main/res/drawable-nodpi/`, APNG animasi di `app/src/main/res/raw/`, dan registry ID ada di `ImageFrames.kt`.
- Rendering memakai alur yang sudah ada (`FramedAvatar` → `ProfileFrame` → `ImageFrameArt`), jadi profil sendiri, profil publik, preview shop, dan komponen avatar lain yang memakai renderer tersebut ikut mendukung.
- Animasi mengikuti guard lama: nonaktif pada avatar kecil dan saat `Perf.low`; fallback tetap PNG statis.
- Backend: allowlist frame diperluas di `src/core/premium.ts`; frame baru ditandai Premium-only di `src/services/shop.ts`.
- Katalog Shop ditambahkan lewat migration `migrations/094_avatar_decorations.sql`. Pastikan proses migrasi backend dijalankan saat deploy.
- Harga katalog disetel 1.200 Coins sebagai metadata harga; item ini Premium-only, bukan barang yang bisa dibeli dengan Coins. Akun Premium bisa memasang melalui alur equip yang sudah ada.
- Tidak ada perubahan bentuk API atau skema database.


Struktur ZIP: isi proyek berada langsung di root arsip (bukan dibungkus folder proyek tambahan).
