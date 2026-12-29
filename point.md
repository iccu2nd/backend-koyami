
## 2026-12-29 — Backend
- Reaksi Chat Global: PUT /chat/:id/reaction, GET /chat mengirim reactions
- hidePill: PATCH /auth/me/style, dikirim di auth/me & profil publik
- Eksklusif: shop item frame/theme dengan payload premium:true gratis untuk Premium (card belum didukung)
- Migrasi baru: migrations/093_chat_reactions_hide_pill.sql (jalankan saat deploy)
- BELUM dites (tidak bisa install dependensi)

## 2026-12-30 — Kanzenin (Backend)
- Route 18+ tidak ditulis ke log server
- /premium/adult mengirim imageHeaders; pencarian Kanzenin pakai post_type=wp-manga
- Wajib env KANZENIN_ENABLED=1
- BELUM dites build
