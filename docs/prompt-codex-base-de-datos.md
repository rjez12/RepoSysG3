--write
Repositorio RepoSys: Java 21, JavaFX 21, Hibernate 6.6 (JPA) y PostgreSQL 18, con Maven Wrapper (mvnw.cmd) y module-info.java.
Rama actual: feature/jesser-bloque1. NO hagas commits ni cambies de rama.
Para compilar en este equipo, define primero JAVA_HOME="C:\Program Files\Java\jdk-21.0.12".

OBJETIVO
Llevar la base de datos de "tablas que Hibernate crea solo" a un esquema profesional y versionado,
apto para un negocio que usará el sistema todos los días. Reutiliza las entidades existentes
(src/main/java/com/desarrollo/reposys/model) y respeta EXACTAMENTE los nombres actuales de tablas
y columnas (clientes, ingredientes, productos, items_receta, pedidos, detalles_pedido, pagos,
recursos, tareas_produccion) para no romper los datos que ya existen ni el código de Jimmy.

1. MIGRACIONES CON FLYWAY
- Agrega Flyway (flyway-core y flyway-database-postgresql, versión estable actual) al pom.xml y
  ajusta module-info.java (requires org.flywaydb.core). Si Flyway da problemas con JPMS, explícalo
  y resuélvelo de la forma más simple posible, sin desactivar el sistema de módulos.
- Crea src/main/resources/db/migration/V1__esquema_inicial.sql con el esquema completo equivalente
  a las entidades actuales: tipos, precisión de decimales (NUMERIC 12,2 para dinero y 14,3 para
  cantidades), NOT NULL, UNIQUE y llaves foráneas.
- Ejecuta las migraciones al arrancar, antes de crear el EntityManagerFactory (en JPAUtil),
  usando la misma URL, usuario y contraseña que ya resuelve JPAUtil (variables REPOSYS_DB_*).
- Usa baselineOnMigrate para que una base creada antes por Hibernate se adopte sin perder datos.
- Cambia hibernate.hbm2ddl.auto de "update" a "validate".

2. INTEGRIDAD EN LA BASE DE DATOS (V2__restricciones.sql)
- CHECK: montos de pagos > 0; precios, costos y existencias >= 0; cantidades de detalle y receta > 0;
  minutos y unidades por horneada > 0; tareas con fin > inicio.
- CHECK de los enums guardados como texto (estado de pedido, método de pago, unidad de medida,
  tipo y estado de tarea, tipo de recurso), con los valores exactos de cada enum Java.
- ON DELETE coherente: detalles y pagos se borran con su pedido (CASCADE); clientes, productos,
  ingredientes y recursos con referencias NO se borran (RESTRICT).
- Índices para las consultas reales del código: pedidos(estado, fecha_entrega), pedidos(cliente_id),
  pagos(pedido_id), detalles_pedido(pedido_id), tareas_produccion(recurso_id, inicio, fin),
  tareas_produccion(pedido_id), items_receta(producto_id), y búsqueda de clientes sin distinguir
  mayúsculas (lower(nombre)).

3. AUDITORÍA Y CONCURRENCIA
- Columnas creado_en y actualizado_en (timestamptz, default now()) en clientes, productos,
  ingredientes, pedidos y pagos, con un trigger que actualice actualizado_en. Mapéalas en las
  entidades como solo lectura (insertable/updatable = false) o con @CreationTimestamp/@UpdateTimestamp.
- Bloqueo optimista: agrega una columna version (@Version) a Pedido e Ingrediente. Dos usuarios
  que confirman pedidos a la vez no deben dejar el inventario inconsistente. Si se produce un
  OptimisticLockException, el servicio debe traducirlo a una ReglaNegocioException con un mensaje
  claro ("Otro usuario modificó este pedido; vuelva a cargarlo").

4. SEGURIDAD Y CONFIGURACIÓN
- Quita de persistence.xml el usuario y la contraseña por defecto (postgres/postgres). Si falta
  REPOSYS_DB_PASSWORD, la app debe mostrar el diálogo de error de conexión ya existente con una
  explicación clara, sin intentar credenciales por defecto.
- Crea docs/base-de-datos/01_crear_rol.sql (no lo ejecutes): un rol reposys_app con permisos
  mínimos (conectar; SELECT/INSERT/UPDATE/DELETE en las tablas; USAGE en las secuencias) y un
  propietario separado para las migraciones. Explica en comentarios cuándo usar cada uno.

5. DATOS DE PRUEBA (solo desarrollo)
- Crea docs/base-de-datos/02_datos_prueba.sql (no es una migración y no se ejecuta solo): 2 hornos
  y 1 mesa de trabajo, 12 ingredientes reales de repostería, 6 productos con su receta, 5 clientes
  y 6 pedidos en distintos estados con pagos. Debe ser idempotente (ON CONFLICT DO NOTHING).
  Esto desbloquea las pruebas de Pedidos y Pagos mientras Jimmy termina sus pantallas.

6. RESPALDOS
- Crea docs/base-de-datos/respaldo.ps1 y restaurar.ps1 con pg_dump/pg_restore (formato custom,
  nombre con fecha, contraseña tomada de la variable de entorno, nunca escrita en el script).

7. DOCUMENTACIÓN
- docs/base-de-datos/README.md: diagrama entidad-relación en Mermaid, descripción de cada tabla,
  cómo instalar desde cero, cómo actualizar una base existente, cómo cargar datos de prueba y
  cómo respaldar y restaurar.
- Actualiza la sección 4 de DIVISION_TRABAJO.md con los pasos nuevos.

RESTRICCIONES
- No cambies la lógica de negocio de los servicios ni toques controladores o vistas.
- No incluyas la tabla pedidos_en_linea: pertenece a Supabase (Tarea 3), no a esta base.
- Nada de credenciales reales en ningún archivo.

VERIFICACIÓN AL TERMINAR
- mvnw.cmd -q compile y mvnw.cmd test deben pasar.
- Revisa que cada columna del SQL coincida con su mapeo JPA (nombre, tipo, nulabilidad), porque
  con hbm2ddl=validate cualquier diferencia impide arrancar.
- Reporta: archivos creados y modificados, decisiones tomadas, y lo que no pudiste probar
  (por ejemplo, ejecutar las migraciones contra PostgreSQL real).
