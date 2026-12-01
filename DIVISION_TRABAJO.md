# RepoSys — Arquitectura y división del trabajo

Sistema de gestión de pedidos y planificación de producción para repostería
(JavaFX 21 + Hibernate 6 + PostgreSQL).

Equipo: **Jesser Rodríguez** (responsable) y **Jimmy Selva**.

---

## 1. Estructura del proyecto

```
src/main/java/com/desarrollo/reposys/
├── model/        Entidades JPA (tablas) y enums. Sin lógica de pantalla.
├── dao/          Consultas a la BD. Reciben el EntityManager desde el servicio.
├── service/      REGLAS DE NEGOCIO. Validan, calculan y abren la transacción.
├── controller/   Controladores JavaFX. Leen el formulario, llaman al servicio, muestran errores.
├── database/     JPAUtil: conexión y manejo de transacciones.
├── api/          Cliente de la API externa de tipo de cambio (USD → C$).
├── util/         Alertas y formato de moneda/fechas.
├── ReposysApplication.java
└── Launcher.java
src/main/resources/
├── com/desarrollo/reposys/views/   Archivos .fxml (uno por pantalla)
├── com/desarrollo/reposys/css/     estilos.css
└── META-INF/persistence.xml        Configuración de Hibernate
```

### Reglas del equipo
1. **Controller → Service → DAO → BD.** Un controlador nunca usa un DAO ni `EntityManager`.
2. Toda validación va en el servicio y se lanza como `ReglaNegocioException`;
   el controlador sólo hace `Alertas.error(e)`.
3. Para mostrar listas en tablas usar DTO/record (ej. `ResumenPedido`) o consultas con
   `JOIN FETCH`, para evitar `LazyInitializationException`.
4. Dinero siempre `BigDecimal`, nunca `double`.
5. Copiar el patrón de **`IngredientesController` + `ingredientes-view.fxml`** para cada pantalla nueva.
6. El nombre del archivo FXML ya está conectado en `MainController`: basta con crear el archivo
   en `views/` y la opción del menú deja de mostrar "en construcción".

---

## 2. Qué ya está hecho (base común)

| Capa | Contenido |
|---|---|
| model | Cliente, Ingrediente, Producto, ItemReceta, Pedido, DetallePedido, Pago, Recurso, TareaProduccion + enums |
| dao | Genérico + uno por entidad principal |
| service | Todos los servicios con sus reglas (ver abajo) |
| database | `JPAUtil` con `consulta(...)` y `transaccion(...)` |
| api | `TipoCambioApiClient` (open.er-api.com, con caché y valor de respaldo sin internet) |
| UI | Ventana principal con menú, **Inicio** (resumen + tipo de cambio) y **Ingredientes** (CRUD completo, plantilla) |
| tests | `PedidoTest`, `PlanificadorHorarioTest` (9 pruebas, pasan) |

Reglas de negocio ya implementadas:
- Costo estimado de un producto y de un pedido a partir de la receta.
- Verificación antes de confirmar: ingredientes faltantes + horario de horno libre.
- Si el horno está ocupado, se proponen **3 horarios de entrega alternativos**.
- Al confirmar: se descuenta inventario (nunca queda negativo) y se reservan las tareas.
- Al cancelar un pedido confirmado se devuelven los ingredientes y se liberan los hornos.
- Pagos: no se aceptan montos mayores al saldo; no se entrega un pedido con saldo pendiente.
- Lista de compras: lo que piden los pedidos pendientes + lo necesario para llegar al mínimo.

---

## 3. División del trabajo

### Persona 1 — Jesser: Pedidos, clientes y pagos

| # | Tarea | Archivos a crear | Servicio que usa |
|---|---|---|---|
| 1 | Pantalla **Clientes** (CRUD + búsqueda) | `ClientesController`, `clientes-view.fxml` | `ClienteService` |
| 2 | Pantalla **Pedidos**: lista filtrable por estado | `PedidosController`, `pedidos-view.fxml` | `PedidoService.listar(...)` |
| 3 | Formulario **Nuevo pedido**: cliente, fecha/hora de entrega, productos con cantidad y personalización, total en vivo | `NuevoPedidoController`, `nuevo-pedido-view.fxml` (ventana modal) | `PedidoService.registrar`, `ProductoService.listarActivos` |
| 4 | Diálogo **Verificar / Confirmar**: tabla de ingredientes (requerido vs disponible, faltantes en rojo), costo y ganancia estimada, horario propuesto; si hay conflicto mostrar las alternativas con botón "Usar esta fecha" | `VerificacionController`, `verificacion-view.fxml` | `PedidoService.verificar`, `confirmar`, `reprogramarEntrega` |
| 5 | Botones de cambio de estado (En producción, Listo, Entregado, Cancelar) | dentro de `PedidosController` | `PedidoService.cambiarEstado` |
| 6 | Pantalla **Pagos**: elegir pedido, historial, total pagado, saldo, registrar anticipo/abono | `PagosController`, `pagos-view.fxml` | `PagoService` |
| 7 | Pruebas de `ClienteService`/`PagoService` con casos de error | `src/test/...` | |

### Persona 2 — Jimmy: Producción e inventario

| # | Tarea | Archivos a crear | Servicio que usa |
|---|---|---|---|
| 1 | Revisar/ajustar **Ingredientes** (ya hecho) y agregar costo de compra en US$ usando la API | `IngredientesController` | `InventarioService`, `TipoCambioApiClient` |
| 2 | Pantalla **Productos y recetas**: datos del producto, tiempos, unidades por horneada y tabla de ingredientes de la receta; mostrar costo unitario y margen % | `ProductosController`, `productos-view.fxml` | `ProductoService` |
| 3 | Pantalla **Planificación**: agenda del día/semana (tabla o vista por horno) con las tareas, filtro por fecha y cambio de estado de tarea | `PlanificacionController`, `planificacion-view.fxml` | `PlanificacionService.tareasEntre`, `cambiarEstadoTarea` |
| 4 | Gestión de **Recursos** (hornos): alta, desactivar | dentro de Planificación o `recursos-view.fxml` | `RecursoService` |
| 5 | Pantalla **Lista de compras**: tabla, costo total en C$ y US$ (API), botón para exportar a .txt/.csv | `ComprasController`, `compras-view.fxml` | `ListaComprasService`, `TipoCambioApiClient` |
| 6 | Ajustar horario laboral del negocio (hoy 7:00–18:00) si se requiere | `PlanificadorHorario.porDefecto()` | |
| 7 | Más pruebas del planificador | `PlanificadorHorarioTest` | |

### Punto de contacto entre los dos
`PedidoService` (Jesser) llama a `InventarioService` y `PlanificacionService` (Jimmy).
Si alguien cambia la firma de un método `public` de un servicio, avisa al otro antes de subirlo.
Los datos de prueba (ingredientes y productos) los carga Jimmy primero, porque Jesser los necesita
para registrar pedidos.

**Catálogo web (Supabase):** el formulario web ofrece sólo los productos publicados en
`catalogo_publico`. La app los publica al arrancar y con Archivo → Publicar catálogo web. En la
pantalla **Productos y recetas**, después de guardar, desactivar o cambiar el precio de un producto,
llamar a `ServiciosNube.publicarCatalogoEnSegundoPlano()` para que la web quede al día al instante.

**Migraciones:** V1–V6 ya existen. La siguiente migración que cree cualquiera de los dos es `V7__...`;
avisen al otro antes de subirla para no repetir número.

### Orden sugerido
1. **Semana 1:** ambos configuran la BD y ejecutan el proyecto. Jimmy: Productos y recetas. Jesser: Clientes.
2. **Semana 2:** Jesser: Pedidos + Nuevo pedido. Jimmy: Planificación + Recursos.
3. **Semana 3:** Jesser: Verificar/Confirmar + Pagos. Jimmy: Lista de compras + API en US$.
4. **Semana 4:** pruebas cruzadas (cada uno prueba el módulo del otro), corrección de errores, documento final.

---

## 4. Configuración de base de datos para cada integrante

### Opción A (recomendada para el equipo): base central en Supabase
Los dos se conectan a la misma base y ven los mismos datos al instante. Las tablas del negocio
viven en el esquema **`reposys`**, que Supabase no publica en su API (el formulario web sólo ve
`pedidos_en_linea` y `catalogo_publico`, en `public`).

1. En Supabase: **Connect** → pestaña **Connection String** → tipo **JDBC** → método
   **Session pooler** (funciona con IPv4; la conexión directa sólo acepta IPv6 en el plan gratis).
2. De esa cadena se toman tres datos para las variables de entorno (en la configuración de
   ejecución de IntelliJ):

   | Variable | Valor |
   |---|---|
   | `REPOSYS_DB_URL` | `jdbc:postgresql://aws-0-XX.pooler.supabase.com:5432/postgres?sslmode=require` (el host que muestre Supabase, sin `user` ni `password`) |
   | `REPOSYS_DB_USER` | `postgres.<referencia-del-proyecto>` (tal como aparece en la cadena) |
   | `REPOSYS_DB_PASSWORD` | La contraseña de la base que se definió al crear el proyecto (Project Settings → Database → Reset si se olvidó) |
   | `REPOSYS_DB_SCHEMA` | `reposys` (**obligatorio**: la app se niega a usar `public` en Supabase) |

3. El primero que abra la app crea las tablas (Flyway). Los datos de prueba se cargan una sola
   vez desde el **SQL Editor** de Supabase con `docs/base-de-datos/02_datos_prueba.sql`.
4. Con una base central, **los dos pueden dejar configuradas las variables `REPOSYS_SUPABASE_*`**:
   comparten catálogo y pedidos sin pisarse.

> **Regla:** un proyecto de Supabase = una sola base del negocio. La app lo hace cumplir: la
> primera base que sincroniza queda vinculada (`public.vinculo_base`) y cualquier otra base que
> intente usar el mismo proyecto ve "Nube vinculada a otra base" y no sincroniza nada.
> Para cambiar de base a propósito, borre el vínculo en el SQL Editor: `delete from public.vinculo_base;`

### Opción B: base local (para trabajar sin internet)
Sin `REPOSYS_DB_SCHEMA` (usa `public`) y **sin** las variables `REPOSYS_SUPABASE_*`.

1. Crear la base de datos en PostgreSQL (pgAdmin o psql):
   ```sql
   CREATE DATABASE reposys;
   ```
2. Como administrador, ejecutar `docs/base-de-datos/01_crear_rol.sql` y establecer las contraseñas de forma interactiva con `\password`. Usa `reposys_migrator` para aplicar migraciones y `reposys_app` para conectar la aplicación.
3. Define las variables de entorno (no hay credenciales por defecto y no edites `persistence.xml`):
   ```powershell
   setx REPOSYS_DB_PASSWORD "contraseña-configurada-localmente"
   setx REPOSYS_DB_USER "reposys_app"
   setx REPOSYS_DB_URL "jdbc:postgresql://localhost:5432/reposys"
   ```
   Cierra y vuelve a abrir IntelliJ para que las tome. Para el primer arranque y cada actualización, configura `REPOSYS_DB_USER=reposys_migrator`, porque Flyway usa la misma conexión JPA. En operación diaria utiliza `reposys_app`.
4. Ejecutar: `mvnw clean javafx:run`. Flyway migra al arrancar y Hibernate valida el esquema.
5. Datos de desarrollo opcionales: ejecutar manualmente `docs/base-de-datos/02_datos_prueba.sql`.
6. Respaldos y restauraciones: consultar `docs/base-de-datos/README.md` y los scripts PowerShell de esa carpeta.
7. Pruebas: `mvnw test`.

## 5. Trabajo con Git
- Rama `main` siempre debe compilar.
- Cada quien trabaja en su rama: `feature/pedidos-jesser`, `feature/produccion-jimmy`.
- Pull Request a `main` y el otro lo revisa antes de unir.
- No subir `target/` ni `.idea/workspace.xml` (ya están en `.gitignore`).
