// Pruebas de la lógica de las Edge Functions. Ejecutar con Node 22.6+ (TypeScript nativo):
//   node --test supabase/functions/pruebas/funciones.test.ts
import { test } from "node:test";
import assert from "node:assert/strict";
import { responder } from "../consultar-estado/logica.ts";
import { armarCorreo, type Correo, debeNotificar, elegirProveedor, type EventoWebhook, type FilaPedido, procesar,
  tipoDeAviso, type TipoAviso } from "../notificar-listo/logica.ts";

test("elige Gmail si están sus secretos, si no Resend, si no ninguno", () => {
  const env = (valores: Record<string, string>) => (n: string) => valores[n];
  assert.deepEqual(
    elegirProveedor(env({ GMAIL_USUARIO: " tienda@gmail.com ", GMAIL_CONTRASENA_APP: "abcd efgh ijkl mnop", RESEND_API_KEY: "re_x" })),
    { tipo: "gmail", usuario: "tienda@gmail.com", contrasenaApp: "abcdefghijklmnop" },
    "Gmail tiene prioridad y la contraseña de aplicación se acepta con espacios");
  assert.deepEqual(elegirProveedor(env({ GMAIL_USUARIO: "tienda@gmail.com", RESEND_API_KEY: "re_x" })),
    { tipo: "resend", apiKey: "re_x" }, "Gmail incompleto: se usa Resend");
  assert.deepEqual(elegirProveedor(env({})), { tipo: "ninguno" });
});

// ------------------------------------------------------------------ consultar-estado

const FILA = {
  estado: "LISTO", producto: "Tarta de fresa", cantidad: 2,
  fecha_entrega: "2026-12-04T16:00:00+00:00", motivo_rechazo: null,
};

test("consultar-estado devuelve sólo datos públicos", async () => {
  const resp = await responder(new Request("https://x/consultar-estado?codigo=ab12cd34"),
    async (c) => (c === "AB12CD34" ? { ...FILA, telefono: "8888", nombre_cliente: "Ana" } as never : null));
  assert.equal(resp.status, 200);
  const cuerpo = await resp.json();
  assert.equal(cuerpo.estado, "LISTO");
  assert.equal(cuerpo.producto, "Tarta de fresa");
  assert.equal(cuerpo.telefono, undefined, "Nunca debe exponer el teléfono");
  assert.equal(cuerpo.nombre_cliente, undefined, "Nunca debe exponer el nombre");
  assert.equal(resp.headers.get("Access-Control-Allow-Origin"), "*");
});

test("consultar-estado responde 404 con encontrado=false si no existe", async () => {
  const resp = await responder(new Request("https://x/?codigo=ZZZZZZZZ"), async () => null);
  assert.equal(resp.status, 404);
  assert.deepEqual(await resp.json(), { encontrado: false });
});

test("consultar-estado rechaza códigos mal formados sin consultar la base", async () => {
  let consulto = false;
  for (const codigo of ["", "ABC", "AB12CD34X", "AB-2CD34", "' OR 1=1"]) {
    const resp = await responder(new Request("https://x/?codigo=" + encodeURIComponent(codigo)),
      async () => { consulto = true; return null; });
    assert.equal(resp.status, 400, codigo);
  }
  assert.equal(consulto, false);
});

test("consultar-estado sólo muestra el motivo si el pedido fue rechazado", async () => {
  const listo = await responder(new Request("https://x/?codigo=AB12CD34"),
    async () => ({ ...FILA, motivo_rechazo: "texto interno" }));
  assert.equal((await listo.json()).motivo_rechazo, null);
  const rechazado = await responder(new Request("https://x/?codigo=AB12CD34"),
    async () => ({ ...FILA, estado: "RECHAZADO", motivo_rechazo: "Producto agotado" }));
  assert.equal((await rechazado.json()).motivo_rechazo, "Producto agotado");
});

test("consultar-estado responde al preflight CORS y a errores de la base", async () => {
  const pre = await responder(new Request("https://x/", { method: "OPTIONS" }), async () => null);
  assert.equal(pre.status, 204);
  const caida = await responder(new Request("https://x/?codigo=AB12CD34"),
    async () => { throw new Error("sin conexión"); });
  assert.equal(caida.status, 502);
});

// ------------------------------------------------------------------ notificar-listo

function pedido(cambios: Partial<FilaPedido> = {}): FilaPedido {
  return {
    id: 9, codigo: "AB12CD34", nombre_cliente: "Ana López", correo: "ana@correo.com",
    producto: "Tarta de fresa", cantidad: 2, fecha_entrega: "2026-12-04T16:00:00+00:00",
    estado: "LISTO", notificado_listo_en: null, ...cambios,
  };
}

function evento(nuevo: Partial<FilaPedido>, anterior: Partial<FilaPedido> = { estado: "EN_PRODUCCION" }): EventoWebhook {
  return { type: "UPDATE", table: "pedidos_en_linea", record: pedido(nuevo), old_record: pedido(anterior) };
}

test("notifica sólo cuando el pedido PASA a LISTO, con correo y sin aviso previo", () => {
  assert.equal(debeNotificar(evento({})), true);
  assert.equal(debeNotificar(evento({}, { estado: "LISTO" })), false, "ya estaba LISTO");
  assert.equal(debeNotificar(evento({ estado: "CONFIRMADO" })), false);
  assert.equal(debeNotificar(evento({ correo: null })), false, "sin correo");
  assert.equal(debeNotificar(evento({ notificado_listo_en: "2026-12-01T10:00:00Z" })), false, "ya avisado");
  assert.equal(debeNotificar({ ...evento({}), type: "INSERT" }), false);
});

test("el correo usa la hora de Managua y escapa el HTML", () => {
  const c = armarCorreo(pedido({ nombre_cliente: "<b>Ana</b> López", producto: "Tarta <script>" }),
    "Repostería X", "2222-0000");
  assert.equal(c.para, "ana@correo.com");
  assert.match(c.asunto, /AB12CD34/);
  assert.match(c.texto, /10:00/, "16:00 UTC son las 10:00 en Managua");
  assert.match(c.texto, /2222-0000/);
  assert.ok(!c.html.includes("<script>"), "No debe inyectar HTML del cliente");
  assert.ok(c.html.includes("&lt;script&gt;"));
});

function peticion(cuerpo: unknown, secreto = "s3cr3t"): Request {
  return new Request("https://x/notificar-listo", {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-reposys-secreto": secreto },
    body: JSON.stringify(cuerpo),
  });
}

function dependencias(enviados: Correo[], marcados: number[], falla = false, tipos: TipoAviso[] = []) {
  return {
    secreto: "s3cr3t", negocio: "Repostería X", telefonoNegocio: "",
    enviar: async (c: Correo) => { if (falla) throw new Error("Resend caído"); enviados.push(c); },
    marcarNotificado: async (id: number, tipo: TipoAviso) => { marcados.push(id); tipos.push(tipo); },
  };
}

function insercion(cambios: Partial<FilaPedido> = {}): EventoWebhook {
  return { type: "INSERT", table: "pedidos_en_linea",
    record: pedido({ estado: "RECIBIDO", ...cambios }), old_record: null };
}

test("al insertar un pedido con correo corresponde el aviso de recibido", () => {
  assert.equal(tipoDeAviso(insercion()), "recibido");
  assert.equal(tipoDeAviso(insercion({ correo: null })), null, "sin correo no hay aviso");
  assert.equal(tipoDeAviso(insercion({ notificado_recibido_en: "2026-12-01T10:00:00Z" })), null);
  assert.equal(tipoDeAviso(evento({})), "listo");
  assert.equal(tipoDeAviso(evento({ estado: "CONFIRMADO" })), null);
});

test("el correo de recibido incluye código, detalle y personalización escapada", () => {
  const c = armarCorreo(pedido({ estado: "RECIBIDO", personalizacion: "Feliz <b>día</b>" }),
    "Repostería X", "2222-0000", "recibido");
  assert.match(c.asunto, /Recibimos su pedido AB12CD34/);
  assert.match(c.texto, /2 × Tarta de fresa/);
  assert.match(c.texto, /Feliz <b>día<\/b>/, "el texto plano conserva lo escrito");
  assert.ok(c.html.includes("Feliz &lt;b&gt;día&lt;/b&gt;"), "el HTML lo escapa");
  assert.match(c.texto, /10:00/);
});

test("procesar un INSERT envía el aviso de recibido y marca esa columna", async () => {
  const enviados: Correo[] = [], marcados: number[] = [], tipos: TipoAviso[] = [];
  const resp = await procesar(peticion(insercion()), dependencias(enviados, marcados, false, tipos));
  assert.equal(resp.status, 200);
  assert.equal((await resp.json()).aviso, "recibido");
  assert.match(enviados[0].asunto, /Recibimos/);
  assert.deepEqual(tipos, ["recibido"]);
});

test("procesar envía el correo y marca el pedido como notificado", async () => {
  const enviados: Correo[] = [], marcados: number[] = [];
  const resp = await procesar(peticion(evento({})), dependencias(enviados, marcados));
  assert.equal(resp.status, 200);
  assert.equal(enviados.length, 1);
  assert.deepEqual(marcados, [9]);
});

test("procesar rechaza llamadas sin el secreto del webhook", async () => {
  const enviados: Correo[] = [], marcados: number[] = [];
  const resp = await procesar(peticion(evento({}), "otro"), dependencias(enviados, marcados));
  assert.equal(resp.status, 401);
  assert.equal(enviados.length, 0);
});

test("si Resend falla no se marca como notificado (se puede reintentar)", async () => {
  const enviados: Correo[] = [], marcados: number[] = [];
  const resp = await procesar(peticion(evento({})), dependencias(enviados, marcados, true));
  assert.equal(resp.status, 500);
  assert.deepEqual(marcados, []);
});

test("un cambio que no requiere aviso responde 200 sin enviar", async () => {
  const enviados: Correo[] = [], marcados: number[] = [];
  const resp = await procesar(peticion(evento({ estado: "CONFIRMADO" })), dependencias(enviados, marcados));
  assert.equal(resp.status, 200);
  assert.deepEqual(await resp.json(), { enviado: false });
  assert.equal(enviados.length, 0);
});
