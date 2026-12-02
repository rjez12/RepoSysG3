-- =====================================================================================
-- RepoSys · Supabase · Bucket de imágenes de productos
-- Lectura pública (la app y el formulario muestran las fotos por su URL pública).
-- Subir, reemplazar y borrar: sólo el usuario del personal (authenticated).
--
-- Cómo aplicarlo: Supabase → SQL Editor → pegar → Run. Es idempotente: si el bucket ya se
-- creó desde el panel, sólo ajusta sus límites y agrega los permisos.
-- =====================================================================================

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('productos', 'productos', true, 6291456, array['image/png', 'image/jpeg'])
on conflict (id) do update
    set public = true,
        file_size_limit = excluded.file_size_limit,
        allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists "personal_sube_imagenes" on storage.objects;
create policy "personal_sube_imagenes" on storage.objects
    for insert to authenticated with check (bucket_id = 'productos');

drop policy if exists "personal_reemplaza_imagenes" on storage.objects;
create policy "personal_reemplaza_imagenes" on storage.objects
    for update to authenticated using (bucket_id = 'productos') with check (bucket_id = 'productos');

drop policy if exists "personal_borra_imagenes" on storage.objects;
create policy "personal_borra_imagenes" on storage.objects
    for delete to authenticated using (bucket_id = 'productos');
