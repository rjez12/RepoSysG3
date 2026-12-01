-- Vincula el proyecto con una sola base del negocio.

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

-- La API permite leer o crear el vínculo.
drop policy if exists "personal_lee_vinculo" on public.vinculo_base;
create policy "personal_lee_vinculo" on public.vinculo_base
    for select to authenticated using (true);

drop policy if exists "personal_crea_vinculo" on public.vinculo_base;
create policy "personal_crea_vinculo" on public.vinculo_base
    for insert to authenticated with check (true);
