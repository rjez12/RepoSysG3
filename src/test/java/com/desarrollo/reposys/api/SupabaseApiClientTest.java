package com.desarrollo.reposys.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Prueba el cliente contra un servidor HTTP local que imita a Supabase
 * (Auth + PostgREST), sin internet ni credenciales reales.
 */
class SupabaseApiClientTest {

    private static final String CLAVE = "clave-anon-de-prueba";
    private static final String TOKEN = "token-de-prueba";

    private HttpServer servidor;
    private SupabaseApiClient cliente;
    private final AtomicInteger inicios = new AtomicInteger();
    private final List<String> peticiones = new CopyOnWriteArrayList<>();
    private final Map<String, String> respuestaPatch = new ConcurrentHashMap<>();

    @BeforeEach
    void iniciarServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/auth/v1/token", ex -> {
            inicios.incrementAndGet();
            String cuerpo = leer(ex);
            if (!CLAVE.equals(ex.getRequestHeaders().getFirst("apikey"))) {
                responder(ex, 401, "{\"message\":\"Invalid API key\"}");
            } else if (cuerpo.contains("\"password\":\"correcta\"")) {
                responder(ex, 200, "{\"access_token\":\"" + TOKEN + "\",\"expires_in\":3600}");
            } else {
                responder(ex, 400, "{\"error\":\"invalid_grant\",\"msg\":\"Invalid login credentials\"}");
            }
        });
        servidor.createContext("/rest/v1/pedidos_en_linea", ex -> {
            peticiones.add(ex.getRequestMethod() + " " + ex.getRequestURI().getRawQuery() + " " + leer(ex));
            if (!("Bearer " + TOKEN).equals(ex.getRequestHeaders().getFirst("Authorization"))) {
                responder(ex, 401, "{\"message\":\"JWT expired\"}");
                return;
            }
            switch (ex.getRequestMethod()) {
                case "GET" -> responder(ex, 200, """
                        [{"id":5,"codigo":"AB12CD34","nombre_cliente":"Ana López","telefono":"8888-1234",
                          "correo":"ana@correo.com","producto":"Pastel de chocolate","cantidad":2,
                          "personalizacion":"Feliz cumpleaños","fecha_entrega":"2026-12-05T16:30:00+00:00",
                          "notas":null,"estado":"RECIBIDO","pedido_local_id":null,
                          "creado_en":"2026-12-01T10:00:00.123456+00:00","campo_nuevo":"se ignora"}]""");
                case "PATCH" -> {
                    String r = respuestaPatch.getOrDefault("cuerpo", "[]");
                    responder(ex, ex.getRequestHeaders().getFirst("Prefer").contains("minimal") ? 204 : 200, r);
                }
                default -> responder(ex, 405, "{}");
            }
        });
        servidor.createContext("/rest/v1/catalogo_publico", ex -> {
            peticiones.add(ex.getRequestMethod() + " " + ex.getRequestURI().getRawQuery() + " " + leer(ex)
                    + " | " + ex.getRequestHeaders().getFirst("Prefer"));
            responder(ex, "POST".equals(ex.getRequestMethod()) ? 201 : 204, "");
        });
        servidor.start();
        cliente = clienteCon("correcta");
    }

    @AfterEach
    void detenerServidor() {
        servidor.stop(0);
    }

    @Test
    void listaRecibidosConvirtiendoElJson() {
        List<PedidoEnLinea> pedidos = cliente.listarRecibidos();

        assertEquals(1, pedidos.size());
        PedidoEnLinea p = pedidos.get(0);
        assertEquals("AB12CD34", p.codigo());
        assertEquals("Ana López", p.nombreCliente());
        assertEquals(2, p.cantidad());
        assertEquals(16, p.fechaEntrega().getHour());
        assertNull(p.pedidoLocalId());
        assertTrue(peticiones.get(0).contains("estado=eq.RECIBIDO"));
        assertTrue(peticiones.get(0).contains("order=creado_en.asc"));
    }

    @Test
    void reutilizaElTokenEntrePeticiones() {
        cliente.listarRecibidos();
        cliente.listarRecibidos();
        assertEquals(1, inicios.get(), "Debe iniciar sesión una sola vez mientras el token esté vigente");
    }

    @Test
    void marcarImportadoSoloSiSigueRecibido() {
        respuestaPatch.put("cuerpo", "[{\"id\":5,\"estado\":\"IMPORTADO\"}]");
        assertTrue(cliente.marcarImportado(5, 42));
        String patch = peticiones.get(peticiones.size() - 1);
        assertTrue(patch.contains("id=eq.5"));
        assertTrue(patch.contains("estado=eq.RECIBIDO"), "La actualización debe ser condicional");
        assertTrue(patch.contains("\"pedido_local_id\":42"));

        respuestaPatch.put("cuerpo", "[]"); // otro equipo ya lo importó
        assertFalse(cliente.marcarImportado(5, 43));
    }

    @Test
    void rechazoEnviaElMotivo() {
        respuestaPatch.put("cuerpo", "[{\"id\":5}]");
        assertTrue(cliente.marcarRechazado(5, "Producto no disponible"));
        assertTrue(peticiones.get(peticiones.size() - 1).contains("\"motivo_rechazo\":\"Producto no disponible\""));
    }

    @Test
    void actualizarEstadoUsaElNumeroLocal() {
        cliente.actualizarEstado(42, "LISTO");
        String patch = peticiones.get(peticiones.size() - 1);
        assertTrue(patch.contains("pedido_local_id=eq.42"));
        assertTrue(patch.contains("\"estado\":\"LISTO\""));
    }

    @Test
    void publicarCatalogoHaceUpsertYDesactivaLosRetirados() {
        cliente.publicarCatalogo(List.of(
                new ProductoPublico(3, "Queque de chocolate", null, new java.math.BigDecimal("560.00")),
                new ProductoPublico(7, "Brownies", "Caja de 6", new java.math.BigDecimal("390.00"))));

        String upsert = peticiones.get(0);
        assertTrue(upsert.startsWith("POST on_conflict=producto_id"));
        assertTrue(upsert.contains("\"producto_id\":3"));
        assertTrue(upsert.contains("\"activo\":true"));
        assertTrue(upsert.contains("resolution=merge-duplicates"));
        assertFalse(upsert.contains("costo"), "Nunca se publican costos");

        String desactivar = peticiones.get(1);
        assertTrue(desactivar.startsWith("PATCH"));
        assertTrue(desactivar.contains("producto_id=not.in.(3,7)"));
        assertTrue(desactivar.contains("\"activo\":false"));
    }

    @Test
    void catalogoVacioDesactivaTodo() {
        cliente.publicarCatalogo(List.of());
        assertEquals(1, peticiones.size(), "Sin productos no se hace upsert");
        assertTrue(peticiones.get(0).startsWith("PATCH activo=eq.true "));
    }

    @Test
    void credencialesIncorrectasDanUnMensajeClaro() {
        SupabaseException e = assertThrows(SupabaseException.class,
                () -> clienteCon("equivocada").listarRecibidos());
        assertTrue(e.getMessage().contains("REPOSYS_SUPABASE_EMAIL"));
    }

    @Test
    void sinConexionLanzaSupabaseException() {
        servidor.stop(0);
        SupabaseException e = assertThrows(SupabaseException.class, () -> cliente.listarRecibidos());
        assertEquals(-1, e.getCodigoHttp());
    }

    private SupabaseApiClient clienteCon(String contrasena) {
        return new SupabaseApiClient("http://127.0.0.1:" + servidor.getAddress().getPort() + "/",
                CLAVE, "personal@reposys.test", contrasena);
    }

    private static String leer(HttpExchange ex) throws IOException {
        return new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void responder(HttpExchange ex, int codigo, String cuerpo) throws IOException {
        byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        if (codigo == 204) {
            ex.sendResponseHeaders(204, -1);
        } else {
            ex.sendResponseHeaders(codigo, bytes.length);
            ex.getResponseBody().write(bytes);
        }
        ex.close();
    }
}
