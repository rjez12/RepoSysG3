package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.model.*;
import com.desarrollo.reposys.service.PlanificacionService;
import com.desarrollo.reposys.service.RecursoService;
import com.desarrollo.reposys.util.Alertas;
import com.desarrollo.reposys.util.Estilos;
import com.desarrollo.reposys.util.Formato;
import com.desarrollo.reposys.util.Tareas;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.util.StringConverter;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public class PlanificacionController {
    @FXML private DatePicker fecha;
    @FXML private CheckBox semana;
    @FXML private ComboBox<Recurso> horno;
    @FXML private ComboBox<EstadoTarea> estado;
    @FXML private TableView<TareaProduccion> agenda;
    @FXML private TableColumn<TareaProduccion, String> inicio, fin, pedido, tarea, recurso;
    @FXML private TableColumn<TareaProduccion, EstadoTarea> situacion;
    @FXML private TableView<Recurso> recursos;
    @FXML private TableColumn<Recurso, String> nombre, activo;
    @FXML private TextField nuevoHorno;
    @FXML private Button actualizar, cambiar, agregar, desactivar;

    private final PlanificacionService planificacion = new PlanificacionService();
    private final RecursoService inventario = new RecursoService();

    @FXML private void initialize() {
        inicio.setCellValueFactory(c -> texto(Formato.fechaHora(c.getValue().getInicio())));
        fin.setCellValueFactory(c -> texto(Formato.fechaHora(c.getValue().getFin())));
        pedido.setCellValueFactory(c -> texto("#" + c.getValue().getPedido().getId()));
        tarea.setCellValueFactory(c -> texto(c.getValue().getDescripcion()));
        recurso.setCellValueFactory(c -> texto(c.getValue().getRecurso() == null
                ? "Preparación" : c.getValue().getRecurso().getNombre()));
        situacion.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getEstado()));
        situacion.setCellFactory(columna -> new TableCell<>() {
            @Override
            protected void updateItem(EstadoTarea item, boolean vacio) {
                super.updateItem(item, vacio);
                setGraphic(vacio || item == null ? null : Estilos.pildoraTarea(item));
            }
        });
        nombre.setCellValueFactory(c -> texto(c.getValue().getNombre()));
        activo.setCellValueFactory(c -> texto(c.getValue().isActivo() ? "Activo" : "Inactivo"));
        estado.getItems().setAll(EstadoTarea.values());
        estado.setConverter(new StringConverter<>() {
            @Override public String toString(EstadoTarea valor) { return valor == null ? "" : Estilos.estadoTarea(valor); }
            @Override public EstadoTarea fromString(String valor) { return null; }
        });
        agenda.getSelectionModel().selectedItemProperty().addListener((obs, anterior, actual) ->
                estado.setValue(actual == null ? null : actual.getEstado()));
        fecha.setValue(LocalDate.now());
        refrescar();
    }

    @FXML private void refrescar() {
        LocalDate dia = fecha.getValue();
        if (dia == null || actualizar.isDisabled()) return;
        Recurso filtro = horno.getValue();
        int dias = semana.isSelected() ? 7 : 1;
        ejecutar(() -> {
            var tareas = planificacion.tareasEntre(dia.atStartOfDay(), dia.plusDays(dias).atStartOfDay());
            return new Datos(tareas, inventario.listar());
        }, datos -> {
            var hornos = datos.recursos().stream().filter(r -> r.getTipo() == TipoRecurso.HORNO).toList();
            recursos.getItems().setAll(hornos);
            horno.getItems().setAll(hornos);
            horno.setValue(hornos.stream().filter(r -> filtro != null && Objects.equals(r.getId(), filtro.getId()))
                    .findFirst().orElse(null));
            agenda.getItems().setAll(datos.tareas().stream().filter(t -> filtro == null
                    || t.getRecurso() != null && Objects.equals(t.getRecurso().getId(), filtro.getId())).toList());
        });
    }

    @FXML private void todos() {
        if (actualizar.isDisabled()) return;
        horno.setValue(null);
        refrescar();
    }

    @FXML private void cambiarEstado() {
        var seleccion = agenda.getSelectionModel().getSelectedItem();
        EstadoTarea nuevoEstado = estado.getValue();
        if (seleccion == null || nuevoEstado == null || actualizar.isDisabled()) return;
        ejecutar(() -> {
            planificacion.cambiarEstadoTarea(seleccion.getId(), nuevoEstado);
            return null;
        }, ignorado -> refrescar());
    }

    @FXML private void agregarHorno() {
        if (actualizar.isDisabled()) return;
        Recurso nuevo = new Recurso(nuevoHorno.getText().trim(), TipoRecurso.HORNO);
        ejecutar(() -> inventario.guardar(nuevo), guardado -> {
            nuevoHorno.clear();
            refrescar();
        });
    }

    @FXML private void desactivarHorno() {
        Recurso seleccionado = recursos.getSelectionModel().getSelectedItem();
        if (seleccionado == null || !seleccionado.isActivo() || actualizar.isDisabled()) return;
        ejecutar(() -> {
            seleccionado.setActivo(false);
            try {
                return inventario.guardar(seleccionado);
            } catch (RuntimeException error) {
                seleccionado.setActivo(true);
                throw error;
            }
        }, guardado -> refrescar());
    }

    private <T> void ejecutar(java.util.concurrent.Callable<T> trabajo, java.util.function.Consumer<T> listo) {
        ocupado(true);
        Tareas.enSegundoPlano("planificacion", trabajo, dato -> {
            ocupado(false);
            listo.accept(dato);
        }, error -> {
            ocupado(false);
            Alertas.error(error);
        });
    }

    private void ocupado(boolean valor) {
        for (Button boton : List.of(actualizar, cambiar, agregar, desactivar)) boton.setDisable(valor);
    }

    private ReadOnlyStringWrapper texto(String texto) {
        return new ReadOnlyStringWrapper(texto);
    }

    private record Datos(List<TareaProduccion> tareas, List<Recurso> recursos) {}
}
