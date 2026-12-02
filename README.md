# RepoSys

Sistema de escritorio para gestionar pedidos y producción de una repostería. Permite verificar ingredientes y disponibilidad del horno antes de confirmar, controlar inventario y pagos, y exportar reportes en PDF y Excel.

- **Pedidos en línea** · [Formulario de clientes](https://reposysg3-web.vercel.app/)
- **Tecnologías** · Java 21, JavaFX, Hibernate, PostgreSQL, Flyway, Supabase y JasperReports.

## Ejecutar la aplicación

1. Abre el proyecto Maven en IntelliJ IDEA con JDK 21.
2. Configura `REPOSYS_DB_URL`, `REPOSYS_DB_USER` y `REPOSYS_DB_PASSWORD`. Para la base compartida en Supabase, define también `REPOSYS_DB_SCHEMA=reposys`.
3. Ejecuta la clase `com.desarrollo.reposys.Launcher` o usa `.\mvnw.cmd javafx:run` en Windows.

Consulta la [configuración de la base](docs/base-de-datos/README.md) y la [integración con Supabase](supabase/README.md) para habilitar la sincronización con el formulario.

**Equipo** · Jesser Rodríguez y Jimmy Selva.
