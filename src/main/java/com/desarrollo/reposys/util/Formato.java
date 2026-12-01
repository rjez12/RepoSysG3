package com.desarrollo.reposys.util;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import com.desarrollo.reposys.model.EstadoPedido;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class Formato {

    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DIA_CORTO =
            DateTimeFormatter.ofPattern("EEE dd/MM HH:mm", Locale.forLanguageTag("es"));
    private static final DecimalFormatSymbols SIMBOLOS = DecimalFormatSymbols.getInstance(Locale.US);

    private Formato() {
    }

    public static String cordobas(BigDecimal v) {
        return v == null ? "" : "C$ " + new DecimalFormat("#,##0.00", SIMBOLOS).format(v);
    }

    public static String dolares(BigDecimal v) {
        return v == null ? "" : "US$ " + new DecimalFormat("#,##0.00", SIMBOLOS).format(v);
    }

    public static String cantidad(BigDecimal v) {
        return v == null ? "" : new DecimalFormat("#,##0.###", SIMBOLOS).format(v);
    }

    public static String fechaHora(LocalDateTime t) {
        return t == null ? "" : FECHA_HORA.format(t);
    }

    public static String hora(LocalDateTime t) {
        return t == null ? "" : HORA.format(t);
    }

    /** "Hoy 14:00", "Mañana 09:30" o "vie 05/12 14:00". */
    public static String entrega(LocalDateTime t) {
        if (t == null) {
            return "";
        }
        LocalDate dia = t.toLocalDate();
        LocalDate hoy = LocalDate.now();
        if (dia.equals(hoy)) {
            return "Hoy " + HORA.format(t);
        }
        if (dia.equals(hoy.plusDays(1))) {
            return "Mañana " + HORA.format(t);
        }
        return DIA_CORTO.format(t);
    }

    /** Nombre legible del estado: EN_PRODUCCION → "En producción". */
    public static String estado(EstadoPedido e) {
        if (e == null) {
            return "";
        }
        return switch (e) {
            case PENDIENTE -> "Pendiente";
            case CONFIRMADO -> "Confirmado";
            case EN_PRODUCCION -> "En producción";
            case LISTO -> "Listo";
            case ENTREGADO -> "Entregado";
            case CANCELADO -> "Cancelado";
        };
    }

    /** Convierte texto del usuario a BigDecimal; acepta coma o punto decimal. */
    public static BigDecimal leerDecimal(String texto, String campo) {
        try {
            return new BigDecimal(texto.trim().replace(",", "."));
        } catch (RuntimeException e) {
            throw new com.desarrollo.reposys.service.ReglaNegocioException("El campo \"" + campo + "\" debe ser un número.");
        }
    }
}
