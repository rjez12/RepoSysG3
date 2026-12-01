package com.desarrollo.reposys.api;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.OffsetDateTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PedidoEnLinea(
        long id,
        String codigo,
        @JsonProperty("nombre_cliente") String nombreCliente,
        String telefono,
        String correo,
        String direccion,
        String producto,
        int cantidad,
        String personalizacion,
        @JsonProperty("fecha_entrega") OffsetDateTime fechaEntrega,
        String notas,
        String estado,
        @JsonProperty("pedido_local_id") Long pedidoLocalId,
        @JsonProperty("creado_en") OffsetDateTime creadoEn) {
}
