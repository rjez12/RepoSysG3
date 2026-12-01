package com.desarrollo.reposys.service;

import com.desarrollo.reposys.model.Ingrediente;

import java.math.BigDecimal;

public record RequerimientoIngrediente(Ingrediente ingrediente, BigDecimal requerido, BigDecimal disponible) {

    public BigDecimal faltante() {
        BigDecimal f = requerido.subtract(disponible);
        return f.signum() > 0 ? f : BigDecimal.ZERO;
    }

    public boolean alcanza() {
        return faltante().signum() == 0;
    }

    public BigDecimal costo() {
        return requerido.multiply(ingrediente.getCostoUnitario());
    }
}
