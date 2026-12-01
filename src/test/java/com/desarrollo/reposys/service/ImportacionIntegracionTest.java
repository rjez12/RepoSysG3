package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.SupabaseApiClient;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.Cliente;
import com.desarrollo.reposys.model.Pedido;
import com.desarrollo.reposys.model.Producto;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Importación de punta a punta: PostgreSQL real (con las migraciones de Flyway) y un
 * servidor local que imita a Supabase. Sólo corre si se pide explícitamente, porque
 * escribe en la base indicada por REPOSYS_DB_URL. Úsese con una base de pruebas:
 *
 *   $env:REPOSYS_PRUEBAS_INTEGRACION="si"; .\mvnw.cmd test -Dtest=ImportacionIntegracionTest
 */
@EnabledIfEnvironmentVariable(named = "REPOSYS_PRUEBAS_INTEGRACION", matches = "si")
class ImportacionIntegracionTest {

    private static HttpServer supabaseFalso;
    private static final List<String> patches = new CopyOnWriteArrayList<>();
    private static volatile String baseVinculada;
    private static String codigoValido;
    private static String codigoRechazado;

    @BeforeAll
    static void preparar() throws IOException {
        String sufijo = Long.toString(System.nanoTime(), 36).toUpperCase();
        codigoValido = ("V" + sufijo + "0000000").substring(0, 8);
        codigoRechazado = ("R" + sufijo + "0000000").substring(0, 8);
        String producto = "Pastel prueba " + sufijo;
        String telefonoExistente = "8" + sufijo.substring(sufijo.length() - 6) + "1";

        JPAUtil.transaccionSinResultado(em -> {
            Producto p = new Producto();
            p.setNombre(producto);
            p.setPrecioVenta(new BigDecimal("750"));
            p.setMinutosPreparacion(30);
            p.setMinutosHorno(40);
            p.setUnidadesPorHorneada(1);
            em.persist(p);
            // Mismo teléfono que el pedido web pero escrito con guion: debe reconocerse
            em.persist(new Cliente("Cliente existente", telefonoExistente.substring(0, 4) + "-"
                    + telefonoExistente.substring(4)));
        });

        String entrega = OffsetDateTime.now().plusDays(3).withHour(16).withMinute(0).toString();
        String json = "[" + fila(1, codigoValido, "PASTEL PRUEBA " + sufijo.toLowerCase(), telefonoExistente, entrega)
                + "," + fila(2, codigoRechazado, "Producto que no existe", "88880000", entrega) + "]";

        supabaseFalso = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        supabaseFalso.createContext("/auth/v1/token", ex -> responder(ex, 200,
                "{\"access_token\":\"t\",\"expires_in\":3600}"));
        // Vínculo: vacío al principio; la importación lo reclama con el código de la base real
        supabaseFalso.createContext("/rest/v1/vinculo_base", ex -> {
            String cuerpo = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if ("POST".equals(ex.getRequestMethod())) {
                baseVinculada = cuerpo.replaceAll(".*\"base_id\":\"([^\"]+)\".*", "$1");
                responder(ex, 201, "");
            } else {
                responder(ex, 200, baseVinculada == null ? "[]" : "[{\"base_id\":\"" + baseVinculada + "\"}]");
            }
        });
        supabaseFalso.createContext("/rest/v1/pedidos_en_linea", ex -> {
            String cuerpo = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if ("GET".equals(ex.getRequestMethod())) {
                // Siempre devuelve ambos como RECIBIDOS: simula que el PATCH anterior "se perdió"
                responder(ex, 200, json);
            } else {
                patches.add(ex.getRequestURI().getRawQuery() + " " + cuerpo);
                responder(ex, 200, "[{\"id\":1}]");
            }
        });
        supabaseFalso.start();
    }

    @AfterAll
    static void cerrar() {
        if (supabaseFalso != null) {
            supabaseFalso.stop(0);
        }
    }

    @Test
    void importaRechazaYNoDuplicaAlReintentar() {
        ImportacionService importacion = new ImportacionService(new SupabaseApiClient(
                "http://127.0.0.1:" + supabaseFalso.getAddress().getPort(), "anon", "p@x.test", "x"));

        ImportacionService.Resultado primera = importacion.importarRecibidos();
        assertEquals(1, primera.importados().size(), "errores: " + primera.errores());
        assertEquals(1, primera.rechazados().size());
        assertTrue(primera.rechazados().get(0).motivo().contains("Producto que no existe"));
        assertEquals("Cliente existente", primera.importados().get(0).cliente(),
                "Debe reconocer al cliente por teléfono aunque esté escrito distinto");

        Long idLocal = primera.importados().get(0).pedidoLocalId();
        Pedido pedido = new PedidoService().buscarCompleto(idLocal);
        assertEquals(codigoValido, pedido.getCodigoWeb());
        assertEquals(0, new BigDecimal("1500").compareTo(pedido.getTotal()));
        assertTrue(patches.stream().anyMatch(p -> p.contains("\"pedido_local_id\":" + idLocal)));

        // Reintento con el mismo pedido aún RECIBIDO en la nube: no debe crear otro
        ImportacionService.Resultado segunda = importacion.importarRecibidos();
        assertTrue(segunda.importados().isEmpty(), "No debe importar dos veces el mismo código");
        long copias = JPAUtil.consulta(em -> em.createQuery(
                        "SELECT COUNT(p) FROM Pedido p WHERE p.codigoWeb = :c", Long.class)
                .setParameter("c", codigoValido).getSingleResult());
        assertEquals(1, copias);

        // El vínculo quedó con el código real de esta base (tabla instalacion, V5)
        String codigoLocal = JPAUtil.consulta(em -> em.createNativeQuery(
                "SELECT CAST(id AS TEXT) FROM {h-schema}instalacion").getSingleResult().toString());
        assertEquals(codigoLocal, baseVinculada);
    }

    @Test
    void otraBaseNoPuedeImportarNiPublicar() {
        String vinculoReal = baseVinculada;
        baseVinculada = "00000000-0000-4000-8000-000000000000"; // simula que la nube es de otra base
        try {
            SupabaseApiClient cliente = new SupabaseApiClient(
                    "http://127.0.0.1:" + supabaseFalso.getAddress().getPort(), "anon", "p@x.test", "x");
            int patchesAntes = patches.size();
            assertThrows(com.desarrollo.reposys.api.SupabaseException.class,
                    () -> new ImportacionService(cliente).importarRecibidos());
            assertThrows(com.desarrollo.reposys.api.SupabaseException.class,
                    () -> new CatalogoWebService(cliente).publicar());
            assertEquals(patchesAntes, patches.size(), "No debe tocar ningún pedido web");
        } finally {
            baseVinculada = vinculoReal;
        }
    }

    private static String fila(long id, String codigo, String producto, String telefono, String entrega) {
        return """
                {"id":%d,"codigo":"%s","nombre_cliente":"Cliente web","telefono":"%s","correo":null,
                 "producto":"%s","cantidad":2,"personalizacion":null,"fecha_entrega":"%s","notas":null,
                 "estado":"RECIBIDO","pedido_local_id":null,"creado_en":"%s"}"""
                .formatted(id, codigo, telefono, producto, entrega, OffsetDateTime.now());
    }

    private static void responder(HttpExchange ex, int codigo, String cuerpo) throws IOException {
        byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(codigo, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }
}
