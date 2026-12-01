package com.desarrollo.reposys.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Ejecuta un ciclo a la vez en un hilo independiente. */
public class MonitorNube {

    public record Ciclo(LocalDateTime momento, List<ImportacionService.PedidoImportado> importados,
                        List<ImportacionService.PedidoRechazado> rechazados, int estadosCorregidos,
                        boolean catalogoPublicado, String error) {

        public boolean exitoso() {
            return error == null;
        }

        public boolean huboCambios() {
            return !importados.isEmpty() || !rechazados.isEmpty() || estadosCorregidos > 0 || catalogoPublicado;
        }
    }

    private final Supplier<Ciclo> trabajo;
    private final long intervaloSegundos;
    private final AtomicReference<Ciclo> ultimo = new AtomicReference<>();

    private ScheduledExecutorService ejecutor;
    private ScheduledFuture<?> tarea;
    private volatile Consumer<Ciclo> alTerminarCiclo = c -> { };

    public MonitorNube(ImportacionService importacion, CatalogoWebService catalogo, long intervaloSegundos) {
        this(() -> cicloCompleto(importacion, catalogo), intervaloSegundos);
    }

    MonitorNube(Supplier<Ciclo> trabajo, long intervaloSegundos) {
        this.trabajo = Objects.requireNonNull(trabajo);
        if (intervaloSegundos < 1) {
            throw new IllegalArgumentException("El intervalo debe ser de al menos 1 segundo.");
        }
        this.intervaloSegundos = intervaloSegundos;
    }

    /** Se llama en el hilo del monitor al terminar cada vuelta, con éxito o con error. */
    public void alTerminarCiclo(Consumer<Ciclo> accion) {
        this.alTerminarCiclo = accion == null ? c -> { } : accion;
    }

    /** El primer ciclo es inmediato. */
    public synchronized void iniciar() {
        if (estaActivo()) {
            return;
        }
        ejecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread hilo = new Thread(r, "monitor-nube");
            hilo.setDaemon(true);
            return hilo;
        });
        tarea = ejecutor.scheduleWithFixedDelay(this::ejecutarCiclo, 0, intervaloSegundos, TimeUnit.SECONDS);
    }

    /** Espera hasta 10 segundos antes de interrumpir el ciclo. */
    public synchronized void detener() {
        if (ejecutor == null) {
            return;
        }
        tarea.cancel(false);
        ejecutor.shutdown();
        try {
            if (!ejecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                ejecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            ejecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        ejecutor = null;
        tarea = null;
    }

    public synchronized boolean estaActivo() {
        return ejecutor != null && !ejecutor.isShutdown();
    }

    /** Devuelve null antes del primer ciclo. */
    public Ciclo ultimoCiclo() {
        return ultimo.get();
    }

    public long intervaloSegundos() {
        return intervaloSegundos;
    }

    private void ejecutarCiclo() {
        Ciclo ciclo;
        try {
            ciclo = trabajo.get();
        } catch (RuntimeException e) {
            // Continuar el monitor tras un error.
            ciclo = new Ciclo(LocalDateTime.now(), List.of(), List.of(), 0, false,
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        ultimo.set(ciclo);
        try {
            alTerminarCiclo.accept(ciclo);
        } catch (RuntimeException e) {
            System.err.println("Error al notificar el ciclo del monitor: " + e.getMessage());
        }
    }

    private static Ciclo cicloCompleto(ImportacionService importacion, CatalogoWebService catalogo) {
        // Publicar el catálogo antes de importar.
        boolean publicado = catalogo.publicarSiCambio();
        ImportacionService.Resultado r = importacion.importarRecibidos();
        int corregidos = importacion.conciliarEstados();
        String error = r.errores().isEmpty() ? null
                : r.errores().size() + " pedido(s) no se pudieron importar y se reintentarán.";
        return new Ciclo(LocalDateTime.now(), r.importados(), r.rechazados(), corregidos, publicado, error);
    }
}
