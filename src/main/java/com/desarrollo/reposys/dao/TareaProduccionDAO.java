package com.desarrollo.reposys.dao;

import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.EstadoTarea;
import com.desarrollo.reposys.model.Recurso;
import com.desarrollo.reposys.model.TareaProduccion;
import jakarta.persistence.EntityManager;

import java.time.LocalDateTime;
import java.util.List;

public class TareaProduccionDAO extends GenericDAO<TareaProduccion, Long> {

    public TareaProduccionDAO() {
        super(TareaProduccion.class);
    }

    /** Los intervalos contiguos no se solapan. */
    public boolean recursoOcupado(EntityManager em, Recurso recurso, LocalDateTime inicio, LocalDateTime fin) {
        Long cruces = em.createQuery("""
                        SELECT COUNT(t) FROM TareaProduccion t
                        WHERE t.recurso = :recurso
                          AND t.estado <> :completada
                          AND t.pedido.estado <> :cancelado
                          AND t.inicio < :fin AND t.fin > :inicio""", Long.class)
                .setParameter("recurso", recurso)
                .setParameter("completada", EstadoTarea.COMPLETADA)
                .setParameter("cancelado", EstadoPedido.CANCELADO)
                .setParameter("inicio", inicio)
                .setParameter("fin", fin)
                .getSingleResult();
        return cruces > 0;
    }

    public List<TareaProduccion> listarEntre(EntityManager em, LocalDateTime desde, LocalDateTime hasta) {
        return em.createQuery("""
                        SELECT t FROM TareaProduccion t
                        JOIN FETCH t.pedido p
                        JOIN FETCH p.cliente
                        LEFT JOIN FETCH t.recurso
                        WHERE t.inicio < :hasta AND t.fin > :desde
                          AND p.estado <> :cancelado
                        ORDER BY t.inicio""", TareaProduccion.class)
                .setParameter("desde", desde)
                .setParameter("hasta", hasta)
                .setParameter("cancelado", EstadoPedido.CANCELADO)
                .getResultList();
    }

    public int eliminarPorPedido(EntityManager em, Long pedidoId) {
        return em.createQuery("DELETE FROM TareaProduccion t WHERE t.pedido.id = :id")
                .setParameter("id", pedidoId)
                .executeUpdate();
    }
}
