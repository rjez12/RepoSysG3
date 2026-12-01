package com.desarrollo.reposys.api;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/** El catálogo excluye costos, recetas e inventario. */
public record ProductoPublico(
        @JsonProperty("producto_id") long productoId,
        String nombre,
        String descripcion,
        BigDecimal precio) {
}
