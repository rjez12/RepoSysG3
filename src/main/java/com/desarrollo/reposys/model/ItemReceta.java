package com.desarrollo.reposys.model;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** Ingrediente en unidad base por producto. */
@Entity
@Table(name = "items_receta",
        uniqueConstraints = @UniqueConstraint(columnNames = {"producto_id", "ingrediente_id"}))
public class ItemReceta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "producto_id")
    private Producto producto;

    @ManyToOne(optional = false)
    @JoinColumn(name = "ingrediente_id")
    private Ingrediente ingrediente;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal cantidad;

    public ItemReceta() {
    }

    public ItemReceta(Producto producto, Ingrediente ingrediente, BigDecimal cantidad) {
        this.producto = producto;
        this.ingrediente = ingrediente;
        this.cantidad = cantidad;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }
    public Ingrediente getIngrediente() { return ingrediente; }
    public void setIngrediente(Ingrediente ingrediente) { this.ingrediente = ingrediente; }
    public BigDecimal getCantidad() { return cantidad; }
    public void setCantidad(BigDecimal cantidad) { this.cantidad = cantidad; }
}
