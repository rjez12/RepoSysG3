package com.desarrollo.reposys.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/** Configuración externa de la aplicación, con variables de entorno prioritarias. */
public final class Config {

    private static final String ARCHIVO = "config.properties";
    private static class CargaPerezosa {
        private static final Properties PROPIEDADES = cargar();
    }

    private Config() {
    }

    public static String get(String clave) {
        return opcional(clave).orElse(null);
    }

    public static Optional<String> opcional(String clave) {
        String variable = switch (clave) {
            case "supabase.url" -> "REPOSYS_SUPABASE_URL";
            case "supabase.anon.key" -> "REPOSYS_SUPABASE_ANON_KEY";
            case "supabase.productos.bucket" -> "REPOSYS_SUPABASE_PRODUCTOS_BUCKET";
            case "supabase.access.token" -> "REPOSYS_SUPABASE_ACCESS_TOKEN";
            case "supabase.email" -> "REPOSYS_SUPABASE_EMAIL";
            case "supabase.password" -> "REPOSYS_SUPABASE_PASSWORD";
            case "sync.segundos" -> "REPOSYS_SYNC_SEGUNDOS";
            default -> null;
        };
        if (variable != null) {
            String valor = System.getenv(variable);
            if (valor != null && !valor.isBlank()) return Optional.of(valor);
        }
        return Optional.ofNullable(CargaPerezosa.PROPIEDADES.getProperty(clave));
    }

    public static boolean supabaseConfigurado() {
        return opcional("supabase.url").filter(Config::valorReal).isPresent()
                && opcional("supabase.anon.key").filter(Config::valorReal).isPresent();
    }

    /** Descarta vacíos y los valores de ejemplo copiados de config.example.properties. */
    private static boolean valorReal(String valor) {
        return !valor.isBlank() && !valor.contains("TU-PROYECTO") && !valor.contains("TU_CLAVE");
    }

    private static Properties cargar() {
        Properties propiedades = new Properties();
        Path ruta = Path.of(System.getProperty("user.dir"), ARCHIVO);
        if (Files.isRegularFile(ruta)) {
            try (InputStream lector = Files.newInputStream(ruta)) {
                propiedades.load(lector);
            } catch (IOException e) {
                // Un archivo ilegible no debe impedir que la aplicación arranque: se trabaja sin la nube.
                System.err.println("No se pudo leer " + ruta + ": " + e.getMessage());
            }
        }
        return propiedades;
    }
}
