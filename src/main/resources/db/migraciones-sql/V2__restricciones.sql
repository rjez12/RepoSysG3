DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pagos_monto_positivo') THEN
        ALTER TABLE pagos ADD CONSTRAINT ck_pagos_monto_positivo CHECK (monto > 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_productos_precio_no_negativo') THEN
        ALTER TABLE productos ADD CONSTRAINT ck_productos_precio_no_negativo CHECK (precio_venta >= 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_productos_minutos_preparacion') THEN
        ALTER TABLE productos ADD CONSTRAINT ck_productos_minutos_preparacion CHECK (minutos_preparacion > 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_productos_minutos_horno') THEN
        ALTER TABLE productos ADD CONSTRAINT ck_productos_minutos_horno CHECK (minutos_horno > 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_productos_unidades_horneada') THEN
        ALTER TABLE productos ADD CONSTRAINT ck_productos_unidades_horneada CHECK (unidades_por_horneada > 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ingredientes_stock_actual') THEN
        ALTER TABLE ingredientes ADD CONSTRAINT ck_ingredientes_stock_actual CHECK (stock_actual >= 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ingredientes_stock_minimo') THEN
        ALTER TABLE ingredientes ADD CONSTRAINT ck_ingredientes_stock_minimo CHECK (stock_minimo >= 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ingredientes_costo') THEN
        ALTER TABLE ingredientes ADD CONSTRAINT ck_ingredientes_costo CHECK (costo_unitario >= 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_items_receta_cantidad') THEN
        ALTER TABLE items_receta ADD CONSTRAINT ck_items_receta_cantidad CHECK (cantidad > 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_detalles_cantidad') THEN
        ALTER TABLE detalles_pedido ADD CONSTRAINT ck_detalles_cantidad CHECK (cantidad > 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_detalles_precio') THEN
        ALTER TABLE detalles_pedido ADD CONSTRAINT ck_detalles_precio CHECK (precio_unitario >= 0);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_tareas_intervalo') THEN
        ALTER TABLE tareas_produccion ADD CONSTRAINT ck_tareas_intervalo CHECK (fin > inicio);
    END IF;
END $$;

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pedidos_estado') THEN
        ALTER TABLE pedidos ADD CONSTRAINT ck_pedidos_estado CHECK (estado IN ('PENDIENTE','CONFIRMADO','EN_PRODUCCION','LISTO','ENTREGADO','CANCELADO'));
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_pagos_metodo') THEN
        ALTER TABLE pagos ADD CONSTRAINT ck_pagos_metodo CHECK (metodo IN ('EFECTIVO','TRANSFERENCIA','TARJETA'));
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ingredientes_unidad') THEN
        ALTER TABLE ingredientes ADD CONSTRAINT ck_ingredientes_unidad CHECK (unidad IN ('GRAMO','MILILITRO','UNIDAD'));
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_tareas_tipo') THEN
        ALTER TABLE tareas_produccion ADD CONSTRAINT ck_tareas_tipo CHECK (tipo IN ('PREPARACION','HORNEADO','DECORADO'));
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_tareas_estado') THEN
        ALTER TABLE tareas_produccion ADD CONSTRAINT ck_tareas_estado CHECK (estado IN ('PENDIENTE','EN_PROCESO','COMPLETADA'));
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_recursos_tipo') THEN
        ALTER TABLE recursos ADD CONSTRAINT ck_recursos_tipo CHECK (tipo IN ('HORNO','MESA_TRABAJO','BATIDORA'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_pedidos_estado_fecha_entrega ON pedidos(estado, fecha_entrega);
CREATE INDEX IF NOT EXISTS idx_pedidos_cliente ON pedidos(cliente_id);
CREATE INDEX IF NOT EXISTS idx_pagos_pedido ON pagos(pedido_id);
CREATE INDEX IF NOT EXISTS idx_detalles_pedido ON detalles_pedido(pedido_id);
CREATE INDEX IF NOT EXISTS idx_tarea_recurso_horario ON tareas_produccion(recurso_id, inicio, fin);
CREATE INDEX IF NOT EXISTS idx_tareas_pedido ON tareas_produccion(pedido_id);
CREATE INDEX IF NOT EXISTS idx_items_receta_producto ON items_receta(producto_id);
CREATE INDEX IF NOT EXISTS idx_clientes_nombre_lower ON clientes(lower(nombre));


DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_detalles_pedido_pedido') THEN
        ALTER TABLE detalles_pedido ADD CONSTRAINT fk_detalles_pedido_pedido FOREIGN KEY (pedido_id) REFERENCES pedidos(id) ON DELETE CASCADE;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_detalles_pedido_producto') THEN
        ALTER TABLE detalles_pedido ADD CONSTRAINT fk_detalles_pedido_producto FOREIGN KEY (producto_id) REFERENCES productos(id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_pagos_pedido') THEN
        ALTER TABLE pagos ADD CONSTRAINT fk_pagos_pedido FOREIGN KEY (pedido_id) REFERENCES pedidos(id) ON DELETE CASCADE;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_pedidos_cliente') THEN
        ALTER TABLE pedidos ADD CONSTRAINT fk_pedidos_cliente FOREIGN KEY (cliente_id) REFERENCES clientes(id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_items_receta_producto') THEN
        ALTER TABLE items_receta ADD CONSTRAINT fk_items_receta_producto FOREIGN KEY (producto_id) REFERENCES productos(id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_items_receta_ingrediente') THEN
        ALTER TABLE items_receta ADD CONSTRAINT fk_items_receta_ingrediente FOREIGN KEY (ingrediente_id) REFERENCES ingredientes(id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_tareas_pedido') THEN
        ALTER TABLE tareas_produccion ADD CONSTRAINT fk_tareas_pedido FOREIGN KEY (pedido_id) REFERENCES pedidos(id) ON DELETE CASCADE;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_tareas_recurso') THEN
        ALTER TABLE tareas_produccion ADD CONSTRAINT fk_tareas_recurso FOREIGN KEY (recurso_id) REFERENCES recursos(id) ON DELETE RESTRICT;
    END IF;
END $$;

CREATE FUNCTION actualizar_fecha_modificacion() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_clientes_actualizado_en BEFORE UPDATE ON clientes FOR EACH ROW EXECUTE FUNCTION actualizar_fecha_modificacion();
CREATE TRIGGER trg_productos_actualizado_en BEFORE UPDATE ON productos FOR EACH ROW EXECUTE FUNCTION actualizar_fecha_modificacion();
CREATE TRIGGER trg_ingredientes_actualizado_en BEFORE UPDATE ON ingredientes FOR EACH ROW EXECUTE FUNCTION actualizar_fecha_modificacion();
CREATE TRIGGER trg_pedidos_actualizado_en BEFORE UPDATE ON pedidos FOR EACH ROW EXECUTE FUNCTION actualizar_fecha_modificacion();
CREATE TRIGGER trg_pagos_actualizado_en BEFORE UPDATE ON pagos FOR EACH ROW EXECUTE FUNCTION actualizar_fecha_modificacion();
