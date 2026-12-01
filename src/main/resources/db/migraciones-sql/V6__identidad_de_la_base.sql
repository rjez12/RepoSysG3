-- Código único de esta base del negocio. Supabase guarda a qué base está vinculado y la app
-- se niega a sincronizar si otra base distinta intenta usar el mismo proyecto de Supabase
-- (evita que dos bases se pisen el catálogo y los pedidos web).
-- Todas las computadoras conectadas a esta misma base comparten este código.
CREATE TABLE IF NOT EXISTS instalacion (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Garantiza una sola fila: la columna sólo admite TRUE y es única
    unica     BOOLEAN NOT NULL DEFAULT TRUE UNIQUE CHECK (unica)
);

INSERT INTO instalacion DEFAULT VALUES ON CONFLICT DO NOTHING;
