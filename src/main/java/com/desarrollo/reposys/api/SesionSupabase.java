package com.desarrollo.reposys.api;

/**
 * Una sola sesión de Supabase para toda la aplicación: el personal inicia sesión una vez
 * y el token se reutiliza (y renueva) en la sincronización de pedidos, el catálogo y Storage.
 */
public final class SesionSupabase {

    private static SupabaseApiClient cliente;

    private SesionSupabase() {
    }

    /** Se crea la primera vez que se usa; si falta configuración lanza SupabaseException. */
    public static synchronized SupabaseApiClient cliente() {
        if (cliente == null) {
            cliente = SupabaseApiClient.desdeConfiguracion();
        }
        return cliente;
    }
}
