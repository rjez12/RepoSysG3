-- =====================================================================================
-- RepoSys · Supabase · Vínculo con una sola base del negocio
-- Guarda el código de la base (tabla instalacion de la base del negocio) que usa este
-- proyecto. La app lo reclama la primera vez; si después se conecta una base distinta,
-- la app se niega a sincronizar en lugar de mezclar catálogos y pedidos.
--
-- Cómo aplicarlo: Supabase → SQL Editor → pegar → Run. Es idempotente.
--
-- Para cambiar de base a propósito (por ejemplo, al migrar a otra base), borre la fila
-- desde el SQL Editor:   delete from public.vinculo_base;
-- La próxima app que sincronice reclamará el vínculo para su base.
-- =====================================================================================

create table if not exists public.vinculo_base (
    unica         boolean primary key default true check (unica),   -- una sola fila
    base_id       uuid not null,
    vinculado_en  timestamptz not null default now()
);

comment on table public.vinculo_base is
    'Base del negocio con la que sincroniza este proyecto. Una sola fila.';

alter table public.vinculo_base enable row level security;

revoke all on public.vinculo_base from anon, authenticated;
grant select on public.vinculo_base to authenticated;
grant insert (base_id) on public.vinculo_base to authenticated;

-- El personal lee el vínculo y puede crearlo si no existe; nadie lo modifica ni lo borra
-- desde la API (sólo un administrador desde el SQL Editor).
drop policy if exists "personal_lee_vinculo" on public.vinculo_base;
create policy "personal_lee_vinculo" on public.vinculo_base
    for select to authenticated using (true);

drop policy if exists "personal_crea_vinculo" on public.vinculo_base;
create policy "personal_crea_vinculo" on public.vinculo_base
    for insert to authenticated with check (true);
