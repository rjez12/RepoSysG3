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

/** Busca el último hueco que respete la jornada y el margen de entrega. */
public class PlanificadorHorario {

    /** Intervalo [inicio, fin) ocupado. */
    public record Intervalo(LocalDateTime inicio, LocalDateTime fin) {
        public boolean cruzaCon(LocalDateTime otroInicio, LocalDateTime otroFin) {
            return inicio.isBefore(otroFin) && fin.isAfter(otroInicio);
        }
    }

    /** Preparación y horno usan intervalos semiabiertos. */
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

    /** Incluir los hornos libres con una lista de reservas vacía. */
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
