begin;

-- Teléfono de Nicaragua: 8 dígitos con guion (8888-8888).
-- Fijos empiezan con 2; celulares con 5, 7 u 8.
-- NOT VALID: se exige a los pedidos nuevos sin rechazar los ya guardados.
alter table public.pedidos_en_linea
    drop constraint if exists pedidos_en_linea_telefono_check;

alter table public.pedidos_en_linea
    add constraint ck_pedido_web_telefono_ni
    check (telefono ~ '^[2578][0-9]{3}-[0-9]{4}$') not valid;

notify pgrst, 'reload schema';

commit;
