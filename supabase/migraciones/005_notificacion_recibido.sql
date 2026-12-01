-- =====================================================================================
-- RepoSys · Supabase · Aviso por correo al RECIBIR el pedido
-- Marca cuándo se envió el correo "Recibimos su pedido" (evita enviarlo dos veces).
--
-- Cómo aplicarlo: Supabase → SQL Editor → pegar → Run. Es idempotente.
-- Requiere 001_pedidos_en_linea.sql.
-- =====================================================================================

alter table public.pedidos_en_linea
    add column if not exists notificado_recibido_en timestamptz;

comment on column public.pedidos_en_linea.notificado_recibido_en is
    'Momento en que la Edge Function notificar-listo envió el correo "Recibimos su pedido".';
