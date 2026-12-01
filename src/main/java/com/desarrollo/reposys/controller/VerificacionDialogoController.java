package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.ReposysApplication;
import com.desarrollo.reposys.model.TareaProduccion;
import com.desarrollo.reposys.service.PedidoService;
import com.desarrollo.reposys.service.RequerimientoIngrediente;
import com.desarrollo.reposys.service.VerificacionPedido;
import com.desarrollo.reposys.util.Alertas;
import com.desarrollo.reposys.util.Formato;
import javafx.beans.property.SimpleStringProperty;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Diálogo «Verificar y confirmar»: muestra ingredientes requeridos frente a existencias,
 * costo y ganancia estimada, y el horario de producción propuesto. Si el horno no alcanza,
 * ofrece las fechas de entrega alternativas. Sólo permite confirmar si todo cuadra.
 */
public class VerificacionDialogoController {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    @FXML private Label lblVeredicto;
    @FXML private Label lblTotal;
    @FXML private Label lblCosto;
    @FXML private Label lblGanancia;
    @FXML private TableView<RequerimientoIngrediente> tablaIngredientes;
    @FXML private TableColumn<RequerimientoIngrediente, String> colIngrediente;
    @FXML private TableColumn<RequerimientoIngrediente, String> colRequerido;
    @FXML private TableColumn<RequerimientoIngrediente, String> colDisponible;
    @FXML private TableColumn<RequerimientoIngrediente, String> colFaltante;
    @FXML private Label lblPlanificacion;
    @FXML private TableView<TareaProduccion> tablaTareas;
    @FXML private TableColumn<TareaProduccion, String> colTarea;
    @FXML private TableColumn<TareaProduccion, String> colRecurso;
    @FXML private TableColumn<TareaProduccion, String> colHorario;
    @FXML private javafx.scene.layout.VBox boxAlternativas;
    @FXML private ListView<LocalDateTime> listaAlternativas;
    @FXML private Button btnUsarFecha;

    private PedidoService servicio;
    private VerificacionPedido verificacion;
    private Node botonConfirmar;
    /** true si el pedido cambió (se reprogramó o se confirmó): Pedidos debe recargar. */
    private boolean huboCambios;

    /** Muestra el resultado de la verificación. Devuelve true si el pedido cambió. */
    public static boolean mostrar(Window duenio, VerificacionPedido verificacion, PedidoService servicio) {
        try {
            FXMLLoader loader = new FXMLLoader(ReposysApplication.class.getResource("views/verificacion-dialogo.fxml"));
            Parent contenido = loader.load();
            VerificacionDialogoController c = loader.getController();
            c.servicio = servicio;
            c.configurar();

            Dialog<Boolean> dialogo = new Dialog<>();
            dialogo.initOwner(duenio);
            dialogo.setTitle("Verificar pedido");
            dialogo.setHeaderText("Verificar y confirmar el pedido #" + verificacion.pedidoId());
            DialogPane panel = dialogo.getDialogPane();
            panel.getStylesheets().add(ReposysApplication.class.getResource("css/estilos.css").toExternalForm());
            panel.setContent(contenido);
            ButtonType confirmar = new ButtonType("Confirmar pedido", ButtonBar.ButtonData.OK_DONE);
            ButtonType cerrar = new ButtonType("Cerrar", ButtonBar.ButtonData.CANCEL_CLOSE);
            panel.getButtonTypes().addAll(confirmar, cerrar);
            c.botonConfirmar = panel.lookupButton(confirmar);

            // Confirma antes de cerrar; si el servicio lo rechaza (otro pedido tomó el horno, etc.)
            // se muestra el motivo, se vuelve a verificar y el diálogo queda abierto.
            c.botonConfirmar.addEventFilter(ActionEvent.ACTION, e -> {
                try {
                    servicio.confirmar(c.verificacion.pedidoId());
                    c.huboCambios = true;
                } catch (Exception ex) {
                    Alertas.error(ex);
                    c.reverificar();
                    e.consume();
                }
            });
            dialogo.setResultConverter(b -> c.huboCambios);
            c.mostrarResultado(verificacion);
            return dialogo.showAndWait().orElse(c.huboCambios);
        } catch (Exception e) {
            Alertas.error(e);
            return false;
        }
    }

    private void configurar() {
        colIngrediente.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().ingrediente().getNombre()));
        colRequerido.setCellValueFactory(c -> new SimpleStringProperty(cantidad(c.getValue(), c.getValue().requerido())));
        colDisponible.setCellValueFactory(c -> new SimpleStringProperty(cantidad(c.getValue(), c.getValue().disponible())));
        colFaltante.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().alcanza() ? "—" : cantidad(c.getValue(), c.getValue().faltante())));
        // Faltantes en rojo, igual que Ingredientes bajo mínimo
        tablaIngredientes.setRowFactory(t -> new TableRow<>() {
            @Override
            protected void updateItem(RequerimientoIngrediente r, boolean vacio) {
                super.updateItem(r, vacio);
                getStyleClass().remove("fila-alerta");
                if (!vacio && r != null && !r.alcanza()) {
                    getStyleClass().add("fila-alerta");
                }
            }
        });
        tablaIngredientes.setPlaceholder(new Label("Los productos de este pedido no tienen receta registrada."));

        colTarea.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDescripcion()));
        colRecurso.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getRecurso() == null ? "—" : c.getValue().getRecurso().getNombre()));
        colHorario.setCellValueFactory(c -> new SimpleStringProperty(Formato.fechaHora(c.getValue().getInicio())
                + " – " + HORA.format(c.getValue().getFin())));
        tablaTareas.setPlaceholder(new Label("No hay horario disponible antes de la entrega."));

        listaAlternativas.setCellFactory(l -> new ListCell<>() {
            @Override
            protected void updateItem(LocalDateTime t, boolean vacio) {
                super.updateItem(t, vacio);
                setText(vacio || t == null ? null : Formato.entrega(t) + "   (" + Formato.fechaHora(t) + ")");
            }
        });
        btnUsarFecha.disableProperty().bind(listaAlternativas.getSelectionModel().selectedItemProperty().isNull());
    }

    private void mostrarResultado(VerificacionPedido v) {
        this.verificacion = v;
        lblTotal.setText(Formato.cordobas(v.total()));
        lblCosto.setText(Formato.cordobas(v.costoEstimado()));
        String margen = v.total().signum() > 0
                ? "  (" + v.gananciaEstimada().multiply(BigDecimal.valueOf(100))
                        .divide(v.total(), 0, RoundingMode.HALF_UP) + " %)"
                : "";
        lblGanancia.setText(Formato.cordobas(v.gananciaEstimada()) + margen);

        tablaIngredientes.getItems().setAll(v.requerimientos());
        tablaTareas.getItems().setAll(v.planificacion().tareas());

        boolean hayHorario = v.planificacion().tieneHorario();
        lblPlanificacion.setText(hayHorario
                ? "El pedido cabe en el horario del taller antes de la entrega."
                : v.planificacion().mensaje());
        boolean conAlternativas = !hayHorario && !v.planificacion().alternativas().isEmpty();
        listaAlternativas.getItems().setAll(v.planificacion().alternativas());
        boxAlternativas.setVisible(conAlternativas);
        boxAlternativas.setManaged(conAlternativas);

        lblVeredicto.getStyleClass().removeAll("veredicto-ok", "veredicto-alerta");
        if (v.puedeConfirmar()) {
            lblVeredicto.setText("Todo listo: hay ingredientes suficientes y horario de producción.");
            lblVeredicto.getStyleClass().add("veredicto-ok");
        } else {
            StringBuilder motivo = new StringBuilder("No se puede confirmar todavía:");
            if (!v.faltantes().isEmpty()) {
                motivo.append(" faltan ").append(v.faltantes().size())
                        .append(v.faltantes().size() == 1 ? " ingrediente" : " ingredientes").append(".");
            }
            if (!hayHorario) {
                motivo.append(" el taller no tiene horario antes de la entrega.");
            }
            lblVeredicto.setText(motivo.toString());
            lblVeredicto.getStyleClass().add("veredicto-alerta");
        }
        if (botonConfirmar != null) {
            botonConfirmar.setDisable(!v.puedeConfirmar());
        }
    }

    @FXML
    private void usarAlternativa() {
        LocalDateTime nueva = listaAlternativas.getSelectionModel().getSelectedItem();
        if (nueva == null || !Alertas.confirmar("¿Cambiar la entrega del pedido #" + verificacion.pedidoId()
                + " a " + Formato.fechaHora(nueva) + "?")) {
            return;
        }
        try {
            servicio.reprogramarEntrega(verificacion.pedidoId(), nueva);
            huboCambios = true;
            reverificar();
        } catch (Exception e) {
            Alertas.error(e);
        }
    }

    private void reverificar() {
        try {
            mostrarResultado(servicio.verificar(verificacion.pedidoId()));
        } catch (Exception e) {
            Alertas.error(e);
        }
    }

    private static String cantidad(RequerimientoIngrediente r, BigDecimal valor) {
        return Formato.cantidad(valor) + " " + r.ingrediente().getUnidad().getSimbolo();
    }
}
