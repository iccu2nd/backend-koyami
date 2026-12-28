INSERT INTO shop_items (id, kind, name, description, price, payload, sort) VALUES
  ('frame_leopard',   'frame', 'Frame Leopard',   'Telinga dan ekor macan salju yang bergerak.',  400,  '{"id":"leopard"}',   37),
  ('frame_kelinci',   'frame', 'Frame Kelinci',   'Bando telinga kelinci berpita.',               450,  '{"id":"kelinci"}',   37),
  ('frame_mata',      'frame', 'Frame Mata',      'Lingkaran bayangan penuh mata.',               700,  '{"id":"mata"}',      38),
  ('frame_tangan',    'frame', 'Frame Tangan',    'Tangan bergigi yang mencengkeram avatar.',     800,  '{"id":"tangan"}',    38),
  ('frame_tengkorak', 'frame', 'Frame Tengkorak', 'Tengkorak merayap mengelilingi avatar.',       900,  '{"id":"tengkorak"}', 39),
  ('frame_venom',     'frame', 'Frame Venom',     'Cairan hitam berduri yang terus bergerak.',    1000, '{"id":"venom"}',     39)
ON CONFLICT (id) DO UPDATE SET
  name = EXCLUDED.name, description = EXCLUDED.description, price = EXCLUDED.price,
  payload = EXCLUDED.payload, sort = EXCLUDED.sort;
