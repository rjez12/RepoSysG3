-- =====================================================================================
-- RepoSys · Supabase · Foto de cada producto en el catálogo público
-- La app publica la ruta de la foto dentro del bucket "productos" (p. ej. 7/uuid.png) y el
-- formulario web arma la URL pública. Requiere 002 y 007. Es idempotente.
--
-- Aplicarlo ANTES de usar la versión de la app que publica fotos: sin esta columna, Supabase
-- rechaza el catálogo en cuanto un producto tenga foto.
-- =====================================================================================

alter table public.catalogo_publico add column if not exists imagen_ruta text;

alter table public.catalogo_publico drop constraint if exists catalogo_imagen_ruta_valida;
alter table public.catalogo_publico add constraint catalogo_imagen_ruta_valida
    check (imagen_ruta is null or imagen_ruta ~ '^[0-9]+/[0-9a-f-]+\.(png|jpg)$');
