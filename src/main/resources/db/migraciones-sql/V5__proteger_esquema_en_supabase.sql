-- Defensa adicional cuando la base del negocio vive en Supabase (esquema "reposys").
-- Supabase ya no publica en su API los esquemas distintos de public, pero aquí se le quita
-- explícitamente a los roles de la API (anon y authenticated) todo acceso al esquema del
-- negocio, presente y futuro. Así, aunque alguien agregue el esquema a "Exposed schemas"
-- por error, la clave pública del formulario no puede leer clientes, pedidos ni pagos.
--
-- En una base local esos roles no existen y en "public" no se toca nada (ahí viven las
-- tablas web de Supabase, que sí necesitan esos roles): la migración no hace nada.
DO $$
DECLARE
    esquema text := current_schema();
BEGIN
    IF esquema <> 'public'
       AND EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon')
       AND EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        EXECUTE format('REVOKE ALL ON SCHEMA %I FROM anon, authenticated', esquema);
        EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA %I FROM anon, authenticated', esquema);
        EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA %I FROM anon, authenticated', esquema);
        EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA %I FROM anon, authenticated', esquema);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I REVOKE ALL ON TABLES FROM anon, authenticated', esquema);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I REVOKE ALL ON SEQUENCES FROM anon, authenticated', esquema);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I REVOKE ALL ON FUNCTIONS FROM anon, authenticated', esquema);
    END IF;
END $$;
