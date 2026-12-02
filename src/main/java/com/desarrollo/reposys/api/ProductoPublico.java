package com.desarrollo.reposys.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/**
 * El catálogo excluye costos, recetas e inventario. La foto viaja como ruta dentro del bucket
 * "productos"; el formulario arma la URL pública. Sin foto, el campo no se envía.
 */
public record ProductoPublico(
        @JsonProperty("producto_id") long productoId,
        String nombre,
        String descripcion,
        BigDecimal precio,
        @JsonProperty("imagen_ruta") @JsonInclude(JsonInclude.Include.NON_NULL) String imagenRuta) {

    public ProductoPublico(long productoId, String nombre, String descripcion, BigDecimal precio) {
        this(productoId, nombre, descripcion, precio, null);
    }
}
