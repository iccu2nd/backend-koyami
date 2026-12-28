-- ProfileCord-inspired profile bundle. Keep original asset attribution in the Android project NOTICE.
INSERT INTO shop_items (id, kind, name, description, price, payload, sort) VALUES
  ('frame_profilecord_bundle', 'frame', 'ProfileCord Bundle', 'Dekorasi Fire untuk avatar, latar Totality berlapis, dan nameplate Red Mana.', 1500, '{"id":"profilecord_bundle"}', 37)
ON CONFLICT (id) DO UPDATE SET
  name = EXCLUDED.name, description = EXCLUDED.description, price = EXCLUDED.price,
  payload = EXCLUDED.payload, sort = EXCLUDED.sort;
