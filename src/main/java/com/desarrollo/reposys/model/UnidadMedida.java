package com.desarrollo.reposys.model;

/** Existencias y recetas en unidades base. */
public enum UnidadMedida {
    GRAMO("g"),
    MILILITRO("ml"),
    UNIDAD("u");

    private final String simbolo;

    UnidadMedida(String simbolo) {
        this.simbolo = simbolo;
    }

    public String getSimbolo() {
        return simbolo;
    }

    @Override
    public String toString() {
        return name().charAt(0) + name().substring(1).toLowerCase() + " (" + simbolo + ")";
    }
}
