package com.desarrollo.reposys.api;

import com.desarrollo.reposys.util.Config;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

/**
 * Cliente REST de Supabase para los pedidos que llegan desde la web (RA5).
 *
 * <ul>
 *   <li>Inicia sesión como el usuario del personal (Supabase Auth): con ese token la
 *       política RLS permite leer y actualizar pedidos_en_linea. La clave anon sola no puede.</li>
 *   <li>El token se reutiliza hasta un minuto antes de vencer y luego se pide otro.</li>
 *   <li>Las actualizaciones de estado son condicionales (filtran por el estado esperado),
 *       así dos equipos que importan a la vez no importan dos veces el mismo pedido.</li>
 * </ul>
 * Bloquea el hilo: desde la interfaz llamarlo con Tareas.enSegundoPlano.
 */
public class SupabaseApiClient {

    private static final Duration TIEMPO_MAXIMO = Duration.ofSeconds(15);
    private static final String TABLA = "/rest/v1/pedidos_en_linea";
    private static final String CATALOGO = "/rest/v1/catalogo_publico";

    private final String urlBase;
    private final String claveAnon;
    private final String correo;
    private final String contrasena;
    private final HttpClient http;
    private final ObjectMapper json;

    private String token;
    private Instant tokenVence = Instant.EPOCH;

    public SupabaseApiClient(String urlBase, String claveAnon, String correo, String contrasena) {
        this.urlBase = urlBase.endsWith("/") ? urlBase.substring(0, urlBase.length() - 1) : urlBase;
        this.claveAnon = claveAnon;
        this.correo = correo;
        this.contrasena = contrasena;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        this.json = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /** Cliente con las variables REPOSYS_SUPABASE_*; falla con un mensaje claro si falta alguna. */
    public static SupabaseApiClient desdeConfiguracion() {
        if (!Config.supabaseConfigurado()) {
            throw new SupabaseException("Supabase no está configurado. Defina REPOSYS_SUPABASE_URL y "
                    + "REPOSYS_SUPABASE_ANON_KEY en las variables de entorno.", -1);
        }
        String correo = Config.get("supabase.email");
        String contrasena = Config.get("supabase.password");
        if (correo == null || correo.isBlank() || contrasena == null || contrasena.isBlank()) {
            throw new SupabaseException("Faltan las credenciales del personal en Supabase. Defina "
                    + "REPOSYS_SUPABASE_EMAIL y REPOSYS_SUPABASE_PASSWORD en las variables de entorno.", -1);
        }
        return new SupabaseApiClient(Config.get("supabase.url"), Config.get("supabase.anon.key"), correo, contrasena);
    }

    // ------------------------------------------------------------------ Pedidos

    /** Pedidos en estado RECIBIDO, del más antiguo al más reciente. */
    public List<PedidoEnLinea> listarRecibidos() {
        HttpRequest req = autenticada(TABLA + "?estado=eq.RECIBIDO&order=creado_en.asc&select=*")
                .GET().build();
        return Arrays.asList(leer(enviar(req, 200), PedidoEnLinea[].class));
    }

    /**
     * Marca el pedido como importado sólo si sigue RECIBIDO.
     *
     * @return false si otro equipo ya lo había importado o rechazado
     */
    public boolean marcarImportado(long id, long pedidoLocalId) {
        ObjectNode cuerpo = json.createObjectNode()
                .put("estado", "IMPORTADO")
                .put("pedido_local_id", pedidoLocalId)
                .put("importado_en", OffsetDateTime.now().toString());
        return actualizarSiEstado(id, "RECIBIDO", cuerpo);
    }

    /** Rechaza un pedido que no se puede atender (producto inexistente, fecha inválida…). */
    public boolean marcarRechazado(long id, String motivo) {
        ObjectNode cuerpo = json.createObjectNode()
                .put("estado", "RECHAZADO")
                .put("motivo_rechazo", motivo);
        return actualizarSiEstado(id, "RECIBIDO", cuerpo);
    }

    /** Refleja en la web el estado del pedido local (CONFIRMADO, LISTO, ENTREGADO…). */
    public void actualizarEstado(long pedidoLocalId, String estado) {
        ObjectNode cuerpo = json.createObjectNode().put("estado", estado);
        HttpRequest req = autenticada(TABLA + "?pedido_local_id=eq." + pedidoLocalId)
                .header("Content-Type", "application/json")
                .header("Prefer", "return=minimal")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(cuerpo.toString()))
                .build();
        enviar(req, 204);
    }

    /**
     * Estado que la web muestra de cada pedido ya importado y todavía abierto,
     * como mapa número local → estado. Sirve para corregir diferencias.
     */
    public java.util.Map<Long, String> estadosWebAbiertos() {
        HttpRequest req = autenticada(TABLA + "?select=pedido_local_id,estado"
                + "&pedido_local_id=not.is.null&estado=not.in.(ENTREGADO,CANCELADO,RECHAZADO)")
                .GET().build();
        java.util.Map<Long, String> estados = new java.util.HashMap<>();
        for (JsonNode fila : leer(enviar(req, 200), JsonNode.class)) {
            estados.put(fila.path("pedido_local_id").asLong(), fila.path("estado").asText());
        }
        return estados;
    }

    // ------------------------------------------------------------------ Vínculo con la base

    /** Código de la base con la que está vinculado este proyecto, o vacío si aún no hay. */
    public java.util.Optional<String> baseVinculada() {
        HttpRequest req = autenticada("/rest/v1/vinculo_base?select=base_id").GET().build();
        JsonNode filas = leer(enviar(req, 200), JsonNode.class);
        return filas.size() == 0 ? java.util.Optional.empty()
                : java.util.Optional.of(filas.get(0).path("base_id").asText());
    }

    /**
     * Reclama el vínculo para esta base. Si otra la reclamó en el mismo instante
     * (conflicto 409), no falla: quien llama vuelve a leer y compara.
     */
    public void vincularBase(String baseId) {
        HttpRequest req = autenticada("/rest/v1/vinculo_base")
                .header("Content-Type", "application/json")
                .header("Prefer", "return=minimal")
                .POST(HttpRequest.BodyPublishers.ofString(
                        json.createObjectNode().put("base_id", baseId).toString()))
                .build();
        HttpResponse<String> resp = enviarSinValidar(req);
        if (resp.statusCode() != 409) {
            validar(resp, 201);
        }
    }

    // ------------------------------------------------------------------ Catálogo

    /**
     * Deja el catálogo web igual a la lista recibida: inserta o actualiza cada producto
     * (upsert por producto_id) y desactiva los que ya no están. No borra nada.
     */
    public void publicarCatalogo(List<ProductoPublico> productos) {
        if (!productos.isEmpty()) {
            String cuerpo;
            try {
                // Se envía activo=true explícito para reactivar un producto que vuelve a venderse
                cuerpo = json.writeValueAsString(productos.stream().map(p -> {
                    ObjectNode fila = json.valueToTree(p);
                    fila.put("activo", true);
                    return fila;
                }).toList());
            } catch (IOException e) {
                throw new SupabaseException("No se pudo preparar el catálogo para enviarlo.", e);
            }
            HttpRequest upsert = autenticada(CATALOGO + "?on_conflict=producto_id")
                    .header("Content-Type", "application/json")
                    .header("Prefer", "resolution=merge-duplicates,return=minimal")
                    .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
                    .build();
            enviar(upsert, 201);
        }
        String filtro = productos.isEmpty()
                ? "?activo=eq.true"
                : "?activo=eq.true&producto_id=not.in.(" + productos.stream()
                        .map(p -> String.valueOf(p.productoId())).reduce((a, b) -> a + "," + b).orElse("") + ")";
        HttpRequest desactivar = autenticada(CATALOGO + filtro)
                .header("Content-Type", "application/json")
                .header("Prefer", "return=minimal")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"activo\":false}"))
                .build();
        enviar(desactivar, 204);
    }

    private boolean actualizarSiEstado(long id, String estadoEsperado, ObjectNode cuerpo) {
        HttpRequest req = autenticada(TABLA + "?id=eq." + id + "&estado=eq." + codificar(estadoEsperado))
                .header("Content-Type", "application/json")
                .header("Prefer", "return=representation")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(cuerpo.toString()))
                .build();
        // Si el filtro no encontró la fila (ya no estaba en ese estado), Supabase devuelve []
        return leer(enviar(req, 200), JsonNode.class).size() > 0;
    }

    // ------------------------------------------------------------------ Autenticación

    private synchronized String token() {
        if (token == null || Instant.now().isAfter(tokenVence.minusSeconds(60))) {
            ObjectNode cuerpo = json.createObjectNode().put("email", correo).put("password", contrasena);
            HttpRequest req = HttpRequest.newBuilder(URI.create(urlBase + "/auth/v1/token?grant_type=password"))
                    .timeout(TIEMPO_MAXIMO)
                    .header("apikey", claveAnon)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString()))
                    .build();
            HttpResponse<String> resp = enviarSinValidar(req);
            if (resp.statusCode() == 400 || resp.statusCode() == 401) {
                throw new SupabaseException("Supabase rechazó el inicio de sesión del personal. "
                        + "Revise REPOSYS_SUPABASE_EMAIL y REPOSYS_SUPABASE_PASSWORD.", resp.statusCode());
            }
            validar(resp, 200);
            JsonNode sesion = leer(resp.body(), JsonNode.class);
            token = sesion.path("access_token").asText(null);
            if (token == null) {
                throw new SupabaseException("Supabase no devolvió un token de acceso.", resp.statusCode());
            }
            tokenVence = Instant.now().plusSeconds(sesion.path("expires_in").asLong(3600));
        }
        return token;
    }

    /** Olvida el token (por ejemplo, si Supabase lo rechazó por vencido). */
    private synchronized void invalidarToken() {
        token = null;
    }

    // ------------------------------------------------------------------ HTTP

    private HttpRequest.Builder autenticada(String ruta) {
        return HttpRequest.newBuilder(URI.create(urlBase + ruta))
                .timeout(TIEMPO_MAXIMO)
                .header("apikey", claveAnon)
                .header("Authorization", "Bearer " + token())
                .header("Accept", "application/json");
    }

    private String enviar(HttpRequest req, int esperado) {
        HttpResponse<String> resp = enviarSinValidar(req);
        if (resp.statusCode() == 401) {
            invalidarToken(); // el próximo intento vuelve a iniciar sesión
        }
        validar(resp, esperado);
        return resp.body();
    }

    private HttpResponse<String> enviarSinValidar(HttpRequest req) {
        try {
            return http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SupabaseException("Se interrumpió la comunicación con Supabase.", e);
        } catch (IOException e) {
            throw new SupabaseException("No hay conexión con Supabase: " + e.getMessage(), e);
        }
    }

    private void validar(HttpResponse<String> resp, int esperado) {
        int codigo = resp.statusCode();
        // 200, 201 y 204 son éxito según lo que Supabase decida devolver
        if (codigo == esperado || (esperado >= 200 && esperado < 300 && codigo >= 200 && codigo < 300)) {
            return;
        }
        String detalle = resp.body() == null ? "" : resp.body();
        try {
            JsonNode error = json.readTree(detalle);
            detalle = error.path("message").asText(error.path("msg").asText(detalle));
        } catch (IOException ignorada) {
            // el cuerpo no es JSON: se muestra tal cual
        }
        throw new SupabaseException("Supabase respondió " + codigo + ": " + detalle, codigo);
    }

    private <T> T leer(String cuerpo, Class<T> tipo) {
        try {
            return json.readValue(cuerpo, tipo);
        } catch (IOException e) {
            throw new SupabaseException("Respuesta de Supabase con formato inesperado.", e);
        }
    }

    private static String codificar(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }
}
