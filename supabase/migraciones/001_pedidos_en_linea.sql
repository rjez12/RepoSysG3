-- =====================================================================================
-- RepoSys · Supabase · Tarea 3
-- Tabla de pedidos que los clientes envían desde el formulario web.
-- La app de escritorio los importa a su base local (PostgreSQL) como Pedido.
--
-- Cómo aplicarlo: Supabase → SQL Editor → pegar todo este archivo → Run.
-- Es idempotente: puede ejecutarse más de una vez sin duplicar nada.
--
-- Seguridad (Row Level Security):
--   anon           (formulario web, clave pública)  → SOLO puede INSERTAR pedidos nuevos.
--   authenticated  (personal, desde la app)         → puede LEER y ACTUALIZAR.
--   Nadie puede BORRAR desde la API: un pedido se rechaza o se cancela, no se elimina.
--   El cliente consulta su estado por código mediante la Edge Function consultar-estado.
-- =====================================================================================

create table if not exists public.pedidos_en_linea (
    id               bigint generated always as identity primary key,

    -- Código que ve el cliente para consultar su pedido (lo genera el formulario).
    codigo           text not null unique
                     check (codigo ~ '^[A-Z0-9]{8}$'),

    nombre_cliente   text not null check (char_length(btrim(nombre_cliente)) between 2 and 120),
    telefono         text not null check (telefono ~ '^[0-9 +\-]{7,20}$'),
    correo           text check (correo is null or correo ~* '^[^@\s]+@[^@\s]+\.[^@\s]+$'),

    producto         text not null check (char_length(btrim(producto)) between 2 and 120),
    cantidad         integer not null default 1 check (cantidad between 1 and 500),
    personalizacion  text check (char_length(personalizacion) <= 500),
    fecha_entrega    timestamptz not null,
    notas            text check (char_length(notas) <= 1000),

    -- Ciclo de vida en la nube. RECIBIDO lo pone el formulario; lo demás, la app.
    estado           text not null default 'RECIBIDO'
                     check (estado in ('RECIBIDO', 'IMPORTADO', 'RECHAZADO', 'CONFIRMADO',
                                       'EN_PRODUCCION', 'LISTO', 'ENTREGADO', 'CANCELADO')),
    motivo_rechazo   text,

    -- Enlace con el pedido de la base local una vez importado.
    pedido_local_id  bigint unique,
    importado_en     timestamptz,

    creado_en        timestamptz not null default now(),
    actualizado_en   timestamptz not null default now(),

    -- La entrega debe pedirse con al menos 1 día de anticipación (se valida al insertar).
    constraint ck_entrega_futura check (fecha_entrega > creado_en + interval '1 day'),
    constraint ck_rechazo_con_motivo check (estado <> 'RECHAZADO' or motivo_rechazo is not null)
);

comment on table public.pedidos_en_linea is
    'Pedidos enviados por clientes desde el formulario web; la app de escritorio los importa.';

-- Consultas reales: el monitor busca los RECIBIDOS por orden de llegada; la Edge Function, por código.
create index if not exists idx_pedidos_en_linea_estado on public.pedidos_en_linea (estado, creado_en);

-- actualizado_en se mantiene solo
create or replace function public.tocar_actualizado_en()
returns trigger language plpgsql as $$
begin
    new.actualizado_en := now();
    return new;
end;
$$;

drop trigger if exists trg_pedidos_en_linea_actualizado on public.pedidos_en_linea;
create trigger trg_pedidos_en_linea_actualizado
    before update on public.pedidos_en_linea
    for each row execute function public.tocar_actualizado_en();

-- ------------------------------------------------------------------- Row Level Security
alter table public.pedidos_en_linea enable row level security;

-- Permisos de tabla (RLS filtra encima de estos)
revoke all on public.pedidos_en_linea from anon, authenticated;
grant insert (codigo, nombre_cliente, telefono, correo, producto, cantidad,
              personalizacion, fecha_entrega, notas)
      on public.pedidos_en_linea to anon;
grant select, update on public.pedidos_en_linea to authenticated;

-- El público sólo crea pedidos nuevos, siempre en estado RECIBIDO y sin enlace local.
drop policy if exists "publico_inserta_pedidos" on public.pedidos_en_linea;
create policy "publico_inserta_pedidos" on public.pedidos_en_linea
    for insert to anon
    with check (estado = 'RECIBIDO' and pedido_local_id is null and importado_en is null);

-- El personal (usuario autenticado desde la app) ve y actualiza todos.
drop policy if exists "personal_lee_pedidos" on public.pedidos_en_linea;
create policy "personal_lee_pedidos" on public.pedidos_en_linea
    for select to authenticated using (true);

drop policy if exists "personal_actualiza_pedidos" on public.pedidos_en_linea;
create policy "personal_actualiza_pedidos" on public.pedidos_en_linea
    for update to authenticated using (true) with check (true);
