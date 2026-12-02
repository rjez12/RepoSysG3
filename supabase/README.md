# RepoSys en Supabase

Backend en la nube para los pedidos en línea. La base local (PostgreSQL + Flyway) sigue siendo
la fuente de verdad del negocio; Supabase sólo guarda lo que el cliente necesita ver.

```
Cliente (web/)  ──INSERT──▶  pedidos_en_linea  ◀──importa / actualiza estado──  App de escritorio
       │                          │                                                    │
       ├──lee──▶ catalogo_publico ◀────────────────── publica productos ───────────────┘
       └──GET──▶ Edge Function consultar-estado
                                  │ (UPDATE a LISTO)
                                  └──Database Webhook──▶ Edge Function notificar-listo ──▶ Resend (correo)
```

## 1. Tablas (SQL Editor, en orden)

| Archivo | Qué crea |
|---|---|
| `migraciones/001_pedidos_en_linea.sql` | Pedidos web con RLS: el público sólo inserta |
| `migraciones/002_catalogo_publico.sql` | Catálogo publicado por la app y validación del producto |
| `migraciones/003_notificacion_listo.sql` | Columna para no repetir el correo de "listo" |
| `migraciones/004_vinculo_base.sql` | Vínculo con una sola base del negocio (impide que dos bases se mezclen) |
| `migraciones/005_notificacion_recibido.sql` | Columna para no repetir el correo de "pedido recibido" |
| `migraciones/006_direccion_pedido_web.sql` | Dirección de entrega en los pedidos web |
| `migraciones/007_storage_productos.sql` | Bucket `productos` (lectura pública) y permisos de subida para el personal |
| `migraciones/008_imagen_catalogo.sql` | Foto de cada producto en el catálogo. Aplicar antes de usar la app que publica fotos |

Todos son idempotentes: se pueden volver a ejecutar sin dañar nada.

## 2. Edge Functions

### Opción A: desde el panel (sin instalar nada)
1. **Edge Functions → Deploy a new function → Via Editor**.
2. Nombre exacto: `consultar-estado`. Cree dos archivos y pegue el contenido de
   `functions/consultar-estado/index.ts` y `functions/consultar-estado/logica.ts`.
3. Desactive **Enforce JWT verification** (la función es pública) y despliegue.
4. Repita con `notificar-listo` (`index.ts` y `logica.ts`), también sin verificación JWT:
   esa función se protege con su propio secreto.

### Opción B: con la CLI
```powershell
npx supabase login
npx supabase link --project-ref SU_REF_DE_PROYECTO
npx supabase functions deploy consultar-estado
npx supabase functions deploy notificar-listo
```
`config.toml` ya indica que ninguna de las dos exige JWT.

## 3. Correos al cliente: pedido recibido y pedido listo

La función `notificar-listo` envía dos avisos (sólo si el cliente dejó su correo):
**"Recibimos su pedido"** al crearse y **"Su pedido está listo"** al pasar a LISTO.

1. Elija el proveedor de correo (si configura ambos, se usa Gmail):
   - **Gmail (gratis, envía a cualquier correo):** en la cuenta de Google active la
     verificación en dos pasos y cree una **contraseña de aplicación** en
     myaccount.google.com/apppasswords. Secretos: `GMAIL_USUARIO` (la dirección) y
     `GMAIL_CONTRASENA_APP` (los 16 caracteres; con o sin espacios). Límite: ~500 correos al día.
   - **Resend:** cuenta en resend.com y una API key. Secreto: `RESEND_API_KEY`.
2. En Supabase, **Edge Functions → Secrets**, agregue además:
   - `WEBHOOK_SECRETO`: una cadena larga al azar inventada por usted.
   - Opcionales: `NEGOCIO_NOMBRE`, `NEGOCIO_TELEFONO` y `CORREO_REMITENTE` (sólo Resend).
3. **Database → Webhooks → Create a new hook**:
   - Tabla `pedidos_en_linea`, eventos **Insert** y **Update**.
   - Tipo **Supabase Edge Functions**, función `notificar-listo`, método POST.
   - En **HTTP Headers** agregue `x-reposys-secreto` con el mismo valor de `WEBHOOK_SECRETO`.

> Con el remitente de prueba `onboarding@resend.dev`, Resend sólo entrega correos a la
> dirección dueña de la cuenta de Resend. Para enviar a clientes reales hay que verificar
> un dominio propio en Resend y poner `CORREO_REMITENTE`, p. ej. `Pedidos <pedidos@su-dominio.com>`.

## 4. Pruebas

La lógica de las funciones no depende de Deno y se prueba con Node 22.6 o superior:

```powershell
node --test supabase/functions/pruebas/funciones.test.ts
```

## Seguridad en resumen
- La clave **anon** es pública (va en el formulario). Con ella sólo se lee el catálogo activo y se
  crean pedidos nuevos.
- La app de escritorio entra como **usuario del personal** (Supabase Auth); no usa la clave de servicio.
- La **clave de servicio** y la de **Resend** existen sólo como secretos de las Edge Functions.
- `consultar-estado` nunca devuelve nombre, teléfono ni correo.
