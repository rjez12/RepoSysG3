package com.desarrollo.reposys.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Ciclo de vida y concurrencia del hilo de sincronización, con un trabajo simulado. */
class MonitorNubeTest {

    private MonitorNube monitor;

    @AfterEach
    void apagar() {
        if (monitor != null) {
            monitor.detener();
        }
    }

    private static MonitorNube.Ciclo cicloVacio() {
        return new MonitorNube.Ciclo(LocalDateTime.now(), List.of(), List.of(), 0, false, null);
    }

    @Test
    void ejecutaDeInmediatoYRepiteSegunElIntervalo() throws InterruptedException {
        CountDownLatch dosVueltas = new CountDownLatch(2);
        monitor = new MonitorNube(() -> {
            dosVueltas.countDown();
            return cicloVacio();
        }, 1);

        monitor.iniciar();
        assertTrue(monitor.estaActivo());
        assertTrue(dosVueltas.await(4, TimeUnit.SECONDS), "Debe dar al menos dos vueltas en ~1 s");
        assertNotNull(monitor.ultimoCiclo());
    }

    @Test
    void nuncaSuperponeDosVueltas() throws InterruptedException {
        AtomicInteger simultaneas = new AtomicInteger();
        AtomicInteger maximo = new AtomicInteger();
        CountDownLatch tresVueltas = new CountDownLatch(3);
        monitor = new MonitorNube(() -> {
            int ahora = simultaneas.incrementAndGet();
            maximo.accumulateAndGet(ahora, Math::max);
            try {
                Thread.sleep(300); // vuelta más lenta que de costumbre (red lenta)
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            simultaneas.decrementAndGet();
            tresVueltas.countDown();
            return cicloVacio();
        }, 1);

        monitor.iniciar();
        monitor.iniciar(); // un segundo iniciar no debe crear otro hilo
        assertTrue(tresVueltas.await(6, TimeUnit.SECONDS));
        assertEquals(1, maximo.get(), "Nunca debe haber dos vueltas al mismo tiempo");
    }

    @Test
    void unErrorNoDetieneElHiloYSeInforma() throws InterruptedException {
        AtomicInteger vueltas = new AtomicInteger();
        CountDownLatch segundaVuelta = new CountDownLatch(2);
        monitor = new MonitorNube(() -> {
            segundaVuelta.countDown();
            if (vueltas.incrementAndGet() == 1) {
                throw new IllegalStateException("Sin conexión");
            }
            return cicloVacio();
        }, 1);
        List<MonitorNube.Ciclo> recibidos = new java.util.concurrent.CopyOnWriteArrayList<>();
        monitor.alTerminarCiclo(recibidos::add);

        monitor.iniciar();
        assertTrue(segundaVuelta.await(4, TimeUnit.SECONDS), "Tras un error debe seguir intentando");
        Thread.sleep(100);
        assertFalse(recibidos.get(0).exitoso());
        assertEquals("Sin conexión", recibidos.get(0).error());
        assertTrue(recibidos.get(1).exitoso());
    }

    @Test
    void detenerEsperaLaVueltaEnCursoYNoProgramaMas() throws InterruptedException {
        CountDownLatch empezo = new CountDownLatch(1);
        AtomicInteger terminadas = new AtomicInteger();
        AtomicInteger iniciadas = new AtomicInteger();
        monitor = new MonitorNube(() -> {
            iniciadas.incrementAndGet();
            empezo.countDown();
            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            terminadas.incrementAndGet();
            return cicloVacio();
        }, 1);

        monitor.iniciar();
        assertTrue(empezo.await(2, TimeUnit.SECONDS));
        monitor.detener();

        assertFalse(monitor.estaActivo());
        assertEquals(1, terminadas.get(), "La vuelta en curso debe terminar, no cortarse");
        int alDetener = iniciadas.get();
        Thread.sleep(1500);
        assertEquals(alDetener, iniciadas.get(), "Después de detener no debe haber más vueltas");
    }

    @Test
    void sePuedeReanudarDespuesDeDetener() throws InterruptedException {
        AtomicInteger vueltas = new AtomicInteger();
        monitor = new MonitorNube(() -> {
            vueltas.incrementAndGet();
            return cicloVacio();
        }, 1);
        monitor.iniciar();
        Thread.sleep(200);
        monitor.detener();
        int antes = vueltas.get();

        monitor.iniciar();
        Thread.sleep(300);
        assertTrue(monitor.estaActivo());
        assertTrue(vueltas.get() > antes);
    }

    @Test
    void rechazaIntervalosInvalidos() {
        assertThrows(IllegalArgumentException.class, () -> new MonitorNube(MonitorNubeTest::cicloVacio, 0));
    }
}
