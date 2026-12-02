package com.desarrollo.reposys.api;

import com.desarrollo.reposys.service.ReglaNegocioException;
import com.desarrollo.reposys.util.Config;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Imágenes de productos en Supabase Storage (bucket "productos", lectura pública).
 *
 * <p>Para subir o borrar usa la sesión del personal ({@link SesionSupabase}), la misma que
 * sincroniza los pedidos web: el token se renueva solo. Si alguien definió
 * REPOSYS_SUPABASE_ACCESS_TOKEN, se respeta ese token en su lugar.</p>
 */
public final class SupabaseImagenesClient {
    private static final int MAX_BYTES = 6 * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private final Supplier<Boolean> configurado;
    private final Supplier<String> urlBase;
    private final Supplier<String> claveAnon;
    private final Supplier<String> tokenPersonal;
    private final Supplier<String> nombreBucket;

    /** Cliente real: toma la configuración del entorno y la sesión compartida del personal. */
    public SupabaseImagenesClient() {
        this(Config::supabaseConfigurado,
                () -> Config.get("supabase.url"),
                () -> Config.get("supabase.anon.key"),
                SupabaseImagenesClient::tokenDelEntornoOSesion,
                () -> Config.opcional("supabase.productos.bucket").orElse("productos"));
    }

    /** Para pruebas: todo inyectado, sin variables de entorno ni red real. */
    SupabaseImagenesClient(Supplier<Boolean> configurado, Supplier<String> urlBase, Supplier<String> claveAnon,
                           Supplier<String> tokenPersonal, Supplier<String> nombreBucket) {
        this.configurado = configurado;
        this.urlBase = urlBase;
        this.claveAnon = claveAnon;
        this.tokenPersonal = tokenPersonal;
        this.nombreBucket = nombreBucket;
    }

    public String subir(Long productoId, Path archivo) {
        if (!configurado.get()) throw new ReglaNegocioException("Configure Supabase para adjuntar imágenes.");
        try (InputStream entrada = Files.newInputStream(archivo)) {
            byte[] datos = entrada.readNBytes(MAX_BYTES + 1);
            if (datos.length > MAX_BYTES) throw new ReglaNegocioException("La imagen supera el máximo de 6 MB.");
            String extension = extensionImagen(datos);
            String ruta = productoId + "/" + UUID.randomUUID() + "." + extension;
            var solicitud = autenticada("/storage/v1/object/" + bucket() + "/" + ruta)
                    .header("Content-Type", extension.equals("jpg") ? "image/jpeg" : "image/png")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(datos)).build();
            enviar(solicitud);
            return ruta;
        } catch (IOException error) {
            throw new IllegalStateException("No se pudo leer o subir la imagen.", error);
        }
    }

    public String urlPublica(String ruta) {
        return configurado.get() && ruta != null && ruta.matches("[0-9]+/[0-9a-f-]+\\.(png|jpg)")
                ? base() + "/storage/v1/object/public/" + bucket() + "/" + ruta : null;
    }

    public void borrar(String ruta) {
        try {
            enviar(autenticada("/storage/v1/object/" + bucket() + "/" + ruta).DELETE().build());
        } catch (IOException error) {
            throw new IllegalStateException("No se pudo retirar la imagen de Supabase.", error);
        }
    }

    private HttpRequest.Builder autenticada(String ruta) {
        String clave = claveAnon.get().strip();
        if (!clave.startsWith("sb_publishable_") && !rolJwt(clave).equals("anon")) {
            throw new ReglaNegocioException("Use una clave pública de Supabase.");
        }
        String token;
        try {
            token = tokenPersonal.get();
        } catch (SupabaseException error) {
            throw new ReglaNegocioException("No se pudo iniciar sesión en Supabase para subir la imagen: "
                    + error.getMessage());
        }
        if (token == null || token.isBlank() || !rolJwt(token.strip()).equals("authenticated")) {
            throw new ReglaNegocioException("Se necesita la sesión del personal de Supabase para subir imágenes. "
                    + "Revise REPOSYS_SUPABASE_EMAIL y REPOSYS_SUPABASE_PASSWORD.");
        }
        return HttpRequest.newBuilder(URI.create(base() + ruta))
                .timeout(Duration.ofSeconds(20))
                .header("apikey", clave)
                .header("Authorization", "Bearer " + token.strip());
    }

    /** Un token fijo del entorno tiene prioridad (compatibilidad); si no, la sesión del personal. */
    private static String tokenDelEntornoOSesion() {
        return Config.opcional("supabase.access.token").filter(s -> !s.isBlank())
                .orElseGet(() -> SesionSupabase.cliente().tokenDeSesion());
    }

    private static String rolJwt(String token) {
        String[] partes = token.split("\\.");
        if (partes.length != 3) return "";
        try {
            return JSON.readTree(Base64.getUrlDecoder().decode(partes[1])).path("role").asText();
        } catch (IOException | IllegalArgumentException error) {
            return "";
        }
    }

    private void enviar(HttpRequest solicitud) throws IOException {
        try {
            int estado = http.send(solicitud, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (estado < 200 || estado >= 300) {
                throw new ReglaNegocioException("Supabase rechazó la operación (HTTP " + estado
                        + "). Revise que exista el bucket \"" + bucket() + "\" y sus permisos de Storage.");
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("Operación interrumpida.", error);
        }
    }

    private String base() {
        try {
            URI url = URI.create(urlBase.get().strip());
            if (url.getHost() == null || url.getUserInfo() != null || url.getQuery() != null
                    || url.getFragment() != null || !url.getPath().matches("/?")
                    || !("https".equalsIgnoreCase(url.getScheme()) || esLocal(url))) {
                throw new IllegalArgumentException();
            }
            return url.toString().replaceFirst("/$", "");
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new ReglaNegocioException("Indique la URL HTTPS del proyecto Supabase.");
        }
    }

    /** Sólo para pruebas automáticas contra un servidor local. */
    private static boolean esLocal(URI url) {
        return "http".equalsIgnoreCase(url.getScheme()) && "127.0.0.1".equals(url.getHost());
    }

    private String bucket() {
        String valor = nombreBucket.get().strip();
        if (!valor.matches("[A-Za-z0-9_-]+")) throw new ReglaNegocioException("Nombre de bucket Supabase inválido.");
        return valor;
    }

    private static String extensionImagen(byte[] datos) {
        if (datos.length >= 8) {
            String firma = java.util.HexFormat.of().formatHex(datos, 0, 8);
            if (firma.equals("89504e470d0a1a0a")) return "png";
            if (firma.startsWith("ffd8ff")) return "jpg";
        }
        throw new ReglaNegocioException("Seleccione una imagen PNG o JPEG válida.");
    }
}
