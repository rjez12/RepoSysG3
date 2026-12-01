-- Registro del aviso de pedido listo.

alter table public.pedidos_en_linea
    add column if not exists notificado_listo_en timestamptz;

comment on column public.pedidos_en_linea.notificado_listo_en is
    'Momento en que la Edge Function notificar-listo envió el correo al cliente.';
