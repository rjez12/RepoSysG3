package com.desarrollo.reposys.service;

import com.desarrollo.reposys.dao.IngredienteDAO;
import com.desarrollo.reposys.dao.PedidoDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.Ingrediente;

import java.math.BigDecimal;
import java.util.*;

/** Cubre pedidos pendientes y repone el stock mínimo. */
public class ListaComprasService {

    private final PedidoDAO pedidoDAO = new PedidoDAO();
    private final IngredienteDAO ingredienteDAO = new IngredienteDAO();
    private final InventarioService inventario = new InventarioService();

    public List<ItemCompra> generar() {
        return JPAUtil.consulta(em -> {
            Map<Long, BigDecimal> requerido = new HashMap<>();
            inventario.calcularRequerimientos(pedidoDAO.listarConDetalles(em, List.of(EstadoPedido.PENDIENTE)))
                    .forEach(r -> requerido.put(r.ingrediente().getId(), r.requerido()));

            List<ItemCompra> lista = new ArrayList<>();
            for (Ingrediente i : ingredienteDAO.listarActivos(em)) {
                BigDecimal req = requerido.getOrDefault(i.getId(), BigDecimal.ZERO);
                BigDecimal comprar = req.add(i.getStockMinimo()).subtract(i.getStockActual());
                if (comprar.signum() > 0) {
                    lista.add(new ItemCompra(i, req, i.getStockActual(), comprar));
                }
            }
            return lista;
        });
    }

    public BigDecimal costoTotal(List<ItemCompra> lista) {
        return lista.stream().map(ItemCompra::costoEstimado).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
