package com.desarrollo.reposys.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "tareas_produccion",
        indexes = @Index(name = "idx_tarea_recurso_horario", columnList = "recurso_id, inicio, fin"))
public class TareaProduccion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pedido_id")
    private Pedido pedido;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoTarea tipo;

    @Column(nullable = false, length = 200)
    private String descripcion;

    /** Null si la tarea no ocupa un recurso compartido. */
    @ManyToOne
    @JoinColumn(name = "recurso_id")
    private Recurso recurso;

    @Column(nullable = false)
    private LocalDateTime inicio;

    @Column(nullable = false)
    private LocalDateTime fin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoTarea estado = EstadoTarea.PENDIENTE;

    public TareaProduccion() {
    }

    public TareaProduccion(Pedido pedido, TipoTarea tipo, String descripcion, Recurso recurso,
                           LocalDateTime inicio, LocalDateTime fin) {
        this.pedido = pedido;
        this.tipo = tipo;
        this.descripcion = descripcion;
        this.recurso = recurso;
        this.inicio = inicio;
        this.fin = fin;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Pedido getPedido() { return pedido; }
    public void setPedido(Pedido pedido) { this.pedido = pedido; }
    public TipoTarea getTipo() { return tipo; }
    public void setTipo(TipoTarea tipo) { this.tipo = tipo; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public Recurso getRecurso() { return recurso; }
    public void setRecurso(Recurso recurso) { this.recurso = recurso; }
    public LocalDateTime getInicio() { return inicio; }
    public void setInicio(LocalDateTime inicio) { this.inicio = inicio; }
    public LocalDateTime getFin() { return fin; }
    public void setFin(LocalDateTime fin) { this.fin = fin; }
    public EstadoTarea getEstado() { return estado; }
    public void setEstado(EstadoTarea estado) { this.estado = estado; }
}
