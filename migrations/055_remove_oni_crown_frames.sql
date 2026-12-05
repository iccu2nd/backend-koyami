DELETE FROM shop_items WHERE id IN ('frame_oni', 'frame_crown');
UPDATE users SET frame = NULL WHERE frame IN ('oni', 'crown');
