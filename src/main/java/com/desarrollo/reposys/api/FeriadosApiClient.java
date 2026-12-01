package com.desarrollo.reposys.api;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/** Calendario nacional de Nicaragua con caché anual y respaldo para trabajo sin conexión. */
public final class FeriadosApiClient {
    private static final Logger LOG = Logger.getLogger(FeriadosApiClient.class.getName());
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<Integer, Calendario> CACHE = new ConcurrentHashMap<>();

    public boolean esFeriado(LocalDate fecha) {
        Calendario calendario = CACHE.compute(fecha.getYear(), (anio, anterior) ->
                anterior != null && Instant.now().isBefore(anterior.vence()) ? anterior : cargar(anio, anterior));
        return calendario.dias().contains(fecha);
    }

    private Calendario cargar(int anio, Calendario anterior) {
        Set<LocalDate> respaldo = anterior == null ? feriadosBase(anio) : anterior.dias();
        try {
            var solicitud = HttpRequest.newBuilder(URI.create("https://nagerholidays.com/api/v4/Holidays/NI/" + anio))
                    .timeout(Duration.ofSeconds(4)).GET().build();
            var respuesta = HTTP.send(solicitud, HttpResponse.BodyHandlers.ofString());
            if (respuesta.statusCode() != 200) throw new IOException("HTTP " + respuesta.statusCode());
            var datos = JSON.readTree(respuesta.body());
            if (!datos.isArray() || datos.isEmpty()) throw new IOException("Calendario sin datos");
            Set<LocalDate> dias = new HashSet<>(feriadosBase(anio));
            for (var feriado : datos) {
                var tipos = feriado.path("holidayTypes");
                boolean publico = tipos.isArray() && java.util.stream.StreamSupport.stream(tipos.spliterator(), false)
                        .anyMatch(tipo -> tipo.asText().equalsIgnoreCase("public"));
                if (publico && feriado.path("nationalHoliday").asBoolean(false)) {
                    dias.add(LocalDate.parse(feriado.path("date").asText()));
                }
            }
            return new Calendario(Set.copyOf(dias), Instant.now().plus(Duration.ofHours(24)));
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException error) {
            LOG.warning("Nager.Date no disponible para " + anio + ". Se utiliza el calendario de respaldo.");
        }
        return new Calendario(respaldo, Instant.now().plus(Duration.ofMinutes(15)));
    }

    private Set<LocalDate> feriadosBase(int anio) {
        LocalDate pascua = pascua(anio);
        return Set.of(LocalDate.of(anio, 1, 1), LocalDate.of(anio, 1, 18), LocalDate.of(anio, 2, 2),
                LocalDate.of(anio, 2, 21), pascua.minusDays(3), pascua.minusDays(2),
                LocalDate.of(anio, 5, 1), LocalDate.of(anio, 5, 30), LocalDate.of(anio, 7, 19),
                LocalDate.of(anio, 9, 14), LocalDate.of(anio, 9, 15), LocalDate.of(anio, 11, 8),
                LocalDate.of(anio, 12, 8), LocalDate.of(anio, 12, 25));
    }

    /** Cómputo gregoriano de la Pascua para el respaldo de Jueves y Viernes Santo. */
    private LocalDate pascua(int anio) {
        int ciclo = anio % 19;
        int siglo = anio / 100;
        int resto = anio % 100;
        int luna = (19 * ciclo + siglo - siglo / 4 - (siglo - (siglo + 8) / 25 + 1) / 3 + 15) % 30;
        int diaSemana = (32 + 2 * (siglo % 4) + 2 * (resto / 4) - luna - resto % 4) % 7;
        int ajuste = (ciclo + 11 * luna + 22 * diaSemana) / 451;
        int fecha = luna + diaSemana - 7 * ajuste + 114;
        return LocalDate.of(anio, fecha / 31, fecha % 31 + 1);
    }

    private record Calendario(Set<LocalDate> dias, Instant vence) {}
}
