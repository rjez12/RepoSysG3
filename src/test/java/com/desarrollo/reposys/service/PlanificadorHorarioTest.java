package com.desarrollo.reposys.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class PlanificadorHorarioTest {

    private final PlanificadorHorario planificador =
            new PlanificadorHorario(LocalTime.of(7, 0), LocalTime.of(18, 0), 15, 30, 7);
    private final LocalDateTime ahora = LocalDateTime.of(2026, 12, 1, 8, 0);

    private Map<Long, List<PlanificadorHorario.Intervalo>> hornos(int cantidad) {
        Map<Long, List<PlanificadorHorario.Intervalo>> m = new LinkedHashMap<>();
        for (long i = 1; i <= cantidad; i++) {
            m.put(i, new ArrayList<>());
        }
        return m;
    }

    @Test
    void programaLoMasTardePosibleAntesDeLaEntrega() {
        LocalDateTime entrega = LocalDateTime.of(2026, 12, 2, 15, 0);
        var bloque = planificador.buscarBloque(entrega, ahora, 60, 45, hornos(1)).orElseThrow();
        assertEquals(LocalDateTime.of(2026, 12, 2, 14, 30), bloque.fin());
        assertEquals(LocalDateTime.of(2026, 12, 2, 13, 45), bloque.inicioHorno());
        assertEquals(LocalDateTime.of(2026, 12, 2, 12, 45), bloque.inicioPreparacion());
    }

    @Test
    void usaOtroHornoSiElPrimeroEstaOcupado() {
        var ocupacion = hornos(2);
        ocupacion.get(1L).add(new PlanificadorHorario.Intervalo(
                LocalDateTime.of(2026, 12, 2, 12, 0), LocalDateTime.of(2026, 12, 2, 16, 0)));
        var bloque = planificador.buscarBloque(LocalDateTime.of(2026, 12, 2, 15, 0), ahora, 60, 45, ocupacion)
                .orElseThrow();
        assertEquals(2L, bloque.hornoId());
    }

    @Test
    void siLaEntregaEsMuyTempranoPasaAlDiaAnterior() {
        LocalDateTime entrega = LocalDateTime.of(2026, 12, 3, 7, 30);
        var bloque = planificador.buscarBloque(entrega, ahora, 60, 60, hornos(1)).orElseThrow();
        assertEquals(LocalDateTime.of(2026, 12, 2, 18, 0), bloque.fin());
    }

    @Test
    void conflictoDevuelveAlternativasPosteriores() {
        var ocupacion = hornos(1);
        // Horno ocupado todo el día de hoy
        ocupacion.get(1L).add(new PlanificadorHorario.Intervalo(
                LocalDateTime.of(2026, 12, 1, 7, 0), LocalDateTime.of(2026, 12, 1, 18, 0)));
        LocalDateTime entrega = LocalDateTime.of(2026, 12, 1, 17, 0);

        assertTrue(planificador.buscarBloque(entrega, ahora, 30, 60, ocupacion).isEmpty());
        List<LocalDateTime> alternativas = planificador.alternativas(entrega, ahora, 30, 60, ocupacion, 3);
        assertEquals(3, alternativas.size());
        assertTrue(alternativas.get(0).isAfter(entrega));
    }

    @Test
    void sinHornosNoSePuedeHornear() {
        assertTrue(planificador.buscarBloque(LocalDateTime.of(2026, 12, 2, 15, 0), ahora, 30, 30, Map.of()).isEmpty());
    }

    @Test
    void trabajoMasLargoQueLaJornadaNoCabe() {
        assertTrue(planificador.buscarBloque(LocalDateTime.of(2026, 12, 5, 15, 0), ahora, 400, 400, hornos(3)).isEmpty());
    }

    @Test
    void evitaProducirYEntregarEnFeriado() {
        LocalDate feriado = LocalDate.of(2026, 12, 8);
        var conFeriado = new PlanificadorHorario(LocalTime.of(7, 0), LocalTime.of(18, 0), 15, 30, 7, feriado::equals);
        assertTrue(conFeriado.buscarBloque(feriado.atTime(15, 0), ahora, 60, 45, hornos(1)).isEmpty());
        var bloque = conFeriado.buscarBloque(feriado.plusDays(1).atTime(7, 30), ahora, 60, 45, hornos(1))
                .orElseThrow();
        assertEquals(feriado.minusDays(1).atTime(18, 0), bloque.fin());
    }

    @Test
    void lasAlternativasSaltanElFeriadoYConservanLaJornada() {
        LocalDate feriado = LocalDate.of(2026, 12, 8);
        var conFeriado = new PlanificadorHorario(LocalTime.of(7, 0), LocalTime.of(18, 0), 15, 30, 7, feriado::equals);
        var alternativas = conFeriado.alternativas(feriado.atTime(14, 0), ahora, 60, 45, hornos(1), 3);
        assertEquals(List.of(feriado.plusDays(1).atTime(7, 0), feriado.plusDays(1).atTime(9, 0),
                feriado.plusDays(1).atTime(11, 0)), alternativas);
    }
}
