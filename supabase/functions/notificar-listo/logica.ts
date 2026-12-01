// Lógica de la Edge Function notificar-listo, sin dependencias de Deno (probada con Node).
//
// La invoca un Database Webhook de Supabase en cada UPDATE de pedidos_en_linea. Sólo envía
// el correo cuando el pedido PASA a LISTO, el cliente dejó correo y aún no se le avisó.

export interface FilaPedido {
  id: number;
  codigo: string;
  nombre_cliente: string;
  correo: string | null;
  producto: string;
  cantidad: number;
  fecha_entrega: string;
  estado: string;
  notificado_listo_en: string | null;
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

export interface Dependencias {
  /** Secreto compartido con el webhook (cabecera x-reposys-secreto). */
  secreto: string;
  negocio: string;
  telefonoNegocio: string;
  enviar: (correo: Correo) => Promise<void>;
  marcarNotificado: (id: number) => Promise<void>;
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

export function debeNotificar(evento: EventoWebhook): boolean {
  const nuevo = evento.record;
  return evento.type === "UPDATE"
    && evento.table === "pedidos_en_linea"
    && nuevo !== null
    && nuevo.estado === "LISTO"
    && evento.old_record?.estado !== "LISTO"
    && !!nuevo.correo
    && !nuevo.notificado_listo_en;
}

function escapar(texto: string): string {
  return texto.replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
}

export function armarCorreo(p: FilaPedido, negocio: string, telefonoNegocio: string): Correo {
  const nombre = p.nombre_cliente.trim().split(/\s+/)[0];
  const entrega = new Date(p.fecha_entrega).toLocaleString("es-NI", {
    timeZone: "America/Managua", dateStyle: "full", timeStyle: "short",
  });
  const contacto = telefonoNegocio ? ` Si tiene dudas, llámenos al ${telefonoNegocio}.` : "";
  const asunto = `Su pedido ${p.codigo} está listo`;
  const texto = `Hola, ${nombre}:\n\n`
    + `Su pedido ${p.codigo} (${p.cantidad} × ${p.producto}) ya está listo.\n`
    + `Entrega programada: ${entrega}.${contacto}\n\n${negocio}`;
  const html = `<div style="font-family:Segoe UI,Arial,sans-serif;color:#3A2724;max-width:520px">
  <p style="color:#964C38;font-weight:bold;margin:0">${escapar(negocio)}</p>
  <h1 style="font-family:Georgia,serif;font-weight:normal">¡Su pedido está listo, ${escapar(nombre)}!</h1>
  <p>Pedido <strong style="letter-spacing:.1em">${escapar(p.codigo)}</strong>:
     ${p.cantidad} × ${escapar(p.producto)}</p>
  <p>Entrega programada: <strong>${escapar(entrega)}</strong>.${escapar(contacto)}</p>
  <p style="color:#7A6A5F;font-size:13px">Recibió este correo porque lo indicó al hacer su pedido en línea.</p>
</div>`;
  return { para: p.correo!, asunto, html, texto };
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
  if (!debeNotificar(evento)) {
    return json(200, { enviado: false });
  }
  const pedido = evento.record!;
  try {
    await deps.enviar(armarCorreo(pedido, deps.negocio, deps.telefonoNegocio));
  } catch (e) {
    // 500 hace que el registro del webhook muestre el fallo; no se marca como notificado
    return json(500, { error: "No se pudo enviar el correo.", detalle: String(e) });
  }
  await deps.marcarNotificado(pedido.id);
  return json(200, { enviado: true, codigo: pedido.codigo });
}
