package com.desarrollo.reposys.api;

import com.desarrollo.reposys.service.ReglaNegocioException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/** Storage con la sesión del personal, contra un servidor local que imita a Supabase. */
class SupabaseImagenesClientTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    private static final String TOKEN_PERSONAL = jwt("authenticated");

    @TempDir Path carpeta;
    private HttpServer servidor;
    private final List<String> peticiones = new CopyOnWriteArrayList<>();
    private volatile int respuesta = 200;

    @BeforeEach
    void iniciar() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/storage/v1/object/", ex -> {
            peticiones.add(ex.getRequestMethod() + " " + ex.getRequestURI().getPath()
                    + " | auth=" + ex.getRequestHeaders().getFirst("Authorization")
                    + " | apikey=" + ex.getRequestHeaders().getFirst("apikey")
                    + " | tipo=" + ex.getRequestHeaders().getFirst("Content-Type"));
            ex.getRequestBody().readAllBytes();
            byte[] cuerpo = "{}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(respuesta, cuerpo.length);
            ex.getResponseBody().write(cuerpo);
            ex.close();
        });
        servidor.start();
    }

    @AfterEach
    void detener() {
        servidor.stop(0);
    }

    private SupabaseImagenesClient cliente(Supplier<String> token) {
        return new SupabaseImagenesClient(() -> true,
                () -> "http://127.0.0.1:" + servidor.getAddress().getPort(),
                () -> "sb_publishable_prueba", token, () -> "productos");
    }

    @Test
    void subeConLaSesionDelPersonal() throws IOException {
        Path foto = Files.write(carpeta.resolve("foto.png"), PNG);

        String ruta = cliente(() -> TOKEN_PERSONAL).subir(7L, foto);

        assertTrue(ruta.matches("7/[0-9a-f-]+\\.png"), ruta);
        String peticion = peticiones.get(0);
        assertTrue(peticion.startsWith("POST /storage/v1/object/productos/" + ruta));
        assertTrue(peticion.contains("auth=Bearer " + TOKEN_PERSONAL), "Debe usar el token de la sesión");
        assertTrue(peticion.contains("apikey=sb_publishable_prueba"));
        assertTrue(peticion.contains("tipo=image/png"));
    }

    @Test
    void borraConLaSesionDelPersonal() {
        cliente(() -> TOKEN_PERSONAL).borrar("7/abc-123.png");
        assertTrue(peticiones.get(0).startsWith("DELETE /storage/v1/object/productos/7/abc-123.png"));
    }

    @Test
    void urlPublicaDelBucket() {
        String url = cliente(() -> TOKEN_PERSONAL).urlPublica("7/0f1e2d3c-aaaa-bbbb-cccc-1234567890ab.jpg");
        assertTrue(url.endsWith("/storage/v1/object/public/productos/7/0f1e2d3c-aaaa-bbbb-cccc-1234567890ab.jpg"));
        assertNull(cliente(() -> TOKEN_PERSONAL).urlPublica("../otro/archivo.png"), "Rutas raras no se publican");
    }

    @Test
    void siNoSePuedeIniciarSesionLoExplica() throws IOException {
        Path foto = Files.write(carpeta.resolve("foto.png"), PNG);
        ReglaNegocioException e = assertThrows(ReglaNegocioException.class, () -> cliente(() -> {
            throw new SupabaseException("Supabase rechazó el inicio de sesión del personal.", 400);
        }).subir(7L, foto));
        assertTrue(e.getMessage().contains("No se pudo iniciar sesión"));
        assertTrue(peticiones.isEmpty(), "No debe intentar subir sin sesión");
    }

    @Test
    void rechazaUnTokenQueNoEsDelPersonal() throws IOException {
        Path foto = Files.write(carpeta.resolve("foto.png"), PNG);
        assertThrows(ReglaNegocioException.class, () -> cliente(() -> jwt("anon")).subir(7L, foto));
        assertThrows(ReglaNegocioException.class, () -> cliente(() -> null).subir(7L, foto));
        assertTrue(peticiones.isEmpty());
    }

    @Test
    void bucketInexistenteDaUnMensajeClaro() throws IOException {
        respuesta = 400;
        Path foto = Files.write(carpeta.resolve("foto.png"), PNG);
        ReglaNegocioException e = assertThrows(ReglaNegocioException.class,
                () -> cliente(() -> TOKEN_PERSONAL).subir(7L, foto));
        assertTrue(e.getMessage().contains("bucket \"productos\""));
    }

    @Test
    void rechazaArchivosQueNoSonImagenes() throws IOException {
        Path texto = Files.writeString(carpeta.resolve("nota.png"), "no soy una imagen");
        assertThrows(ReglaNegocioException.class, () -> cliente(() -> TOKEN_PERSONAL).subir(7L, texto));
        assertTrue(peticiones.isEmpty());
    }

    /** JWT de prueba (sin firma válida): sólo importa el rol que lee el cliente. */
    private static String jwt(String rol) {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        return b64.encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString(("{\"role\":\"" + rol + "\"}").getBytes(StandardCharsets.UTF_8)) + ".firma";
    }
}
