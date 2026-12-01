package com.desarrollo.reposys.database;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.Persistence;
import org.flywaydb.core.Flyway;


import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Punto único de acceso a la base de datos.
 *
 * Los servicios NO abren ni cierran EntityManager a mano: usan
 * {@link #transaccion(Function)} para operaciones que escriben y
 * {@link #consulta(Function)} para lecturas. Así una regla de negocio que toca
 * varias tablas (por ejemplo, confirmar un pedido) queda en una sola transacción.
 */
public final class JPAUtil {

    private static final String UNIDAD_PERSISTENCIA = "reposysPU";
    private static EntityManagerFactory emf;

    private JPAUtil() {
    }

    public static synchronized EntityManagerFactory getEntityManagerFactory() {
        if (emf == null) {
            Map<String, String> config = sobrescriturasDesdeEntorno();
            String password = System.getenv("REPOSYS_DB_PASSWORD");
            if (password == null || password.isBlank()) {
                throw new IllegalStateException("Falta REPOSYS_DB_PASSWORD. Configure la contraseña de PostgreSQL en las variables de entorno.");
            }
            String url = config.getOrDefault("jakarta.persistence.jdbc.url", "jdbc:postgresql://localhost:5432/reposys");
            String user = config.get("jakarta.persistence.jdbc.user");
            if (user == null || user.isBlank()) {
                throw new IllegalStateException("Falta REPOSYS_DB_USER. Configure el usuario de PostgreSQL en las variables de entorno.");
            }
            String esquema = esquemaPara(url, System.getenv("REPOSYS_DB_SCHEMA"));
            config.put("hibernate.default_schema", esquema);
            Flyway.configure(JPAUtil.class.getClassLoader())
                    .dataSource(url, user, password)
                    // Flyway crea el esquema si no existe y guarda en él su historial
                    .schemas(esquema)
                    .defaultSchema(esquema)
                    // La carpeta lleva guion a propósito: así no es un "paquete" del módulo y
                    // el sistema de módulos de Java no le oculta los archivos .sql a Flyway.
                    .locations("classpath:db/migraciones-sql")
                    // Una base creada antes por Hibernate se adopta como versión 0, así V1 (idempotente)
                    // también corre en ella y agrega las columnas de auditoría y versión que faltan.
                    .baselineOnMigrate(true)
                    .baselineVersion("0")
                    .load()
                    .migrate();
            try {
                emf = Persistence.createEntityManagerFactory(UNIDAD_PERSISTENCIA, config);
            } catch (RuntimeException e) {
                throw traducirConflictoOptimista(e);
            }
        }
        return emf;
    }

    /**
     * Esquema donde viven las tablas del negocio (REPOSYS_DB_SCHEMA; "public" si no se indica).
     *
     * <p>En Supabase NUNCA puede ser "public": Supabase publica ese esquema en su API REST y,
     * con la clave anon que va en el formulario web, cualquiera podría leer clientes y pagos.
     * Por eso, si la URL apunta a Supabase, se exige un esquema propio (p. ej. "reposys").</p>
     */
    static String esquemaPara(String url, String variable) {
        String esquema = variable == null || variable.isBlank() ? "public" : variable.trim().toLowerCase();
        if (!esquema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new IllegalStateException("REPOSYS_DB_SCHEMA no es un nombre de esquema válido: " + variable);
        }
        if ("public".equals(esquema) && url != null && url.toLowerCase().contains("supabase.")) {
            throw new IllegalStateException("La base está en Supabase: defina REPOSYS_DB_SCHEMA=reposys. "
                    + "El esquema public de Supabase es visible desde su API pública y expondría "
                    + "los datos de clientes y pagos.");
        }
        return esquema;
    }

    /** Permite que cada integrante use su propia contraseña sin editar persistence.xml. */
    private static Map<String, String> sobrescrituras;

    private static Map<String, String> sobrescriturasDesdeEntorno() {
        if (sobrescrituras == null) {
            sobrescrituras = new HashMap<>();
            copiar("REPOSYS_DB_URL", "jakarta.persistence.jdbc.url");
            copiar("REPOSYS_DB_USER", "jakarta.persistence.jdbc.user");
            copiar("REPOSYS_DB_PASSWORD", "jakarta.persistence.jdbc.password");
        }
        return sobrescrituras;
    }

    private static void copiar(String variable, String propiedad) {
        String valor = System.getenv(variable);
        if (valor != null && !valor.isBlank()) {
            sobrescrituras.put(propiedad, valor);
        }
    }

    /** Ejecuta un bloque de lectura y devuelve su resultado. */
    public static <T> T consulta(Function<EntityManager, T> bloque) {
        EntityManager em = getEntityManagerFactory().createEntityManager();
        try {
            return bloque.apply(em);
        } finally {
            em.close();
        }
    }

    /** Ejecuta un bloque dentro de una transacción; hace rollback si algo falla. */
    public static <T> T transaccion(Function<EntityManager, T> bloque) {
        EntityManager em = getEntityManagerFactory().createEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            T resultado = bloque.apply(em);
            tx.commit();
            return resultado;
        } catch (RuntimeException e) {
            if (tx.isActive()) {
                tx.rollback();
            }
            throw traducirConflictoOptimista(e);
        } finally {
            em.close();
        }
    }

    private static RuntimeException traducirConflictoOptimista(RuntimeException error) {
        for (Throwable actual = error; actual != null; actual = actual.getCause()) {
            if (actual instanceof jakarta.persistence.OptimisticLockException
                    || actual instanceof org.hibernate.StaleObjectStateException) {
                return new com.desarrollo.reposys.service.ReglaNegocioException(
                        "Otro usuario modificó estos datos al mismo tiempo. Vuelva a cargarlos e intente de nuevo.");
            }
        }
        return error;
    }

    public static void transaccionSinResultado(Consumer<EntityManager> bloque) {
        transaccion(em -> {
            bloque.accept(em);
            return null;
        });
    }

    public static synchronized void cerrar() {
        if (emf != null && emf.isOpen()) {
            emf.close();
        }
        emf = null;
    }
}
