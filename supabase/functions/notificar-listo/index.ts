// Edge Function: envía un correo al cliente cuando su pedido web pasa a LISTO.
//
// La invoca un Database Webhook (UPDATE en pedidos_en_linea) con la cabecera
// x-reposys-secreto. El correo sale por la API de Resend; la clave de Resend vive sólo
// en los secretos de Supabase, nunca en la app de escritorio ni en el formulario web.
//
// Secretos requeridos (Edge Functions → Secrets):
//   RESEND_API_KEY      clave de Resend
//   WEBHOOK_SECRETO     el mismo valor que se pone en la cabecera del webhook
// Opcionales: CORREO_REMITENTE, NEGOCIO_NOMBRE, NEGOCIO_TELEFONO
import { type Correo, procesar } from "./logica.ts";

const URL_BASE = Deno.env.get("SUPABASE_URL")!;
const CLAVE_SERVICIO = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const RESEND_API_KEY = Deno.env.get("RESEND_API_KEY") ?? "";
// onboarding@resend.dev sólo entrega a la cuenta dueña de Resend: para clientes reales
// hay que verificar un dominio propio en Resend y cambiar CORREO_REMITENTE.
const REMITENTE = Deno.env.get("CORREO_REMITENTE") ?? "RepoSys <onboarding@resend.dev>";

async function enviar(correo: Correo): Promise<void> {
  const resp = await fetch("https://api.resend.com/emails", {
    method: "POST",
    headers: { Authorization: `Bearer ${RESEND_API_KEY}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      from: REMITENTE,
      to: [correo.para],
      subject: correo.asunto,
      html: correo.html,
      text: correo.texto,
    }),
  });
  if (!resp.ok) {
    throw new Error(`Resend respondió ${resp.status}: ${await resp.text()}`);
  }
}

async function marcarNotificado(id: number): Promise<void> {
  await fetch(`${URL_BASE}/rest/v1/pedidos_en_linea?id=eq.${id}`, {
    method: "PATCH",
    headers: {
      apikey: CLAVE_SERVICIO,
      Authorization: `Bearer ${CLAVE_SERVICIO}`,
      "Content-Type": "application/json",
      Prefer: "return=minimal",
    },
    body: JSON.stringify({ notificado_listo_en: new Date().toISOString() }),
  });
}

Deno.serve((req) =>
  procesar(req, {
    secreto: Deno.env.get("WEBHOOK_SECRETO") ?? "",
    negocio: Deno.env.get("NEGOCIO_NOMBRE") ?? "RepoSys Repostería",
    telefonoNegocio: Deno.env.get("NEGOCIO_TELEFONO") ?? "",
    enviar,
    marcarNotificado,
  })
);
