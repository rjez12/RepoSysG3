package com.desarrollo.reposys.dao;

import com.desarrollo.reposys.model.EstadoPedido;
import jakarta.persistence.EntityManager;

import java.time.LocalDateTime;
import java.util.List;

public final class ReporteDAO {
    public List<Object[]> pedidosPorEntrega(EntityManager em, LocalDateTime desde, LocalDateTime hasta) {
        return em.createQuery("""
                SELECT p.id, p.cliente.nombre, p.fechaEntrega, p.estado,
                    COALESCE((SELECT SUM(d.cantidad * d.precioUnitario) FROM DetallePedido d WHERE d.pedido = p), 0),
                    COALESCE((SELECT SUM(a.monto) FROM Pago a WHERE a.pedido = p), 0)
                FROM Pedido p
                WHERE p.fechaEntrega >= :desde AND p.fechaEntrega < :hasta
                ORDER BY p.fechaEntrega, p.id
                """, Object[].class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList();
    }

    public List<Object[]> ventasPorProducto(EntityManager em, LocalDateTime desde, LocalDateTime hasta) {
        return em.createQuery("""
                SELECT pr.nombre, SUM(d.cantidad), SUM(d.cantidad * d.precioUnitario)
                FROM DetallePedido d JOIN d.pedido p JOIN d.producto pr
                WHERE p.estado = :entregado AND p.fechaEntrega >= :desde AND p.fechaEntrega < :hasta
                GROUP BY pr.id, pr.nombre
                ORDER BY SUM(d.cantidad * d.precioUnitario) DESC, pr.nombre
                """, Object[].class)
                .setParameter("entregado", EstadoPedido.ENTREGADO)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .getResultList();
    }
}
