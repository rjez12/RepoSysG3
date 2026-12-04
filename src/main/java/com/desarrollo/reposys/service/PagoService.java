package com.desarrollo.reposys.service;

import com.desarrollo.reposys.dao.PedidoDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.MetodoPago;
import com.desarrollo.reposys.model.Pago;
import com.desarrollo.reposys.model.Pedido;

import java.math.BigDecimal;
import java.util.List;

/** Anticipos y abonos. El saldo pendiente se calcula como total - pagos. */
public class PagoService {

    private final PedidoDAO pedidoDAO = new PedidoDAO();

    public Pago registrar(Long pedidoId, BigDecimal monto, MetodoPago metodo, String referencia) {
        if (monto == null || monto.signum() <= 0) {
            throw new ReglaNegocioException("El monto debe ser mayor que cero.");
        }
        if (metodo == null) {
            throw new ReglaNegocioException("Seleccione el método de pago.");
        }
        return JPAUtil.transaccion(em -> {
            // Bloquea el pedido: dos equipos no pueden abonar a la vez y superar el saldo
            if (em.find(Pedido.class, pedidoId, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) == null) {
                throw new ReglaNegocioException("El pedido no existe.");
            }
            Pedido pedido = pedidoDAO.buscarCompleto(em, pedidoId)
                    .orElseThrow(() -> new ReglaNegocioException("El pedido no existe."));
            if (pedido.getEstado() == EstadoPedido.CANCELADO) {
                throw new ReglaNegocioException("No se registran pagos en pedidos cancelados.");
            }
            if (monto.compareTo(pedido.getSaldo()) > 0) {
                throw new ReglaNegocioException("El monto supera el saldo pendiente (C$ " + pedido.getSaldo() + ").");
            }
            Pago pago = new Pago(pedido, monto, metodo, referencia);
            pedido.getPagos().add(pago);
            em.persist(pago);
            return pago;
        });
    }

    public List<Pago> historial(Long pedidoId) {
        return JPAUtil.consulta(em -> em.createQuery(
                        "SELECT p FROM Pago p WHERE p.pedido.id = :id ORDER BY p.fecha", Pago.class)
                .setParameter("id", pedidoId)
                .getResultList());
    }
}
