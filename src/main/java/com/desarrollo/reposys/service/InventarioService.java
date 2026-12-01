package com.desarrollo.reposys.service;

import com.desarrollo.reposys.dao.IngredienteDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.DetallePedido;
import com.desarrollo.reposys.model.Ingrediente;
import com.desarrollo.reposys.model.ItemReceta;
import com.desarrollo.reposys.model.Pedido;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.util.*;

/** Ingredientes y existencias. Garantiza que el stock nunca quede negativo. */
public class InventarioService {

    private final IngredienteDAO ingredienteDAO = new IngredienteDAO();

    public List<Ingrediente> listarActivos() {
        return JPAUtil.consulta(ingredienteDAO::listarActivos);
    }

    public List<Ingrediente> listarBajoMinimo() {
        return JPAUtil.consulta(ingredienteDAO::listarBajoMinimo);
    }

    public Ingrediente guardar(Ingrediente ingrediente) {
        validar(ingrediente);
        return JPAUtil.transaccion(em -> {
            ingredienteDAO.buscarPorNombre(em, ingrediente.getNombre())
                    .filter(otro -> !otro.getId().equals(ingrediente.getId()))
                    .ifPresent(otro -> {
                        throw new ReglaNegocioException("Ya existe un ingrediente llamado \"" + otro.getNombre() + "\".");
                    });
            return ingredienteDAO.guardar(em, ingrediente, ingrediente.getId() == null);
        });
    }

    /** Si una receta lo usa sólo se desactiva, para no romper el historial. */
    public void eliminar(Long id) {
        JPAUtil.transaccionSinResultado(em -> {
            if (ingredienteDAO.estaEnUso(em, id)) {
                ingredienteDAO.buscarPorId(em, id).ifPresent(i -> i.setActivo(false));
            } else {
                ingredienteDAO.eliminar(em, id);
            }
        });
    }

    public void registrarEntrada(Long ingredienteId, BigDecimal cantidad, BigDecimal nuevoCostoUnitario) {
        if (cantidad == null || cantidad.signum() <= 0) {
            throw new ReglaNegocioException("La cantidad de entrada debe ser mayor que cero.");
        }
        JPAUtil.transaccionSinResultado(em -> {
            Ingrediente i = ingredienteDAO.buscarPorId(em, ingredienteId)
                    .orElseThrow(() -> new ReglaNegocioException("El ingrediente no existe."));
            i.setStockActual(i.getStockActual().add(cantidad));
            if (nuevoCostoUnitario != null && nuevoCostoUnitario.signum() > 0) {
                i.setCostoUnitario(nuevoCostoUnitario);
            }
        });
    }

    // Operaciones usadas por PedidoService dentro de su transacción

    /** Suma los ingredientes que necesitan los pedidos (requiere recetas cargadas). */
    public List<RequerimientoIngrediente> calcularRequerimientos(Collection<Pedido> pedidos) {
        Map<Long, Ingrediente> ingredientes = new LinkedHashMap<>();
        Map<Long, BigDecimal> requerido = new LinkedHashMap<>();
        for (Pedido pedido : pedidos) {
            for (DetallePedido detalle : pedido.getDetalles()) {
                BigDecimal unidades = BigDecimal.valueOf(detalle.getCantidad());
                for (ItemReceta item : detalle.getProducto().getReceta()) {
                    Ingrediente ing = item.getIngrediente();
                    ingredientes.putIfAbsent(ing.getId(), ing);
                    requerido.merge(ing.getId(), item.getCantidad().multiply(unidades), BigDecimal::add);
                }
            }
        }
        List<RequerimientoIngrediente> resultado = new ArrayList<>();
        requerido.forEach((id, cantidad) -> {
            Ingrediente ing = ingredientes.get(id);
            resultado.add(new RequerimientoIngrediente(ing, cantidad, ing.getStockActual()));
        });
        resultado.sort(Comparator.comparing(r -> r.ingrediente().getNombre()));
        return resultado;
    }

    void descontar(EntityManager em, List<RequerimientoIngrediente> requerimientos) {
        for (RequerimientoIngrediente r : requerimientos) {
            Ingrediente i = em.find(Ingrediente.class, r.ingrediente().getId());
            BigDecimal nuevo = i.getStockActual().subtract(r.requerido());
            if (nuevo.signum() < 0) {
                throw new ReglaNegocioException("No hay suficiente " + i.getNombre() + " (faltan "
                        + nuevo.negate().stripTrailingZeros().toPlainString() + " " + i.getUnidad().getSimbolo() + ").");
            }
            i.setStockActual(nuevo);
        }
    }

    void devolver(EntityManager em, List<RequerimientoIngrediente> requerimientos) {
        for (RequerimientoIngrediente r : requerimientos) {
            Ingrediente i = em.find(Ingrediente.class, r.ingrediente().getId());
            i.setStockActual(i.getStockActual().add(r.requerido()));
        }
    }

    private void validar(Ingrediente i) {
        if (i.getNombre() == null || i.getNombre().isBlank()) {
            throw new ReglaNegocioException("El nombre del ingrediente es obligatorio.");
        }
        if (i.getUnidad() == null) {
            throw new ReglaNegocioException("Seleccione la unidad de medida.");
        }
        if (esNegativo(i.getStockActual()) || esNegativo(i.getStockMinimo()) || esNegativo(i.getCostoUnitario())) {
            throw new ReglaNegocioException("Existencia, mínimo y costo no pueden ser negativos.");
        }
        i.setNombre(i.getNombre().trim());
    }

    private static boolean esNegativo(BigDecimal v) {
        return v == null || v.signum() < 0;
    }
}
