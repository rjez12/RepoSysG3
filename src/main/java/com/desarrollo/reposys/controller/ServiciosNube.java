package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.api.SupabaseApiClient;
import com.desarrollo.reposys.service.CatalogoWebService;
import com.desarrollo.reposys.service.ImportacionService;
import com.desarrollo.reposys.service.MonitorNube;
import com.desarrollo.reposys.service.VinculoNube;
import com.desarrollo.reposys.util.Config;

/**
 * Una sola instancia de la integración con Supabase para toda la aplicación:
 * así el token de sesión se reutiliza y la importación manual y el monitor en
 * segundo plano comparten el mismo candado (ImportacionService es synchronized).
 */
final class ServiciosNube {

    private static SupabaseApiClient cliente;
    private static ImportacionService importacion;
    private static CatalogoWebService catalogo;

    private ServiciosNube() {
    }

    /** Un solo cliente HTTP (y una sola sesión) para toda la aplicación. */
    private static synchronized SupabaseApiClient cliente() {
        if (cliente == null) {
            cliente = SupabaseApiClient.desdeConfiguracion();
        }
        return cliente;
    }

    /** Se crea la primera vez que se usa; si falta configuración lanza SupabaseException. */
    private static VinculoNube vinculo;

    /** Un solo candado de vínculo: se comprueba una vez y lo comparten importación y catálogo. */
    private static synchronized VinculoNube vinculo() {
        if (vinculo == null) {
            vinculo = new VinculoNube(cliente());
        }
        return vinculo;
    }

    static synchronized ImportacionService importacion() {
        if (importacion == null) {
            importacion = new ImportacionService(cliente(), vinculo());
        }
        return importacion;
    }

    private static MonitorNube monitor;

    /** Monitor de sincronización automática (intervalo: REPOSYS_SYNC_SEGUNDOS, 30 por defecto). */
    static synchronized MonitorNube monitor() {
        if (monitor == null) {
            long segundos = 30;
            try {
                segundos = Math.max(10, Long.parseLong(Config.opcional("sync.segundos").orElse("30").trim()));
            } catch (NumberFormatException e) {
                System.err.println("REPOSYS_SYNC_SEGUNDOS no es un número; se usan 30 segundos.");
            }
            monitor = new MonitorNube(importacion(), catalogo(), segundos);
        }
        return monitor;
    }

    /** Al cerrar la aplicación: termina la vuelta en curso y detiene el hilo. */
    static synchronized void detenerMonitor() {
        if (monitor != null) {
            monitor.detener();
        }
    }

    static synchronized CatalogoWebService catalogo() {
        if (catalogo == null) {
            catalogo = new CatalogoWebService(cliente(), vinculo());
        }
        return catalogo;
    }

    /**
     * Publica el catálogo sin bloquear la interfaz. Llamarlo después de guardar o desactivar
     * un producto (pantalla Productos y recetas) para que el formulario web quede al día.
     */
    static void publicarCatalogoEnSegundoPlano() {
        if (!com.desarrollo.reposys.util.Config.supabaseConfigurado()) {
            return;
        }
        Thread hilo = new Thread(() -> {
            try {
                catalogo().publicar();
            } catch (RuntimeException e) {
                System.err.println("No se pudo publicar el catálogo web: " + e.getMessage());
            }
        }, "publicar-catalogo-web");
        hilo.setDaemon(true);
        hilo.start();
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
