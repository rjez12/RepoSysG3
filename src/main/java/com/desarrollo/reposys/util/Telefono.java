package com.desarrollo.reposys.util;

import java.util.Optional;

/** Teléfonos de Nicaragua: 8 dígitos (fijos con 2; celulares con 5, 7 u 8), con o sin +505. */
public final class Telefono {

    private Telefono() {
    }

    /** Solo los 8 dígitos locales: "+505 8888-8888" y "8888 8888" dan "88888888". */
    public static String digitos(String telefono) {
        if (telefono == null) {
            return "";
        }
        String d = telefono.replaceAll("[^0-9]", "");
        return d.length() == 11 && d.startsWith("505") ? d.substring(3) : d;
    }

    public static boolean esValido(String telefono) {
        return digitos(telefono).matches("[2578][0-9]{7}");
    }

    /** Formato guardado: 8888-8888. Vacío si no es un número válido. */
    public static Optional<String> normalizar(String telefono) {
        String d = digitos(telefono);
        return esValido(d) ? Optional.of(d.substring(0, 4) + "-" + d.substring(4)) : Optional.empty();
    }
}
