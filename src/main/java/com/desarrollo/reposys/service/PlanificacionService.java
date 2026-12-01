package com.desarrollo.reposys.service;

import com.desarrollo.reposys.dao.RecursoDAO;
import com.desarrollo.reposys.dao.TareaProduccionDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.*;
import jakarta.persistence.EntityManager;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** Capacidad de producción: reserva de hornos y tareas programadas. */
public class PlanificacionService {

    private final RecursoDAO recursoDAO = new RecursoDAO();
    private final TareaProduccionDAO tareaDAO = new TareaProduccionDAO();
    private final PlanificadorHorario planificador = PlanificadorHorario.porDefecto();

    public List<TareaProduccion> tareasEntre(LocalDateTime desde, LocalDateTime hasta) {
        return JPAUtil.consulta(em -> tareaDAO.listarEntre(em, desde, hasta));
    }

    public void cambiarEstadoTarea(Long tareaId, EstadoTarea estado) {
        JPAUtil.transaccionSinResultado(em -> tareaDAO.buscarPorId(em, tareaId)
                .orElseThrow(() -> new ReglaNegocioException("La tarea no existe."))
                .setEstado(estado));
    }

    /**
     * Propone las tareas (aún sin guardar) para el pedido. Requiere detalles y productos cargados.
     * Se ejecuta dentro de la transacción del llamador.
     */
    ResultadoPlanificacion planificar(EntityManager em, Pedido pedido, LocalDateTime ahora) {
        int minutosPreparacion = 0;
        int minutosHorno = 0;
        for (DetallePedido d : pedido.getDetalles()) {
            int horneadas = d.getProducto().horneadasPara(d.getCantidad());
            minutosPreparacion += d.getProducto().getMinutosPreparacion() * horneadas;
            minutosHorno += d.getProducto().getMinutosHorno() * horneadas;
        }

        if (minutosPreparacion + minutosHorno > planificador.minutosJornada()) {
            return new ResultadoPlanificacion(List.of(), List.of(),
                    "El pedido requiere " + (minutosPreparacion + minutosHorno)
                            + " minutos de trabajo y no cabe en una sola jornada. Divídalo en varios pedidos.");
        }

        List<Recurso> hornos = recursoDAO.listarActivosPorTipo(em, TipoRecurso.HORNO);
        if (minutosHorno > 0 && hornos.isEmpty()) {
            return new ResultadoPlanificacion(List.of(), List.of(), "No hay hornos activos registrados.");
        }
        Map<Long, List<PlanificadorHorario.Intervalo>> ocupacion =
                ocupacionDeHornos(em, hornos, pedido, ahora.minusDays(1), pedido.getFechaEntrega().plusDays(15));

        Optional<PlanificadorHorario.Bloque> bloque = planificador.buscarBloque(
                pedido.getFechaEntrega(), ahora, minutosPreparacion, minutosHorno, ocupacion);

        if (bloque.isEmpty()) {
            List<LocalDateTime> alternativas = planificador.alternativas(
                    pedido.getFechaEntrega(), ahora, minutosPreparacion, minutosHorno, ocupacion, 3);
            return new ResultadoPlanificacion(List.of(), alternativas,
                    planificador.esFeriado(pedido.getFechaEntrega().toLocalDate())
                            ? "La fecha de entrega es un feriado nacional."
                            : "Los hornos están ocupados o no hay tiempo suficiente antes de la entrega.");
        }

        PlanificadorHorario.Bloque b = bloque.get();
        String productos = pedido.getDetalles().stream()
                .map(d -> d.getCantidad() + " x " + d.getProducto().getNombre())
                .collect(Collectors.joining(", "));
        List<TareaProduccion> tareas = new ArrayList<>();
        if (minutosPreparacion > 0) {
            tareas.add(new TareaProduccion(pedido, TipoTarea.PREPARACION, "Preparar " + productos, null,
                    b.inicioPreparacion(), b.inicioHorno()));
        }
        if (minutosHorno > 0) {
            Recurso horno = hornos.stream().filter(h -> h.getId().equals(b.hornoId())).findFirst().orElseThrow();
            tareas.add(new TareaProduccion(pedido, TipoTarea.HORNEADO, "Hornear " + productos, horno,
                    b.inicioHorno(), b.fin()));
        }
        return new ResultadoPlanificacion(tareas, List.of(), "Horario disponible.");
    }

    void eliminarTareasDe(EntityManager em, Long pedidoId) {
        tareaDAO.eliminarPorPedido(em, pedidoId);
    }

    void completarTareasDe(Pedido pedido, EntityManager em) {
        em.createQuery("UPDATE TareaProduccion t SET t.estado = :c WHERE t.pedido.id = :id")
                .setParameter("c", EstadoTarea.COMPLETADA)
                .setParameter("id", pedido.getId())
                .executeUpdate();
    }

    private Map<Long, List<PlanificadorHorario.Intervalo>> ocupacionDeHornos(
            EntityManager em, List<Recurso> hornos, Pedido excluir, LocalDateTime desde, LocalDateTime hasta) {
        Map<Long, List<PlanificadorHorario.Intervalo>> ocupacion = new LinkedHashMap<>();
        hornos.forEach(h -> ocupacion.put(h.getId(), new ArrayList<>()));
        for (TareaProduccion t : tareaDAO.listarEntre(em, desde, hasta)) {
            boolean mismoPedido = excluir.getId() != null && excluir.getId().equals(t.getPedido().getId());
            if (t.getRecurso() != null && t.getEstado() != EstadoTarea.COMPLETADA && !mismoPedido
                    && ocupacion.containsKey(t.getRecurso().getId())) {
                ocupacion.get(t.getRecurso().getId()).add(new PlanificadorHorario.Intervalo(t.getInicio(), t.getFin()));
            }
        }
        return ocupacion;
    }
}
