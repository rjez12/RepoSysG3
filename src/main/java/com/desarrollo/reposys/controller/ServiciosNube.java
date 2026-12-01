package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.api.SupabaseApiClient;
import com.desarrollo.reposys.service.ImportacionService;

/**
 * Una sola instancia de la integración con Supabase para toda la aplicación:
 * así el token de sesión se reutiliza y la importación manual y el monitor en
 * segundo plano comparten el mismo candado (ImportacionService es synchronized).
 */
final class ServiciosNube {

    private static ImportacionService importacion;

    private ServiciosNube() {
    }

    /** Se crea la primera vez que se usa; si falta configuración lanza SupabaseException. */
    static synchronized ImportacionService importacion() {
        if (importacion == null) {
            importacion = new ImportacionService(SupabaseApiClient.desdeConfiguracion());
        }
        return importacion;
    }

    /** Sincroniza el estado de un pedido web sin molestar al usuario si la nube no responde. */
    static void sincronizarEstadoEnSegundoPlano(Long pedidoLocalId) {
        if (!com.desarrollo.reposys.util.Config.supabaseConfigurado()) {
            return; // equipo sin nube configurada: trabaja sólo con pedidos de mostrador
        }
        Thread hilo = new Thread(() -> {
            try {
                importacion().sincronizarEstado(pedidoLocalId);
            } catch (RuntimeException e) {
                // El monitor vuelve a intentarlo; un fallo de red no debe interrumpir el trabajo
                System.err.println("No se pudo sincronizar el pedido #" + pedidoLocalId + " con la web: "
                        + e.getMessage());
            }
        }, "sincronizar-estado-web");
        hilo.setDaemon(true);
        hilo.start();
    }
}
