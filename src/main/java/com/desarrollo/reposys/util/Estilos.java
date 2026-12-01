package com.desarrollo.reposys.util;

import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.EstadoTarea;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.util.Callback;

/** Piezas visuales reutilizables que dependen de los datos (píldoras de estado). */
public final class Estilos {

    private Estilos() {
    }

    /** Clase CSS de un estado: EN_PRODUCCION → "estado-en_produccion". */
    public static String claseEstado(EstadoPedido estado) {
        return "estado-" + estado.name().toLowerCase();
    }

    public static Label pildoraEstado(EstadoPedido estado) {
        Label pildora = new Label(Formato.estado(estado));
        pildora.getStyleClass().addAll("estado", claseEstado(estado));
        return pildora;
    }

    public static Label pildoraTarea(EstadoTarea estado) {
        Label pildora = new Label(estadoTarea(estado));
        EstadoPedido estilo = switch (estado) {
            case PENDIENTE -> EstadoPedido.PENDIENTE;
            case EN_PROCESO -> EstadoPedido.EN_PRODUCCION;
            case COMPLETADA -> EstadoPedido.LISTO;
        };
        pildora.getStyleClass().addAll("estado", claseEstado(estilo));
        return pildora;
    }

    public static String estadoTarea(EstadoTarea estado) {
        return switch (estado) {
            case PENDIENTE -> "Pendiente";
            case EN_PROCESO -> "En proceso";
            case COMPLETADA -> "Completada";
        };
    }

    /** Celda de tabla que muestra el estado como píldora de color. */
    public static <S> Callback<TableColumn<S, EstadoPedido>, TableCell<S, EstadoPedido>> celdaEstado() {
        return columna -> new TableCell<>() {
            @Override
            protected void updateItem(EstadoPedido estado, boolean vacio) {
                super.updateItem(estado, vacio);
                setText(null);
                setGraphic(vacio || estado == null ? null : pildoraEstado(estado));
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            }
        };
    }
}
