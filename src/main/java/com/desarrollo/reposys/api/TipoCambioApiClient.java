package com.desarrollo.reposys.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;

/** Consulta NIO por USD con respaldo sin conexión. Ejecutar en segundo plano. */
public class TipoCambioApiClient {

    private static final String URL = "https://open.er-api.com/v6/latest/USD";
    private static final BigDecimal RESPALDO = new BigDecimal("36.6243");
    private static final Duration VIGENCIA_CACHE = Duration.ofHours(1);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();
    private TipoCambio cache;

    public synchronized TipoCambio obtener() {
        if (cache != null && cache.enLinea()
                && cache.consultado().plus(VIGENCIA_CACHE).isAfter(LocalDateTime.now())) {
            return cache;
        }
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(URL))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "application/json")
                    .GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + resp.statusCode());
            }
            JsonNode raiz = json.readTree(resp.body());
            JsonNode nio = raiz.path("rates").path("NIO");
            if (!"success".equals(raiz.path("result").asText()) || !nio.isNumber()) {
                throw new IllegalStateException("Respuesta inesperada de la API");
            }
            cache = new TipoCambio(nio.decimalValue().setScale(4, RoundingMode.HALF_UP), LocalDateTime.now(), true);
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            cache = new TipoCambio(RESPALDO, LocalDateTime.now(), false);
        }
        return cache;
    }

    public BigDecimal aDolares(BigDecimal cordobas) {
        return cordobas.divide(obtener().cordobasPorDolar(), 2, RoundingMode.HALF_UP);
    }

    public BigDecimal aCordobas(BigDecimal dolares) {
        return dolares.multiply(obtener().cordobasPorDolar()).setScale(2, RoundingMode.HALF_UP);
    }
}
