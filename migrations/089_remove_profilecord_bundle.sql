-- Hapus frame "ProfileCord Bundle": dilepas dari pemakai, dicabut dari koleksi, dan dihapus dari Shop.
-- Riwayat pembelian (shop_purchases) sengaja dibiarkan.
UPDATE users SET frame = '' WHERE frame = 'profilecord_bundle';
UPDATE users SET owned_styles = array_remove(owned_styles, 'frame:profilecord_bundle') WHERE 'frame:profilecord_bundle' = ANY(owned_styles);
DELETE FROM shop_items WHERE id = 'frame_profilecord_bundle';
