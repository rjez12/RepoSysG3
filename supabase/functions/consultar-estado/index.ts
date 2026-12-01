// Consulta pública por código. Devuelve solo datos del pedido.
import { type EstadoPublico, responder } from "./logica.ts";

const URL_BASE = Deno.env.get("SUPABASE_URL")!;
const CLAVE_SERVICIO = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;

async function buscarPorCodigo(codigo: string): Promise<EstadoPublico | null> {
  const resp = await fetch(
    `${URL_BASE}/rest/v1/pedidos_en_linea?codigo=eq.${codigo}` +
      "&select=estado,producto,cantidad,fecha_entrega,motivo_rechazo&limit=1",
    { headers: { apikey: CLAVE_SERVICIO, Authorization: `Bearer ${CLAVE_SERVICIO}` } },
  );
  if (!resp.ok) {
    throw new Error(`PostgREST respondió ${resp.status}`);
  }
  const filas: EstadoPublico[] = await resp.json();
  return filas[0] ?? null;
}

Deno.serve((req) => responder(req, buscarPorCodigo));
