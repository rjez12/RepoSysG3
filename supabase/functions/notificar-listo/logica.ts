// Lógica de la Edge Function notificar-listo, sin dependencias de Deno (probada con Node).
//
// La invoca un Database Webhook de Supabase en INSERT y UPDATE de pedidos_en_linea y envía
// uno de dos correos al cliente (si dejó su correo):
//   - "recibido": cuando el cliente acaba de hacer el pedido (INSERT)
//   - "listo":    cuando el pedido PASA a LISTO (UPDATE)
// Cada aviso se envía una sola vez (columnas notificado_recibido_en / notificado_listo_en).
// El nombre de la función se conserva para no tener que reconfigurar el webhook.

export interface FilaPedido {
  id: number;
  codigo: string;
  nombre_cliente: string;
  correo: string | null;
  producto: string;
  cantidad: number;
  personalizacion?: string | null;
  fecha_entrega: string;
  estado: string;
  notificado_listo_en: string | null;
  notificado_recibido_en?: string | null;
}

/** Cuerpo que envía el Database Webhook de Supabase. */
export interface EventoWebhook {
  type: "INSERT" | "UPDATE" | "DELETE";
  table: string;
  record: FilaPedido | null;
  old_record: FilaPedido | null;
}

export interface Correo {
  para: string;
  asunto: string;
  html: string;
  texto: string;
}

export type TipoAviso = "recibido" | "listo";

export interface Dependencias {
  /** Secreto compartido con el webhook (cabecera x-reposys-secreto). */
  secreto: string;
  negocio: string;
  telefonoNegocio: string;
  enviar: (correo: Correo) => Promise<void>;
  marcarNotificado: (id: number, tipo: TipoAviso) => Promise<void>;
}

export type Proveedor =
  | { tipo: "gmail"; usuario: string; contrasenaApp: string }
  | { tipo: "resend"; apiKey: string }
  | { tipo: "ninguno" };

/**
 * Gmail tiene prioridad si están sus dos secretos (envía a cualquier correo sin dominio
 * propio); si no, Resend. La contraseña de aplicación de Google se muestra con espacios
 * ("abcd efgh ijkl mnop"): se quitan para que funcione tal cual se copie.
 */
export function elegirProveedor(env: (nombre: string) => string | undefined): Proveedor {
  const usuario = env("GMAIL_USUARIO")?.trim();
  const contrasena = env("GMAIL_CONTRASENA_APP")?.replace(/\s+/g, "");
  if (usuario && contrasena) {
    return { tipo: "gmail", usuario, contrasenaApp: contrasena };
  }
  const resend = env("RESEND_API_KEY")?.trim();
  if (resend) {
    return { tipo: "resend", apiKey: resend };
  }
  return { tipo: "ninguno" };
}

/** Qué aviso corresponde a este evento, o null si ninguno. */
export function tipoDeAviso(evento: EventoWebhook): TipoAviso | null {
  const nuevo = evento.record;
  if (evento.table !== "pedidos_en_linea" || nuevo === null || !nuevo.correo) {
    return null;
  }
  if (evento.type === "INSERT" && nuevo.estado === "RECIBIDO" && !nuevo.notificado_recibido_en) {
    return "recibido";
  }
  if (evento.type === "UPDATE" && nuevo.estado === "LISTO"
    && evento.old_record?.estado !== "LISTO" && !nuevo.notificado_listo_en) {
    return "listo";
  }
  return null;
}

/** Se conserva por compatibilidad: true sólo para el aviso de LISTO. */
export function debeNotificar(evento: EventoWebhook): boolean {
  return tipoDeAviso(evento) === "listo";
}

function escapar(texto: string): string {
  return texto.replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
}

function plantilla(negocio: string, titulo: string, cuerpoHtml: string): string {
  return `<div style="font-family:Segoe UI,Arial,sans-serif;color:#3A2724;max-width:520px">
  <p style="color:#964C38;font-weight:bold;margin:0">${escapar(negocio)}</p>
  <h1 style="font-family:Georgia,serif;font-weight:normal">${titulo}</h1>
  ${cuerpoHtml}
  <p style="color:#7A6A5F;font-size:13px">Recibió este correo porque lo indicó al hacer su pedido en línea.</p>
</div>`;
}

export function armarCorreo(p: FilaPedido, negocio: string, telefonoNegocio: string,
  tipo: TipoAviso = "listo"): Correo {
  const nombre = p.nombre_cliente.trim().split(/\s+/)[0];
  const entrega = new Date(p.fecha_entrega).toLocaleString("es-NI", {
    timeZone: "America/Managua", dateStyle: "full", timeStyle: "short",
  });
  const contacto = telefonoNegocio ? ` Si tiene dudas, llámenos al ${telefonoNegocio}.` : "";
  const detalle = `${p.cantidad} × ${p.producto}`;

  if (tipo === "recibido") {
    const personalizacion = p.personalizacion ? `\nPersonalización: ${p.personalizacion}` : "";
    const texto = `Hola, ${nombre}:\n\n`
      + `Recibimos su pedido ${p.codigo}: ${detalle}.${personalizacion}\n`
      + `Entrega solicitada: ${entrega}.\n`
      + `Lo revisaremos y le confirmaremos por teléfono. Le avisaremos por correo cuando esté listo.`
      + `${contacto}\n\nConsulte el estado con su código ${p.codigo}.\n\n${negocio}`;
    const html = plantilla(negocio, `Recibimos su pedido, ${escapar(nombre)}`, `
  <p>Su código de pedido es</p>
  <p style="font-family:Consolas,monospace;font-size:26px;letter-spacing:.18em;background:#EFE6DC;
            display:inline-block;padding:8px 14px;border-radius:10px;margin:0">${escapar(p.codigo)}</p>
  <p><strong>${escapar(detalle)}</strong>${p.personalizacion
        ? `<br>Personalización: ${escapar(p.personalizacion)}` : ""}</p>
  <p>Entrega solicitada: <strong>${escapar(entrega)}</strong>.</p>
  <p>Lo revisaremos y le confirmaremos por teléfono. Le avisaremos por correo cuando esté listo.${escapar(contacto)}</p>`);
    return { para: p.correo!, asunto: `Recibimos su pedido ${p.codigo}`, html, texto };
  }

  const texto = `Hola, ${nombre}:\n\n`
    + `Su pedido ${p.codigo} (${detalle}) ya está listo.\n`
    + `Entrega programada: ${entrega}.${contacto}\n\n${negocio}`;
  const html = plantilla(negocio, `¡Su pedido está listo, ${escapar(nombre)}!`, `
  <p>Pedido <strong style="letter-spacing:.1em">${escapar(p.codigo)}</strong>: ${escapar(detalle)}</p>
  <p>Entrega programada: <strong>${escapar(entrega)}</strong>.${escapar(contacto)}</p>`);
  return { para: p.correo!, asunto: `Su pedido ${p.codigo} está listo`, html, texto };
}

function json(estado: number, cuerpo: unknown): Response {
  return new Response(JSON.stringify(cuerpo), {
    status: estado,
    headers: { "Content-Type": "application/json; charset=utf-8" },
  });
}

export async function procesar(req: Request, deps: Dependencias): Promise<Response> {
  if (req.method !== "POST") {
    return json(405, { error: "Use POST." });
  }
  // La función no verifica JWT: el webhook se autentica con un secreto propio
  if (!deps.secreto || req.headers.get("x-reposys-secreto") !== deps.secreto) {
    return json(401, { error: "No autorizado." });
  }
  let evento: EventoWebhook;
  try {
    evento = await req.json();
  } catch (_e) {
    return json(400, { error: "Cuerpo inválido." });
  }
  const tipo = tipoDeAviso(evento);
  if (tipo === null) {
    return json(200, { enviado: false });
  }
  const pedido = evento.record!;
  try {
    await deps.enviar(armarCorreo(pedido, deps.negocio, deps.telefonoNegocio, tipo));
  } catch (e) {
    // 500 hace que el registro del webhook muestre el fallo; no se marca como notificado
    return json(500, { error: "No se pudo enviar el correo.", detalle: String(e) });
  }
  await deps.marcarNotificado(pedido.id, tipo);
  return json(200, { enviado: true, aviso: tipo, codigo: pedido.codigo });
}
