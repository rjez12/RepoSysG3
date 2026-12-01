package com.desarrollo.reposys.service;

import com.desarrollo.reposys.model.Ingrediente;

import java.math.BigDecimal;

public record ItemCompra(Ingrediente ingrediente, BigDecimal requeridoPorPedidos, BigDecimal existencia,
                         BigDecimal cantidadAComprar) {

    public BigDecimal costoEstimado() {
        return cantidadAComprar.multiply(ingrediente.getCostoUnitario());
    }
}
