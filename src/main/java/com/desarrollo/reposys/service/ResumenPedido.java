package com.desarrollo.reposys.service;

import com.desarrollo.reposys.model.EstadoPedido;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Fila lista para mostrar en tablas y tarjetas (evita LazyInitializationException en la vista).
 *
 * @param descripcion resumen de los productos, p. ej. "Pastel de chocolate" o "2 × Cupcakes y 1 más"
 */
public record ResumenPedido(Long id, String cliente, String descripcion, LocalDateTime fechaEntrega,
                            EstadoPedido estado, BigDecimal total, BigDecimal pagado, BigDecimal saldo) {
}
