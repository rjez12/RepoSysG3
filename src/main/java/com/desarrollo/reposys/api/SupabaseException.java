package com.desarrollo.reposys.api;

/** Fallo al comunicarse con Supabase (sin red, credenciales inválidas, respuesta inesperada). */
public class SupabaseException extends RuntimeException {

    private final int codigoHttp;

    public SupabaseException(String mensaje, int codigoHttp) {
        super(mensaje);
        this.codigoHttp = codigoHttp;
    }

    public SupabaseException(String mensaje, Throwable causa) {
        super(mensaje, causa);
        this.codigoHttp = -1;
    }

    /** -1 si no hubo respuesta HTTP (sin conexión, tiempo agotado). */
    public int getCodigoHttp() {
        return codigoHttp;
    }
}
