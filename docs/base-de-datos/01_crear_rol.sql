-- Ejecutar como administrador en la base reposys. Este rol es propietario del
-- esquema y se utiliza solo para Flyway/migraciones, nunca para operación diaria.
CREATE ROLE reposys_migrator LOGIN;
-- Configure contraseñas de forma interactiva en psql: \password reposys_migrator
CREATE ROLE reposys_app LOGIN;
-- Configure la contraseña de la aplicación: \password reposys_app
GRANT CONNECT ON DATABASE reposys TO reposys_migrator, reposys_app;
GRANT CREATE, USAGE ON SCHEMA public TO reposys_migrator;
GRANT USAGE ON SCHEMA public TO reposys_app;
GRANT CREATE ON DATABASE reposys TO reposys_migrator;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO reposys_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO reposys_app;
ALTER DEFAULT PRIVILEGES FOR ROLE reposys_migrator IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO reposys_app;
ALTER DEFAULT PRIVILEGES FOR ROLE reposys_migrator IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO reposys_app;

-- Base que ya existía (tablas creadas antes por postgres): las migraciones futuras
-- necesitan que reposys_migrator sea el dueño de las tablas para poder modificarlas.
DO $$
DECLARE t record;
BEGIN
    FOR t IN SELECT tablename FROM pg_tables WHERE schemaname = 'public' LOOP
        EXECUTE format('ALTER TABLE public.%I OWNER TO reposys_migrator', t.tablename);
    END LOOP;
END $$;

-- Uso:
--   * Instalar o actualizar la versión:  REPOSYS_DB_USER=reposys_migrator (aplica migraciones).
--   * Operación diaria en el negocio:    REPOSYS_DB_USER=reposys_app (sólo lee y escribe datos;
--     Flyway sólo verifica que no haya migraciones pendientes).
