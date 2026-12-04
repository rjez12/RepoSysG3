// Lógica de la Edge Function consultar-estado, sin dependencias de Deno
// (así se prueba con Node: node --test supabase/functions/pruebas/funciones.test.ts).

/** Lo único que el público puede ver de un pedido: nada de nombre, teléfono ni correo. */
export interface EstadoPublico {
  estado: string;
  producto: string;
  cantidad: number;
  fecha_entrega: string;
  motivo_rechazo: string | null;
}

export type BuscarPorCodigo = (codigo: string) => Promise<EstadoPublico | null>;

const CODIGO = /^[A-Z0-9]{8}$/;

export const CORS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
};

function json(estado: number, cuerpo: unknown): Response {
  return new Response(JSON.stringify(cuerpo), {
    status: estado,
    headers: { ...CORS, "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" },
  });
}

/**
 * GET ?codigo=AB12CD34 → 200 con el estado público, 404 si no existe,
 * 400 si el código no tiene el formato correcto.
 */
export async function responder(req: Request, buscar: BuscarPorCodigo): Promise<Response> {
  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: CORS });
  }
  if (req.method !== "GET") {
    return json(405, { error: "Use GET." });
  }
  const codigo = (new URL(req.url).searchParams.get("codigo") ?? "").trim().toUpperCase();
  if (!CODIGO.test(codigo)) {
    return json(400, { error: "El código debe tener 8 letras o números." });
  }
  try {
    const fila = await buscar(codigo);
    if (!fila) {
      return json(404, { encontrado: false });
    }
    return json(200, {
      encontrado: true,
      estado: fila.estado,
      producto: fila.producto,
      cantidad: fila.cantidad,
      fecha_entrega: fila.fecha_entrega,
      motivo_rechazo: fila.estado === "RECHAZADO" ? fila.motivo_rechazo : null,
    });
  } catch (_e) {
    return json(502, { error: "No se pudo consultar el pedido en este momento." });
  }
}
