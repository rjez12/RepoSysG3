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

/**
 * Sincronización automática con la nube en un hilo propio (RA3).
 *
 * <ul>
 *   <li><b>Un solo hilo</b> ({@code monitor-nube}) con retraso fijo entre ciclos: un ciclo
 *       nunca empieza antes de que termine el anterior, aunque la red esté lenta.</li>
 *   <li><b>Acceso compartido:</b> la importación manual (Ctrl+I) y la de este hilo usan el
 *       mismo ImportacionService, cuyos métodos son synchronized.</li>
 *   <li><b>Estado visible:</b> el último resultado se guarda en una AtomicReference, que la
 *       interfaz lee desde otro hilo sin bloqueos.</li>
 *   <li><b>Detención controlada:</b> {@link #detener()} espera a que termine el ciclo en curso
 *       y luego interrumpe; el hilo es daemon para no impedir que la aplicación se cierre.</li>
 * </ul>
 * No usa JavaFX: quien lo crea decide cómo mostrar cada resultado (Platform.runLater).
 */
public class MonitorNube {

    /** Resultado de una vuelta del monitor. */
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

    /** Monitor real: importa, concilia estados y publica el catálogo si cambió. */
    public MonitorNube(ImportacionService importacion, CatalogoWebService catalogo, long intervaloSegundos) {
        this(() -> cicloCompleto(importacion, catalogo), intervaloSegundos);
    }

    /** Constructor con el trabajo inyectado (permite probar el hilo sin red ni base). */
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

    /** Arranca de inmediato y luego cada {@code intervaloSegundos}. No hace nada si ya corre. */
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

    /**
     * Detiene el monitor: no programa más vueltas, espera hasta 10 s a que termine la
     * vuelta en curso (para no dejar una importación a medias) y luego interrumpe.
     */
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

    /** Último resultado (null si aún no termina ninguna vuelta). Seguro desde cualquier hilo. */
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
            // Un error (sin internet, base caída) no debe matar el hilo: se informa y se reintenta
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
        // El catálogo primero: así un pedido de un producto recién creado ya es válido en la web
        boolean publicado = catalogo.publicarSiCambio();
        ImportacionService.Resultado r = importacion.importarRecibidos();
        int corregidos = importacion.conciliarEstados();
        String error = r.errores().isEmpty() ? null
                : r.errores().size() + " pedido(s) no se pudieron importar y se reintentarán.";
        return new Ciclo(LocalDateTime.now(), r.importados(), r.rechazados(), corregidos, publicado, error);
    }
}
