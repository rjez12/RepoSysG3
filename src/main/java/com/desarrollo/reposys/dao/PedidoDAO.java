package com.desarrollo.reposys.dao;

import com.desarrollo.reposys.model.DetallePedido;
import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.Pedido;
import jakarta.persistence.EntityManager;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public class PedidoDAO extends GenericDAO<Pedido, Long> {

    private final ProductoDAO productoDAO = new ProductoDAO();

    public PedidoDAO() {
        super(Pedido.class);
    }

    /**
     * Pedido con detalles, productos, recetas y pagos ya cargados.
     * Se hace en varias consultas porque Hibernate no permite JOIN FETCH de dos listas a la vez.
     */
    public Optional<Pedido> buscarCompleto(EntityManager em, Long id) {
        Optional<Pedido> pedido = em.createQuery("""
                        SELECT p FROM Pedido p
                        JOIN FETCH p.cliente
                        LEFT JOIN FETCH p.detalles d
                        LEFT JOIN FETCH d.producto
                        WHERE p.id = :id""", Pedido.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
        pedido.ifPresent(p -> {
            productoDAO.cargarRecetas(em, p.getDetalles().stream()
                    .map(DetallePedido::getProducto)
                    .map(pr -> pr.getId())
                    .collect(Collectors.toSet()));
            p.getPagos().size(); // inicializa la colección de pagos
        });
        return pedido;
    }

    /** Pedido local que proviene de ese pedido web, si ya fue importado. */
    public Optional<Pedido> buscarPorCodigoWeb(EntityManager em, String codigoWeb) {
        return em.createQuery("SELECT p FROM Pedido p WHERE p.codigoWeb = :c", Pedido.class)
                .setParameter("c", codigoWeb)
                .getResultStream()
                .findFirst();
    }

    /** Estado local de varios pedidos a la vez (id → estado). */
    public java.util.Map<Long, EstadoPedido> estadosPorIds(EntityManager em, Collection<Long> ids) {
        if (ids.isEmpty()) {
            return java.util.Map.of();
        }
        return em.createQuery("SELECT p.id, p.estado FROM Pedido p WHERE p.id IN :ids", Object[].class)
                .setParameter("ids", ids)
                .getResultStream()
                .collect(Collectors.toMap(f -> (Long) f[0], f -> (EstadoPedido) f[1]));
    }

    public List<Pedido> listarPorEstados(EntityManager em, Collection<EstadoPedido> estados) {
        return em.createQuery("""
                        SELECT p FROM Pedido p
                        JOIN FETCH p.cliente
                        WHERE p.estado IN :estados
                        ORDER BY p.fechaEntrega""", Pedido.class)
                .setParameter("estados", estados)
                .getResultList();
    }

    /** Pedidos en los estados dados con detalles y recetas cargados (para lista de compras). */
    public List<Pedido> listarConDetalles(EntityManager em, Collection<EstadoPedido> estados) {
        List<Pedido> pedidos = em.createQuery("""
                        SELECT DISTINCT p FROM Pedido p
                        JOIN FETCH p.cliente
                        LEFT JOIN FETCH p.detalles d
                        LEFT JOIN FETCH d.producto
                        WHERE p.estado IN :estados
                        ORDER BY p.fechaEntrega""", Pedido.class)
                .setParameter("estados", estados)
                .getResultList();
        productoDAO.cargarRecetas(em, pedidos.stream()
                .flatMap(p -> p.getDetalles().stream())
                .map(d -> d.getProducto().getId())
                .collect(Collectors.toSet()));
        return pedidos;
    }
}
