-- =====================================================================================
-- RepoSys · Supabase · Aviso por correo cuando el pedido queda LISTO
-- Marca cuándo se avisó al cliente para no enviar el mismo correo dos veces
-- (por ejemplo si el monitor vuelve a escribir LISTO al conciliar estados).
--
-- Cómo aplicarlo: Supabase → SQL Editor → pegar → Run. Es idempotente.
-- Requiere 001_pedidos_en_linea.sql.
-- =====================================================================================

alter table public.pedidos_en_linea
    add column if not exists notificado_listo_en timestamptz;

comment on column public.pedidos_en_linea.notificado_listo_en is
    'Momento en que la Edge Function notificar-listo envió el correo al cliente.';
