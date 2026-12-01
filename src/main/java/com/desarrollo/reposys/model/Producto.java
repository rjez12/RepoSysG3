package com.desarrollo.reposys.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.time.OffsetDateTime;

/**
 * Producto que se vende (pastel, docena de galletas...). Su receta indica los
 * ingredientes necesarios para UNA unidad del producto.
 */
@Entity
@Table(name = "productos")
public class Producto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "creado_en", insertable = false, updatable = false)
    private OffsetDateTime creadoEn;

    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private OffsetDateTime actualizadoEn;

    @Column(nullable = false, unique = true, length = 120)
    private String nombre;

    @Column(columnDefinition = "TEXT")
    private String descripcion;

    @Column(name = "imagen_ruta", length = 200)
    private String imagenRuta;

    @Column(name = "precio_venta", nullable = false, precision = 12, scale = 2)
    private BigDecimal precioVenta = BigDecimal.ZERO;

    /** Minutos de preparación (mezcla, armado) por horneada. */
    @Column(name = "minutos_preparacion", nullable = false)
    private int minutosPreparacion;

    /** Minutos que ocupa el horno por horneada. */
    @Column(name = "minutos_horno", nullable = false)
    private int minutosHorno;

    /** Cuántas unidades caben en una horneada. */
    @Column(name = "unidades_por_horneada", nullable = false)
    private int unidadesPorHorneada = 1;

    @Column(nullable = false)
    private boolean activo = true;

    @OneToMany(mappedBy = "producto", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ItemReceta> receta = new ArrayList<>();

    public Producto() {
    }

    public void agregarIngrediente(Ingrediente ingrediente, BigDecimal cantidad) {
        ItemReceta item = new ItemReceta(this, ingrediente, cantidad);
        receta.add(item);
    }

    /** Número de horneadas necesarias para producir {@code cantidad} unidades. */
    public int horneadasPara(int cantidad) {
        int capacidad = Math.max(1, unidadesPorHorneada);
        return (cantidad + capacidad - 1) / capacidad;
    }

    public Long getId() { return id; }
    public OffsetDateTime getCreadoEn() { return creadoEn; }
    public OffsetDateTime getActualizadoEn() { return actualizadoEn; }
    public void setId(Long id) { this.id = id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public String getImagenRuta() { return imagenRuta; }
    public void setImagenRuta(String imagenRuta) { this.imagenRuta = imagenRuta; }
    public BigDecimal getPrecioVenta() { return precioVenta; }
    public void setPrecioVenta(BigDecimal precioVenta) { this.precioVenta = precioVenta; }
    public int getMinutosPreparacion() { return minutosPreparacion; }
    public void setMinutosPreparacion(int minutosPreparacion) { this.minutosPreparacion = minutosPreparacion; }
    public int getMinutosHorno() { return minutosHorno; }
    public void setMinutosHorno(int minutosHorno) { this.minutosHorno = minutosHorno; }
    public int getUnidadesPorHorneada() { return unidadesPorHorneada; }
    public void setUnidadesPorHorneada(int unidadesPorHorneada) { this.unidadesPorHorneada = unidadesPorHorneada; }
    public boolean isActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }
    public List<ItemReceta> getReceta() { return receta; }
    public void setReceta(List<ItemReceta> receta) { this.receta = receta; }

    @Override
    public String toString() {
        return nombre;
    }
}
