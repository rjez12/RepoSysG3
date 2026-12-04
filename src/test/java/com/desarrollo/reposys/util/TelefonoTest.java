package com.desarrollo.reposys.util;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TelefonoTest {

    @Test
    void aceptaNumerosDeNicaraguaEnVariosFormatos() {
        assertEquals(Optional.of("8888-8888"), Telefono.normalizar("88888888"));
        assertEquals(Optional.of("8888-8888"), Telefono.normalizar("+505 8888 8888"));
        assertEquals(Optional.of("2250-1234"), Telefono.normalizar("2250-1234"));
    }

    @Test
    void rechazaLongitudOPrefijoIncorrectos() {
        assertFalse(Telefono.esValido("1234-5678"));
        assertFalse(Telefono.esValido("8888-888"));
        assertFalse(Telefono.esValido("abc"));
    }

    @Test
    void digitosQuitaElCodigoDePais() {
        assertEquals("88888888", Telefono.digitos("+505 8888-8888"));
    }
}
