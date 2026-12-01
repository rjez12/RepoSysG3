-- Enlace entre un pedido local y el pedido que el cliente envió desde la web (Supabase).
-- Es único: impide importar dos veces el mismo pedido web aunque falle la red a mitad
-- de la importación. NULL para los pedidos registrados en el mostrador.
ALTER TABLE pedidos ADD COLUMN IF NOT EXISTS codigo_web VARCHAR(8);

DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_pedidos_codigo_web') THEN
        ALTER TABLE pedidos ADD CONSTRAINT uq_pedidos_codigo_web UNIQUE (codigo_web);
    END IF;
END $$;
