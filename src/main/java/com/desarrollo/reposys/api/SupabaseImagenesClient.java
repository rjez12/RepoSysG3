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

public final class SupabaseImagenesClient {
    private static final int MAX_BYTES = 6 * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public String subir(Long productoId, Path archivo) {
        if (!Config.supabaseConfigurado()) throw new ReglaNegocioException("Configure Supabase para adjuntar imágenes.");
        try (InputStream entrada = Files.newInputStream(archivo)) {
            byte[] datos = entrada.readNBytes(MAX_BYTES + 1);
            if (datos.length > MAX_BYTES) throw new ReglaNegocioException("La imagen supera el máximo de 6 MB.");
            String extension = extensionImagen(datos);
            String ruta = productoId + "/" + UUID.randomUUID() + "." + extension;
            String prefijo = "/storage/v1/object/";
            var solicitud = autenticada(prefijo + bucket() + "/" + ruta)
                    .header("Content-Type", extension.equals("jpg") ? "image/jpeg" : "image/png")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(datos)).build();
            enviar(solicitud);
            return ruta;
        } catch (IOException error) {
            throw new IllegalStateException("No se pudo leer o subir la imagen.", error);
        }
    }

    public String urlPublica(String ruta) {
        return Config.supabaseConfigurado() && ruta != null && ruta.matches("[0-9]+/[0-9a-f-]+\\.(png|jpg)")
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
        String clave = Config.get("supabase.anon.key").strip();
        if (!clave.startsWith("sb_publishable_") && !rolJwt(clave).equals("anon")) {
            throw new ReglaNegocioException("Use una clave pública de Supabase.");
        }
        String token = Config.opcional("supabase.access.token").filter(s -> !s.isBlank()).orElse(null);
        if (token != null && !rolJwt(token.strip()).equals("authenticated")) {
            throw new ReglaNegocioException("Use el token de una sesión de Supabase Auth para cargar imágenes.");
        }
        if (token == null && clave.startsWith("eyJ")) token = clave;
        HttpRequest.Builder solicitud = HttpRequest.newBuilder(URI.create(base() + ruta))
                .timeout(Duration.ofSeconds(20)).header("apikey", clave);
        if (token != null) solicitud.header("Authorization", "Bearer " + token.strip());
        return solicitud;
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
                        + "). Revise el bucket, la sesión y los permisos de Storage.");
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("Operación interrumpida.", error);
        }
    }

    private static String base() {
        try {
            URI url = URI.create(Config.get("supabase.url").strip());
            if (!"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null || url.getUserInfo() != null
                    || url.getQuery() != null || url.getFragment() != null || !url.getPath().matches("/?")) {
                throw new IllegalArgumentException();
            }
            return url.toString().replaceFirst("/$", "");
        } catch (IllegalArgumentException error) {
            throw new ReglaNegocioException("Indique la URL HTTPS del proyecto Supabase.");
        }
    }

    private static String bucket() {
        String valor = Config.opcional("supabase.productos.bucket").orElse("productos").strip();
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
