# Base de datos RepoSys

PostgreSQL es el almacén operativo. Flyway aplica `src/main/resources/db/migraciones-sql` al iniciar, antes de que Hibernate compruebe el mapeo con `validate`. Configure `REPOSYS_DB_URL`, `REPOSYS_DB_USER` y `REPOSYS_DB_PASSWORD`; no hay contraseña predeterminada.

## Modelo

```mermaid
erDiagram
  clientes ||--o{ pedidos : realiza
  pedidos ||--o{ detalles_pedido : contiene
  productos ||--o{ detalles_pedido : vendido
  productos ||--o{ items_receta : receta
  ingredientes ||--o{ items_receta : compone
  pedidos ||--o{ pagos : recibe
  pedidos ||--o{ tareas_produccion : programa
  recursos o|--o{ tareas_produccion : reserva
```

## Tablas

- `clientes`: datos de contacto y auditoría.
- `ingredientes`: unidad, existencia, costo, activo y versión optimista.
- `productos`: catálogo, precio, tiempos y capacidad por horneada.
- `items_receta`: cantidad de cada ingrediente por producto; combinación única.
- `pedidos`: cliente, fechas, estado, notas, versión y auditoría.
- `detalles_pedido`: producto, cantidad, precio congelado y personalización; se elimina con el pedido.
- `pagos`: abonos, método y referencia; se eliminan con el pedido.
- `recursos`: hornos, mesas y otros recursos compartidos.
- `tareas_produccion`: intervalo, tipo, estado y recurso opcional.

## Instalación desde cero

1. Instale PostgreSQL 18 y cree la base `reposys`.
2. Ejecute `01_crear_rol.sql` como administrador; defina las contraseñas de manera interactiva. Use el rol migrador al inicializar/aplicar versiones y el rol `reposys_app` para la aplicación.
3. Defina `REPOSYS_DB_URL=jdbc:postgresql://localhost:5432/reposys`, `REPOSYS_DB_USER` y `REPOSYS_DB_PASSWORD` en el entorno.
4. Inicie RepoSys. Flyway creará la estructura; Hibernate valida que las entidades coincidan.

## Actualizar una base existente

Realice un respaldo primero. La aplicación ejecuta Flyway con `baselineOnMigrate`: si encuentra tablas creadas anteriormente por Hibernate pero no historial Flyway, adopta el estado existente como baseline y continúa con migraciones posteriores. V1 define el esquema para bases nuevas; V2 aplica restricciones e índices. Revise y corrija previamente datos antiguos que no cumplan los checks de V2.

## Datos de desarrollo

Después de instalar, ejecute manualmente `02_datos_prueba.sql` con `psql` o pgAdmin. No es una migración ni se ejecuta al arrancar. Los inserts son reejecutables y no sustituyen datos existentes.

## Respaldar y restaurar

PowerShell: `./respaldo.ps1` crea un dump custom fechado. Restaure a una base preparada con `./restaurar.ps1 -Backup ruta/al/archivo.dump`. Ambos scripts requieren `REPOSYS_DB_PASSWORD` en el entorno y usan `pg_dump`/`pg_restore` del cliente PostgreSQL. El respaldo requiere un usuario con lectura; restaurar necesita permisos suficientes en la base destino.
