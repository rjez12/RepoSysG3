// Edge Function: envía un correo al cliente al RECIBIR su pedido web y cuando pasa a LISTO.
//
// La invoca un Database Webhook (INSERT y UPDATE en pedidos_en_linea) con la cabecera
// x-reposys-secreto. Las credenciales de correo viven sólo en los secretos de Supabase,
// nunca en la app de escritorio ni en el formulario web.
//
// Secretos (Edge Functions → Secrets):
//   WEBHOOK_SECRETO        obligatorio: el mismo valor de la cabecera del webhook
//   Proveedor de correo, uno de los dos (si están ambos, se usa Gmail):
//     GMAIL_USUARIO + GMAIL_CONTRASENA_APP   Gmail con contraseña de aplicación (gratis)
//     RESEND_API_KEY                         Resend (requiere dominio propio para clientes)
//   Opcionales: CORREO_REMITENTE, NEGOCIO_NOMBRE, NEGOCIO_TELEFONO
import nodemailer from "npm:nodemailer@6.9.16";
import { type Correo, elegirProveedor, procesar, type TipoAviso } from "./logica.ts";

const URL_BASE = Deno.env.get("SUPABASE_URL")!;
const CLAVE_SERVICIO = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const NEGOCIO = Deno.env.get("NEGOCIO_NOMBRE") ?? "RepoSys Repostería";
const proveedor = elegirProveedor((n) => Deno.env.get(n));

// Gmail: Supabase bloquea los puertos 25 y 587 en las Edge Functions; 465 (SSL) sí funciona.
// Al arrancar, deja constancia del proveedor elegido (sin mostrar credenciales)
console.log(`notificar-listo: proveedor de correo = ${proveedor.tipo}` +
  (proveedor.tipo === "gmail" ? ` (${proveedor.usuario})` : ""));

const transporteGmail = proveedor.tipo === "gmail"
  ? nodemailer.createTransport({
    host: "smtp.gmail.com",
    port: 465,
    secure: true,
    auth: { user: proveedor.usuario, pass: proveedor.contrasenaApp },
  })
  : null;

/** Envía y, si falla, deja el motivo en los Logs de la función (la respuesta HTTP no se ve ahí). */
async function enviar(correo: Correo): Promise<void> {
  try {
    await enviarCon(correo);
    console.log(`Correo enviado por ${proveedor.tipo} a ${correo.para}: ${correo.asunto}`);
  } catch (e) {
    console.error(`No se pudo enviar por ${proveedor.tipo} a ${correo.para}: ${e instanceof Error ? e.message : e}`);
    throw e;
  }
}

async function enviarCon(correo: Correo): Promise<void> {
  switch (proveedor.tipo) {
    case "gmail": {
      // Gmail sólo permite enviar como la cuenta autenticada; el nombre visible sí se elige
      await transporteGmail!.sendMail({
        from: { name: NEGOCIO, address: proveedor.usuario },
        to: correo.para,
        subject: correo.asunto,
        html: correo.html,
        text: correo.texto,
      });
      return;
    }
    case "resend": {
      // onboarding@resend.dev sólo entrega a la cuenta dueña de Resend: para clientes reales
      // hay que verificar un dominio propio en Resend y definir CORREO_REMITENTE.
      const remitente = Deno.env.get("CORREO_REMITENTE") ?? "RepoSys <onboarding@resend.dev>";
      const resp = await fetch("https://api.resend.com/emails", {
        method: "POST",
        headers: { Authorization: `Bearer ${proveedor.apiKey}`, "Content-Type": "application/json" },
        body: JSON.stringify({
          from: remitente,
          to: [correo.para],
          subject: correo.asunto,
          html: correo.html,
          text: correo.texto,
        }),
      });
      if (!resp.ok) {
        throw new Error(`Resend respondió ${resp.status}: ${await resp.text()}`);
      }
      return;
    }
    default:
      throw new Error("No hay proveedor de correo: defina GMAIL_USUARIO y GMAIL_CONTRASENA_APP, o RESEND_API_KEY.");
  }
}

async function marcarNotificado(id: number, tipo: TipoAviso): Promise<void> {
  const columna = tipo === "recibido" ? "notificado_recibido_en" : "notificado_listo_en";
  await fetch(`${URL_BASE}/rest/v1/pedidos_en_linea?id=eq.${id}`, {
    method: "PATCH",
    headers: {
      apikey: CLAVE_SERVICIO,
      Authorization: `Bearer ${CLAVE_SERVICIO}`,
      "Content-Type": "application/json",
      Prefer: "return=minimal",
    },
    body: JSON.stringify({ [columna]: new Date().toISOString() }),
  });
}

Deno.serve((req) =>
  procesar(req, {
    secreto: Deno.env.get("WEBHOOK_SECRETO") ?? "",
    negocio: NEGOCIO,
    telefonoNegocio: Deno.env.get("NEGOCIO_TELEFONO") ?? "",
    enviar,
    marcarNotificado,
  })
);
