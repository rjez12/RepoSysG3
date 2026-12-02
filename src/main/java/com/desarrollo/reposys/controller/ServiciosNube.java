package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.api.SupabaseApiClient;
import com.desarrollo.reposys.service.CatalogoWebService;
import com.desarrollo.reposys.service.ImportacionService;
import com.desarrollo.reposys.service.MonitorNube;
import com.desarrollo.reposys.service.VinculoNube;
import com.desarrollo.reposys.util.Config;

/** La importación manual y el monitor comparten sesión y servicio. */
final class ServiciosNube {

    private static SupabaseApiClient cliente;
    private static ImportacionService importacion;
    private static CatalogoWebService catalogo;

    private ServiciosNube() {
    }

    private static synchronized SupabaseApiClient cliente() {
        if (cliente == null) {
            cliente = com.desarrollo.reposys.api.SesionSupabase.cliente();
        }
        return cliente;
    }

    private static VinculoNube vinculo;

    /** Importación y catálogo comparten el vínculo. */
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

    /** Intervalo REPOSYS_SYNC_SEGUNDOS. Por defecto, 30 s. */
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

    static void sincronizarEstadoEnSegundoPlano(Long pedidoLocalId) {
        if (!com.desarrollo.reposys.util.Config.supabaseConfigurado()) {
            return; // equipo sin nube configurada: trabaja sólo con pedidos de mostrador
        }
        Thread hilo = new Thread(() -> {
            try {
                importacion().sincronizarEstado(pedidoLocalId);
            } catch (RuntimeException e) {
                // El monitor reintenta la sincronización.
                System.err.println("No se pudo sincronizar el pedido #" + pedidoLocalId + " con la web: "
                        + e.getMessage());
            }
        }, "sincronizar-estado-web");
        hilo.setDaemon(true);
        hilo.start();
    }
}
