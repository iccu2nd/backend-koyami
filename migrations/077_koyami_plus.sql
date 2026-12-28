-- Premium diganti nama menjadi Koyami Plus (hanya teks tampilan; kolom/jenis item tetap `premium`).
UPDATE shop_items
   SET name = replace(name, 'Premium', 'Koyami Plus'),
       description = replace(description, 'Premium', 'Koyami Plus')
 WHERE kind = 'premium';
