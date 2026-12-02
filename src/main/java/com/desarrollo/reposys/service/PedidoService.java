package com.desarrollo.reposys.service;

import com.desarrollo.reposys.dao.PedidoDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.*;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Cancelar un pedido confirmado devuelve los insumos. */
public class PedidoService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final PedidoDAO pedidoDAO = new PedidoDAO();
    private final InventarioService inventario = new InventarioService();
    private final PlanificacionService planificacion = new PlanificacionService();

    public Pedido registrar(Pedido pedido) {
        validarNuevo(pedido);
        return JPAUtil.transaccion(em -> {
            pedido.setCliente(em.find(Cliente.class, pedido.getCliente().getId()));
            for (DetallePedido d : pedido.getDetalles()) {
                d.setPedido(pedido);
                d.setProducto(em.find(Producto.class, d.getProducto().getId()));
            }
            pedido.setEstado(EstadoPedido.PENDIENTE);
            pedido.setFechaRegistro(LocalDateTime.now());
            em.persist(pedido);
            return pedido;
        });
    }

    /** Solo se editan pedidos pendientes. */
    public Pedido actualizar(Pedido datos) {
        if (datos.getId() == null) {
            throw new ReglaNegocioException("El pedido aún no ha sido registrado.");
        }
        validarNuevo(datos);
        return JPAUtil.transaccion(em -> {
            Pedido pedido = cargar(em, datos.getId());
            if (pedido.getEstado() != EstadoPedido.PENDIENTE) {
                throw new ReglaNegocioException("Sólo se pueden editar pedidos pendientes.");
            }
            BigDecimal nuevoTotal = datos.getTotal();
            if (nuevoTotal.compareTo(pedido.getTotalPagado()) < 0) {
                throw new ReglaNegocioException("El nuevo total (C$ " + nuevoTotal
                        + ") es menor que lo ya pagado (C$ " + pedido.getTotalPagado() + ").");
            }
            pedido.setCliente(em.find(Cliente.class, datos.getCliente().getId()));
            pedido.setFechaEntrega(datos.getFechaEntrega());
            pedido.setNotas(datos.getNotas());
            pedido.getDetalles().clear();
            for (DetallePedido d : datos.getDetalles()) {
                Producto producto = em.find(Producto.class, d.getProducto().getId());
                pedido.getDetalles().add(new DetallePedido(pedido, producto, d.getCantidad(),
                        d.getPrecioUnitario(), d.getPersonalizacion()));
            }
            return pedido;
        });
    }

    public List<ResumenPedido> listar(Collection<EstadoPedido> estados) {
        return JPAUtil.consulta(em -> {
            List<Pedido> pedidos = pedidoDAO.listarPorEstados(em, estados);
            Map<Long, String> descripciones = describirProductos(em, pedidos);
            Map<Long, String> personalizaciones = describirPersonalizaciones(em, pedidos);
            return pedidos.stream()
                    .map(p -> new ResumenPedido(p.getId(), p.getCliente().getNombre(),
                            descripciones.getOrDefault(p.getId(), "Sin productos"), p.getFechaEntrega(),
                            p.getEstado(), p.getTotal(), p.getTotalPagado(), p.getSaldo(),
                            personalizaciones.get(p.getId()), p.getNotas()))
                    .toList();
        });
    }

    /** "Producto: texto" por cada línea personalizada del pedido (lo que pidió el cliente). */
    private Map<Long, String> describirPersonalizaciones(EntityManager em, List<Pedido> pedidos) {
        if (pedidos.isEmpty()) {
            return Map.of();
        }
        List<Object[]> filas = em.createQuery("""
                        SELECT d.pedido.id, d.producto.nombre, d.personalizacion FROM DetallePedido d
                        WHERE d.pedido.id IN :ids AND d.personalizacion IS NOT NULL ORDER BY d.id""", Object[].class)
                .setParameter("ids", pedidos.stream().map(Pedido::getId).toList())
                .getResultList();
        Map<Long, String> resultado = new HashMap<>();
        for (Object[] f : filas) {
            String texto = ((String) f[2]).strip();
            if (texto.isEmpty()) continue;
            resultado.merge((Long) f[0], f[1] + ": " + texto, (a, b) -> a + "\n" + b);
        }
        return resultado;
    }

    private Map<Long, String> describirProductos(EntityManager em, List<Pedido> pedidos) {
        if (pedidos.isEmpty()) {
            return Map.of();
        }
        List<Object[]> filas = em.createQuery("""
                        SELECT d.pedido.id, d.producto.nombre, d.cantidad FROM DetallePedido d
                        WHERE d.pedido.id IN :ids ORDER BY d.id""", Object[].class)
                .setParameter("ids", pedidos.stream().map(Pedido::getId).toList())
                .getResultList();
        Map<Long, List<Object[]>> porPedido = new LinkedHashMap<>();
        for (Object[] f : filas) {
            porPedido.computeIfAbsent((Long) f[0], k -> new ArrayList<>()).add(f);
        }
        Map<Long, String> resultado = new HashMap<>();
        porPedido.forEach((id, lineas) -> {
            Object[] primera = lineas.get(0);
            int cantidad = ((Number) primera[2]).intValue();
            String texto = (cantidad > 1 ? cantidad + " × " : "") + primera[1];
            if (lineas.size() > 1) {
                texto += " y " + (lineas.size() - 1) + " más";
            }
            resultado.put(id, texto);
        });
        return resultado;
    }

    public List<ResumenPedido> listarPendientes() {
        return listar(List.of(EstadoPedido.PENDIENTE, EstadoPedido.CONFIRMADO,
                EstadoPedido.EN_PRODUCCION, EstadoPedido.LISTO));
    }

    /** Pedido con detalles, recetas y pagos cargados (para mostrar el detalle). */
    public Pedido buscarCompleto(Long id) {
        return JPAUtil.consulta(em -> cargar(em, id));
    }

    /** Revisa insumos y horario SIN modificar nada. */
    public VerificacionPedido verificar(Long pedidoId) {
        return JPAUtil.consulta(em -> verificar(em, cargar(em, pedidoId)));
    }

    /** Requiere insumos y horario disponibles. */
    public VerificacionPedido confirmar(Long pedidoId) {
        return JPAUtil.transaccion(em -> {
            Pedido pedido = cargar(em, pedidoId);
            if (pedido.getEstado() != EstadoPedido.PENDIENTE) {
                throw new ReglaNegocioException("Sólo se pueden confirmar pedidos pendientes.");
            }
            VerificacionPedido v = verificar(em, pedido);
            if (!v.faltantes().isEmpty()) {
                throw new ReglaNegocioException("Faltan ingredientes: " + v.faltantes().stream()
                        .map(r -> r.ingrediente().getNombre() + " (" + r.faltante().stripTrailingZeros().toPlainString()
                                + " " + r.ingrediente().getUnidad().getSimbolo() + ")")
                        .collect(Collectors.joining(", ")));
            }
            if (!v.planificacion().tieneHorario()) {
                String alternativas = v.planificacion().alternativas().isEmpty()
                        ? "No se encontraron horarios alternativos."
                        : "Horarios de entrega posibles: " + v.planificacion().alternativas().stream()
                                .map(FMT::format).collect(Collectors.joining(", "));
                throw new ReglaNegocioException(v.planificacion().mensaje() + "\n" + alternativas);
            }
            inventario.descontar(em, v.requerimientos());
            v.planificacion().tareas().forEach(em::persist);
            pedido.setEstado(EstadoPedido.CONFIRMADO);
            return v;
        });
    }

    public void reprogramarEntrega(Long pedidoId, LocalDateTime nuevaEntrega) {
        if (nuevaEntrega == null || nuevaEntrega.isBefore(LocalDateTime.now())) {
            throw new ReglaNegocioException("La nueva fecha de entrega debe ser futura.");
        }
        JPAUtil.transaccionSinResultado(em -> {
            Pedido p = em.find(Pedido.class, pedidoId);
            if (p.getEstado() != EstadoPedido.PENDIENTE) {
                throw new ReglaNegocioException("Sólo se reprograman pedidos pendientes.");
            }
            p.setFechaEntrega(nuevaEntrega);
        });
    }

    public void cambiarEstado(Long pedidoId, EstadoPedido nuevo) {
        if (nuevo == EstadoPedido.CONFIRMADO) {
            confirmar(pedidoId);
            return;
        }
        JPAUtil.transaccionSinResultado(em -> {
            Pedido pedido = cargar(em, pedidoId);
            EstadoPedido actual = pedido.getEstado();
            if (!actual.puedePasarA(nuevo)) {
                throw new ReglaNegocioException("No se puede pasar de " + actual + " a " + nuevo + ".");
            }
            switch (nuevo) {
                case CANCELADO -> {
                    if (actual == EstadoPedido.CONFIRMADO) {
                        inventario.devolver(em, inventario.calcularRequerimientos(List.of(pedido)));
                    }
                    planificacion.eliminarTareasDe(em, pedido.getId());
                }
                case LISTO -> planificacion.completarTareasDe(pedido, em);
                case ENTREGADO -> {
                    if (pedido.getSaldo().signum() > 0) {
                        throw new ReglaNegocioException("El pedido tiene saldo pendiente de C$ "
                                + pedido.getSaldo() + ". Registre el pago antes de entregarlo.");
                    }
                }
                default -> { }
            }
            pedido.setEstado(nuevo);
        });
    }

    private VerificacionPedido verificar(EntityManager em, Pedido pedido) {
        List<RequerimientoIngrediente> req = inventario.calcularRequerimientos(List.of(pedido));
        BigDecimal costo = req.stream().map(RequerimientoIngrediente::costo).reduce(BigDecimal.ZERO, BigDecimal::add);
        ResultadoPlanificacion plan = planificacion.planificar(em, pedido, LocalDateTime.now());
        return new VerificacionPedido(pedido.getId(), pedido.getTotal(), costo, req, plan);
    }

    private Pedido cargar(EntityManager em, Long id) {
        return pedidoDAO.buscarCompleto(em, id)
                .orElseThrow(() -> new ReglaNegocioException("El pedido #" + id + " no existe."));
    }

    private void validarNuevo(Pedido p) {
        if (p.getCliente() == null || p.getCliente().getId() == null) {
            throw new ReglaNegocioException("Seleccione un cliente.");
        }
        if (p.getFechaEntrega() == null || p.getFechaEntrega().isBefore(LocalDateTime.now())) {
            throw new ReglaNegocioException("La fecha de entrega debe ser futura.");
        }
        if (p.getDetalles().isEmpty()) {
            throw new ReglaNegocioException("Agregue al menos un producto al pedido.");
        }
        for (DetallePedido d : p.getDetalles()) {
            if (d.getCantidad() <= 0) {
                throw new ReglaNegocioException("Las cantidades deben ser mayores que cero.");
            }
        }
    }
}
