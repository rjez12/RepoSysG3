-- =====================================================================================
-- RepoSys · Supabase · Solo el personal autorizado ve y cambia los datos; límite de pedidos
--
-- ANTES DE EJECUTAR: cambie el correo de abajo por el usuario del personal con el que entra
-- la app de escritorio (Supabase → Authentication → Users). Si lo deja igual, el script se
-- detiene sin cambiar nada. Además desactive "Allow new users to sign up" en
-- Authentication → Sign In / Providers.
-- =====================================================================================
begin;

create table if not exists public.personal_autorizado (
    email text primary key check (email = lower(btrim(email)))
);
alter table public.personal_autorizado enable row level security;
revoke all on public.personal_autorizado from anon, authenticated;

do $$
declare
    correo constant text := lower(btrim('CORREO-DEL-PERSONAL@ejemplo.com'));  -- ← CAMBIAR
begin
    if correo like 'correo-del-personal@%' then
        raise exception 'Cambie CORREO-DEL-PERSONAL@ejemplo.com por el correo del personal antes de ejecutar.';
    end if;
    insert into public.personal_autorizado (email) values (correo) on conflict do nothing;
end;
$$;

-- ¿La sesión actual es de alguien del personal?
create or replace function public.es_personal()
returns boolean
language sql stable security definer set search_path = public
as $$
    select exists (select 1 from public.personal_autorizado
                   where email = lower(auth.jwt() ->> 'email'));
$$;
revoke all on function public.es_personal() from public, anon;
grant execute on function public.es_personal() to authenticated;

-- Pedidos
drop policy if exists "personal_lee_pedidos" on public.pedidos_en_linea;
create policy "personal_lee_pedidos" on public.pedidos_en_linea
    for select to authenticated using (public.es_personal());
drop policy if exists "personal_actualiza_pedidos" on public.pedidos_en_linea;
create policy "personal_actualiza_pedidos" on public.pedidos_en_linea
    for update to authenticated using (public.es_personal()) with check (public.es_personal());

-- Catálogo
drop policy if exists "personal_lee_catalogo" on public.catalogo_publico;
create policy "personal_lee_catalogo" on public.catalogo_publico
    for select to authenticated using (public.es_personal());
drop policy if exists "personal_publica_catalogo" on public.catalogo_publico;
create policy "personal_publica_catalogo" on public.catalogo_publico
    for insert to authenticated with check (public.es_personal());
drop policy if exists "personal_actualiza_catalogo" on public.catalogo_publico;
create policy "personal_actualiza_catalogo" on public.catalogo_publico
    for update to authenticated using (public.es_personal()) with check (public.es_personal());

-- Vínculo con la base
drop policy if exists "personal_lee_vinculo" on public.vinculo_base;
create policy "personal_lee_vinculo" on public.vinculo_base
    for select to authenticated using (public.es_personal());
drop policy if exists "personal_crea_vinculo" on public.vinculo_base;
create policy "personal_crea_vinculo" on public.vinculo_base
    for insert to authenticated with check (public.es_personal());

-- Fotos de productos
drop policy if exists "personal_sube_imagenes" on storage.objects;
create policy "personal_sube_imagenes" on storage.objects
    for insert to authenticated with check (bucket_id = 'productos' and public.es_personal());
drop policy if exists "personal_reemplaza_imagenes" on storage.objects;
create policy "personal_reemplaza_imagenes" on storage.objects
    for update to authenticated
    using (bucket_id = 'productos' and public.es_personal())
    with check (bucket_id = 'productos' and public.es_personal());
drop policy if exists "personal_borra_imagenes" on storage.objects;
create policy "personal_borra_imagenes" on storage.objects
    for delete to authenticated using (bucket_id = 'productos' and public.es_personal());

-- Límite de pedidos web: evita usar el formulario para llenar de correos a otra persona.
-- Máximo 3 por hora por teléfono o por correo, y 60 por hora en total.
create index if not exists idx_pedidos_en_linea_telefono on public.pedidos_en_linea (telefono, creado_en);
create index if not exists idx_pedidos_en_linea_correo on public.pedidos_en_linea (lower(correo), creado_en);

create or replace function public.limitar_pedidos_web()
returns trigger
language plpgsql security definer set search_path = public
as $$
begin
    if (select count(*) from public.pedidos_en_linea
        where creado_en > now() - interval '1 hour'
          and (telefono = new.telefono
               or (new.correo is not null and lower(correo) = lower(new.correo)))) >= 3 then
        raise exception 'limite_pedidos: demasiados pedidos con este teléfono o correo'
            using errcode = 'P0001';
    end if;
    if (select count(*) from public.pedidos_en_linea
        where creado_en > now() - interval '1 hour') >= 60 then
        raise exception 'limite_pedidos: demasiados pedidos en este momento'
            using errcode = 'P0001';
    end if;
    return new;
end;
$$;
revoke all on function public.limitar_pedidos_web() from public, anon, authenticated;

drop trigger if exists trg_pedidos_en_linea_limite on public.pedidos_en_linea;
create trigger trg_pedidos_en_linea_limite
    before insert on public.pedidos_en_linea
    for each row when (current_user = 'anon')
    execute function public.limitar_pedidos_web();

notify pgrst, 'reload schema';
commit;
