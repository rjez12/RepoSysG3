-- =====================================================================================
-- RepoSys · Supabase · Catálogo público
-- Productos que la app de escritorio publica para que el formulario web los muestre.
-- Sólo se publica lo que el cliente necesita ver: nombre, descripción y precio.
-- Costos, recetas e inventario NUNCA salen de la base local.
--
-- Cómo aplicarlo: Supabase → SQL Editor → pegar todo este archivo → Run.
-- Requiere haber aplicado antes 001_pedidos_en_linea.sql. Es idempotente.
--
-- Seguridad (Row Level Security):
--   anon           → LEE sólo los productos activos (para la lista del formulario).
--   authenticated  → la app publica: inserta y actualiza (upsert) y desactiva.
--   Nadie borra: un producto retirado queda activo = false y deja de mostrarse.
-- =====================================================================================

create table if not exists public.catalogo_publico (
    producto_id     bigint primary key,            -- mismo id que en la base local
    nombre          text not null unique check (char_length(btrim(nombre)) between 2 and 120),
    descripcion     text check (char_length(descripcion) <= 1000),
    precio          numeric(12,2) not null check (precio >= 0),
    activo          boolean not null default true,
    actualizado_en  timestamptz not null default now()
);

comment on table public.catalogo_publico is
    'Productos publicados por la app de escritorio para el formulario web de pedidos.';

drop trigger if exists trg_catalogo_publico_actualizado on public.catalogo_publico;
create trigger trg_catalogo_publico_actualizado
    before update on public.catalogo_publico
    for each row execute function public.tocar_actualizado_en();

alter table public.catalogo_publico enable row level security;

revoke all on public.catalogo_publico from anon, authenticated;
grant select on public.catalogo_publico to anon;
grant select, insert, update on public.catalogo_publico to authenticated;

drop policy if exists "publico_lee_catalogo_activo" on public.catalogo_publico;
create policy "publico_lee_catalogo_activo" on public.catalogo_publico
    for select to anon using (activo);

drop policy if exists "personal_lee_catalogo" on public.catalogo_publico;
create policy "personal_lee_catalogo" on public.catalogo_publico
    for select to authenticated using (true);

drop policy if exists "personal_publica_catalogo" on public.catalogo_publico;
create policy "personal_publica_catalogo" on public.catalogo_publico
    for insert to authenticated with check (true);

drop policy if exists "personal_actualiza_catalogo" on public.catalogo_publico;
create policy "personal_actualiza_catalogo" on public.catalogo_publico
    for update to authenticated using (true) with check (true);

-- ----------------------------------------------------------------- Validación de pedidos
-- Un pedido web sólo se acepta si pide un producto publicado y activo. Así el formulario
-- no puede mandar nombres inventados aunque alguien llame a la API sin usar la página.
-- El nombre se guarda tal como está en el catálogo (mayúsculas y tildes correctas).
create or replace function public.validar_producto_pedido()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    nombre_oficial text;
begin
    select c.nombre into nombre_oficial
    from public.catalogo_publico c
    where c.activo and lower(btrim(c.nombre)) = lower(btrim(new.producto));

    if nombre_oficial is null then
        raise exception 'El producto "%" no está disponible.', new.producto
            using errcode = 'P0001';
    end if;
    new.producto := nombre_oficial;
    return new;
end;
$$;

revoke all on function public.validar_producto_pedido() from public, anon, authenticated;

drop trigger if exists trg_pedidos_en_linea_producto on public.pedidos_en_linea;
create trigger trg_pedidos_en_linea_producto
    before insert on public.pedidos_en_linea
    for each row execute function public.validar_producto_pedido();
