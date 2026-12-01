begin;

-- Los pedidos anteriores y el formulario de la versión anterior pueden omitirla.
alter table public.pedidos_en_linea
    add column direccion varchar(200)
    constraint ck_pedido_web_direccion check (char_length(btrim(direccion)) >= 1);

grant insert (direccion) on public.pedidos_en_linea to anon;
notify pgrst, 'reload schema';

commit;
