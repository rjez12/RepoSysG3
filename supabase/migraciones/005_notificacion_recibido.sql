-- Registro del aviso de pedido recibido.

alter table public.pedidos_en_linea
    add column if not exists notificado_recibido_en timestamptz;

comment on column public.pedidos_en_linea.notificado_recibido_en is
    'Momento en que la Edge Function notificar-listo envió el correo "Recibimos su pedido".';
