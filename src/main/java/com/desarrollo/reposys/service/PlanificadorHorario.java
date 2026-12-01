package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.FeriadosApiClient;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Algoritmo de búsqueda de horario, SIN base de datos (se puede probar con JUnit).
 *
 * Busca hacia atrás desde la hora de entrega el bloque más tardío posible en el que:
 *  - la preparación y el horneado caben dentro de la jornada de un mismo día,
 *  - algún horno está libre durante el horneado,
 *  - todo termina al menos {@code margenEntrega} antes de la entrega.
 */
public class PlanificadorHorario {

    /** Intervalo [inicio, fin) ocupado. */
    public record Intervalo(LocalDateTime inicio, LocalDateTime fin) {
        public boolean cruzaCon(LocalDateTime otroInicio, LocalDateTime otroFin) {
            return inicio.isBefore(otroFin) && fin.isAfter(otroInicio);
        }
    }

    /** Resultado: preparación en [inicioPreparacion, inicioHorno), horno en [inicioHorno, fin). */
    public record Bloque(LocalDateTime inicioPreparacion, LocalDateTime inicioHorno, LocalDateTime fin, Long hornoId) {
    }

    private final LocalTime apertura;
    private final LocalTime cierre;
    private final int pasoMinutos;
    private final int margenEntregaMinutos;
    private final int diasBusqueda;
    private final Predicate<LocalDate> esFeriado;

    public PlanificadorHorario(LocalTime apertura, LocalTime cierre, int pasoMinutos,
                               int margenEntregaMinutos, int diasBusqueda) {
        this(apertura, cierre, pasoMinutos, margenEntregaMinutos, diasBusqueda, fecha -> false);
    }

    PlanificadorHorario(LocalTime apertura, LocalTime cierre, int pasoMinutos,
                        int margenEntregaMinutos, int diasBusqueda, Predicate<LocalDate> esFeriado) {
        this.apertura = apertura;
        this.cierre = cierre;
        this.pasoMinutos = pasoMinutos;
        this.margenEntregaMinutos = margenEntregaMinutos;
        this.diasBusqueda = diasBusqueda;
        this.esFeriado = esFeriado;
    }

    /** Configuración por defecto del negocio: 7:00 a 18:00, saltos de 15 min, 30 min de margen. */
    public static PlanificadorHorario porDefecto() {
        return new PlanificadorHorario(LocalTime.of(7, 0), LocalTime.of(18, 0), 15, 30, 7,
                new FeriadosApiClient()::esFeriado);
    }

    public boolean esFeriado(LocalDate fecha) {
        return esFeriado.test(fecha);
    }

    public int minutosJornada() {
        return (int) Duration.between(apertura, cierre).toMinutes();
    }

    /**
     * @param ocupacionPorHorno id de cada horno disponible → intervalos ya reservados
     *                          (un horno sin reservas debe aparecer con lista vacía).
     */
    public Optional<Bloque> buscarBloque(LocalDateTime entrega, LocalDateTime ahora,
                                         int minutosPreparacion, int minutosHorno,
                                         Map<Long, List<Intervalo>> ocupacionPorHorno) {
        int total = minutosPreparacion + minutosHorno;
        if (total <= 0 || total > minutosJornada() || esFeriado(entrega.toLocalDate())) {
            return Optional.empty();
        }
        if (minutosHorno > 0 && ocupacionPorHorno.isEmpty()) {
            return Optional.empty();
        }

        LocalDateTime limiteInferior = max(ahora, entrega.minusDays(diasBusqueda));
        LocalDateTime fin = redondearAbajo(entrega.minusMinutes(margenEntregaMinutos));

        while (!fin.minusMinutes(total).isBefore(limiteInferior)) {
            LocalDate dia = fin.toLocalDate();
            if (esFeriado(dia)) {
                fin = dia.minusDays(1).atTime(cierre);
                continue;
            }
            LocalDateTime cierreDia = dia.atTime(cierre);
            if (fin.isAfter(cierreDia)) {
                fin = cierreDia;
                continue;
            }
            LocalDateTime inicio = fin.minusMinutes(total);
            if (inicio.isBefore(dia.atTime(apertura))) {
                fin = dia.minusDays(1).atTime(cierre);
                continue;
            }
            LocalDateTime inicioHorno = fin.minusMinutes(minutosHorno);
            if (minutosHorno == 0) {
                return Optional.of(new Bloque(inicio, fin, fin, null));
            }
            for (Map.Entry<Long, List<Intervalo>> horno : ocupacionPorHorno.entrySet()) {
                if (estaLibre(horno.getValue(), inicioHorno, fin)) {
                    return Optional.of(new Bloque(inicio, inicioHorno, fin, horno.getKey()));
                }
            }
            fin = fin.minusMinutes(pasoMinutos);
        }
        return Optional.empty();
    }

    /** Próximas horas de entrega (dentro de la jornada) en las que el pedido sí cabe. */
    public List<LocalDateTime> alternativas(LocalDateTime entregaDeseada, LocalDateTime ahora,
                                            int minutosPreparacion, int minutosHorno,
                                            Map<Long, List<Intervalo>> ocupacionPorHorno, int cantidad) {
        List<LocalDateTime> resultado = new ArrayList<>();
        LocalDateTime t = redondearAbajo(entregaDeseada).plusMinutes(30);
        LocalDateTime limite = entregaDeseada.plusDays(14);
        while (resultado.size() < cantidad && t.isBefore(limite)) {
            if (esFeriado(t.toLocalDate())) {
                t = t.toLocalDate().plusDays(1).atTime(apertura);
                continue;
            }
            LocalTime hora = t.toLocalTime();
            boolean enHorario = !hora.isBefore(apertura) && !hora.isAfter(cierre);
            if (enHorario && buscarBloque(t, ahora, minutosPreparacion, minutosHorno, ocupacionPorHorno).isPresent()) {
                resultado.add(t);
                t = t.plusHours(2); // separa las opciones para que sean distintas entre sí
            } else {
                t = t.plusMinutes(30);
            }
        }
        return resultado;
    }

    private static boolean estaLibre(List<Intervalo> ocupados, LocalDateTime inicio, LocalDateTime fin) {
        return ocupados.stream().noneMatch(i -> i.cruzaCon(inicio, fin));
    }

    private LocalDateTime redondearAbajo(LocalDateTime t) {
        LocalDateTime sinSegundos = t.withSecond(0).withNano(0);
        int sobrante = sinSegundos.getMinute() % pasoMinutos;
        return sinSegundos.minusMinutes(sobrante);
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }
}
