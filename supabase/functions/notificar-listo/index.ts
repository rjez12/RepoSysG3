// El webhook envía los avisos de pedido recibido y listo.
import nodemailer from "npm:nodemailer@6.9.16";
import { type Correo, elegirProveedor, procesar, type TipoAviso } from "./logica.ts";

const URL_BASE = Deno.env.get("SUPABASE_URL")!;
const CLAVE_SERVICIO = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const NEGOCIO = Deno.env.get("NEGOCIO_NOMBRE") ?? "RepoSys Repostería";
const proveedor = elegirProveedor((n) => Deno.env.get(n));

// Gmail usa SMTP sobre TLS en el puerto 465.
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

/** Registra los errores del proveedor en los logs. */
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
      // Resend requiere un dominio verificado para enviar a clientes.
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
