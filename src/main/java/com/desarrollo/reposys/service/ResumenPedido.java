package com.desarrollo.reposys.service;

import com.desarrollo.reposys.model.EstadoPedido;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Datos listos para la vista sin acceder a relaciones perezosas. */
public record ResumenPedido(Long id, String cliente, String descripcion, LocalDateTime fechaEntrega,
                            EstadoPedido estado, BigDecimal total, BigDecimal pagado, BigDecimal saldo,
                            String personalizacion, String notas) {

    public ResumenPedido(Long id, String cliente, String descripcion, LocalDateTime fechaEntrega,
                         EstadoPedido estado, BigDecimal total, BigDecimal pagado, BigDecimal saldo) {
        this(id, cliente, descripcion, fechaEntrega, estado, total, pagado, saldo, null, null);
    }
}
