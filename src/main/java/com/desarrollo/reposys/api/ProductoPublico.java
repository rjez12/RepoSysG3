package com.desarrollo.reposys.api;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/**
 * Lo único que se publica de un producto en el catálogo web.
 * Costos, recetas e inventario no salen de la base local.
 */
public record ProductoPublico(
        @JsonProperty("producto_id") long productoId,
        String nombre,
        String descripcion,
        BigDecimal precio) {
}
