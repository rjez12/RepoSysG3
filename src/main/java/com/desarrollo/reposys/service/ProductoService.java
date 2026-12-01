package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.SupabaseImagenesClient;
import com.desarrollo.reposys.dao.ProductoDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.Ingrediente;
import com.desarrollo.reposys.model.ItemReceta;
import com.desarrollo.reposys.model.Producto;
import jakarta.persistence.LockModeType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Productos y sus recetas; calcula el costo estimado a partir de los ingredientes. */
public class ProductoService {

    private final ProductoDAO productoDAO = new ProductoDAO();

    public List<Producto> listarActivos() {
        return JPAUtil.consulta(productoDAO::listarActivosConReceta);
    }

    public Producto guardar(Producto producto) {
        validar(producto);
        return JPAUtil.transaccion(em -> {
            Producto guardado = producto.getId() == null ? new Producto()
                    : em.find(Producto.class, producto.getId(), LockModeType.PESSIMISTIC_WRITE);
            if (guardado == null || !guardado.isActivo()) {
                throw new ReglaNegocioException("El producto ya no está activo.");
            }
            guardado.setNombre(producto.getNombre());
            guardado.setDescripcion(producto.getDescripcion());
            guardado.setPrecioVenta(producto.getPrecioVenta());
            guardado.setMinutosPreparacion(producto.getMinutosPreparacion());
            guardado.setMinutosHorno(producto.getMinutosHorno());
            guardado.setUnidadesPorHorneada(producto.getUnidadesPorHorneada());

            var existentes = new HashMap<Long, ItemReceta>();
            guardado.getReceta().forEach(i -> existentes.put(i.getIngrediente().getId(), i));
            for (ItemReceta item : producto.getReceta()) {
                Long id = item.getIngrediente().getId();
                ItemReceta actual = existentes.remove(id);
                if (actual != null) {
                    actual.setCantidad(item.getCantidad());
                } else {
                    Ingrediente ingrediente = em.find(Ingrediente.class, id);
                    if (ingrediente == null || !ingrediente.isActivo()) {
                        throw new ReglaNegocioException("Un ingrediente de la receta ya no está activo.");
                    }
                    guardado.agregarIngrediente(ingrediente, item.getCantidad());
                }
            }
            guardado.getReceta().removeAll(existentes.values());
            return productoDAO.guardar(em, guardado, guardado.getId() == null);
        });
    }

    public void desactivar(Long id) {
        JPAUtil.transaccionSinResultado(em -> {
            Producto producto = em.find(Producto.class, id, LockModeType.PESSIMISTIC_WRITE);
            if (producto != null) producto.setActivo(false);
        });
    }

    public String adjuntarImagen(Long productoId, Path archivo) {
        var storage = new SupabaseImagenesClient();
        String ruta = storage.subir(productoId, archivo);
        try {
            JPAUtil.transaccionSinResultado(em -> {
                Producto producto = em.find(Producto.class, productoId, LockModeType.PESSIMISTIC_WRITE);
                if (producto == null || !producto.isActivo()) {
                    throw new ReglaNegocioException("El producto ya no está activo.");
                }
                producto.setImagenRuta(ruta);
            });
            return ruta;
        } catch (RuntimeException error) {
            try {
                storage.borrar(ruta);
            } catch (RuntimeException limpieza) {
                error.addSuppressed(limpieza);
            }
            throw error;
        }
    }

    /** Costo de ingredientes de UNA unidad del producto (requiere receta cargada). */
    public static BigDecimal costoUnitario(Producto producto) {
        return producto.getReceta().stream()
                .map(i -> i.getCantidad().multiply(i.getIngrediente().getCostoUnitario()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** Margen de ganancia en porcentaje sobre el precio de venta. */
    public static BigDecimal margenPorcentaje(Producto producto) {
        if (producto.getPrecioVenta().signum() == 0) {
            return BigDecimal.ZERO;
        }
        return producto.getPrecioVenta().subtract(costoUnitario(producto))
                .multiply(BigDecimal.valueOf(100))
                .divide(producto.getPrecioVenta(), 1, RoundingMode.HALF_UP);
    }

    private void validar(Producto p) {
        if (p.getNombre() == null || p.getNombre().isBlank()) {
            throw new ReglaNegocioException("El nombre del producto es obligatorio.");
        }
        if (p.getNombre().length() > 120) {
            throw new ReglaNegocioException("El nombre del producto admite hasta 120 caracteres.");
        }
        if (p.getPrecioVenta() == null || p.getPrecioVenta().signum() < 0) {
            throw new ReglaNegocioException("El precio de venta no puede ser negativo.");
        }
        if (p.getMinutosPreparacion() < 0 || p.getMinutosHorno() < 0) {
            throw new ReglaNegocioException("Los tiempos no pueden ser negativos.");
        }
        if (p.getUnidadesPorHorneada() < 1) {
            throw new ReglaNegocioException("Debe caber al menos una unidad por horneada.");
        }
        if (p.getReceta().isEmpty()) {
            throw new ReglaNegocioException("La receta necesita al menos un ingrediente.");
        }
        Set<Long> vistos = new HashSet<>();
        for (ItemReceta item : p.getReceta()) {
            if (item.getIngrediente() == null || item.getIngrediente().getId() == null) {
                throw new ReglaNegocioException("Seleccione un ingrediente registrado para cada fila.");
            }
            if (item.getCantidad() == null || item.getCantidad().signum() <= 0) {
                throw new ReglaNegocioException("Las cantidades de la receta deben ser mayores que cero.");
            }
            if (!vistos.add(item.getIngrediente().getId())) {
                throw new ReglaNegocioException(item.getIngrediente().getNombre() + " aparece dos veces en la receta.");
            }
        }
    }
}
