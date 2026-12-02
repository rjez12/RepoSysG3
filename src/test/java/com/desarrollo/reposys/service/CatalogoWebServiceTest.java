package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.ProductoPublico;
import com.desarrollo.reposys.model.Producto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** La foto se publica sólo si su ruta es una generada por la app. */
class CatalogoWebServiceTest {

    private static Producto producto(String ruta) {
        Producto p = new Producto();
        p.setId(7L);
        p.setNombre(" Brownies ");
        p.setPrecioVenta(new BigDecimal("390"));
        p.setImagenRuta(ruta);
        return p;
    }

    @Test
    void publicaLaRutaDeLaFoto() throws Exception {
        ProductoPublico publico = CatalogoWebService.aPublico(producto("7/0f1e2d3c-aaaa-bbbb-cccc-1234567890ab.png"));
        assertEquals("7/0f1e2d3c-aaaa-bbbb-cccc-1234567890ab.png", publico.imagenRuta());
        assertTrue(new ObjectMapper().writeValueAsString(publico).contains("\"imagen_ruta\""));
    }

    @Test
    void sinFotoNoEnviaElCampo() throws Exception {
        ProductoPublico publico = CatalogoWebService.aPublico(producto(null));
        assertNull(publico.imagenRuta());
        assertFalse(new ObjectMapper().writeValueAsString(publico).contains("imagen_ruta"));
    }

    @Test
    void rutasRarasNoSePublican() {
        assertNull(CatalogoWebService.aPublico(producto("../secreto.png")).imagenRuta());
        assertNull(CatalogoWebService.aPublico(producto("https://otro.sitio/x.png")).imagenRuta());
    }
}
