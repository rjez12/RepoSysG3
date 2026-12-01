package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.ReposysApplication;
import com.desarrollo.reposys.model.Cliente;
import com.desarrollo.reposys.model.DetallePedido;
import com.desarrollo.reposys.model.Pedido;
import com.desarrollo.reposys.model.Producto;
import com.desarrollo.reposys.service.PedidoService;
import com.desarrollo.reposys.service.ReglaNegocioException;
import com.desarrollo.reposys.util.Alertas;
import com.desarrollo.reposys.util.Formato;
import javafx.beans.property.SimpleStringProperty;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.stage.Screen;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/**
 * Diálogo modal para registrar o editar un pedido (IL1.3: caja de diálogo).
 * Valida y guarda al pulsar «Guardar»: si el servicio rechaza los datos, el diálogo
 * sigue abierto con lo escrito para que el usuario corrija.
 */
public class PedidoDialogoController {

    private static final LocalTime APERTURA = LocalTime.of(7, 0);
    private static final LocalTime CIERRE = LocalTime.of(18, 0);
    private static final int MAX_CANTIDAD = 500;

    @FXML private ComboBox<Cliente> cmbCliente;
    @FXML private DatePicker dpFecha;
    @FXML private ComboBox<LocalTime> cmbHora;
    @FXML private ComboBox<Producto> cmbProducto;
    @FXML private Spinner<Integer> spCantidad;
    @FXML private TextField txtPersonalizacion;
    @FXML private TableView<DetallePedido> tablaDetalles;
    @FXML private TableColumn<DetallePedido, String> colProducto;
    @FXML private TableColumn<DetallePedido, String> colCantidad;
    @FXML private TableColumn<DetallePedido, String> colPrecio;
    @FXML private TableColumn<DetallePedido, String> colSubtotal;
    @FXML private TableColumn<DetallePedido, String> colPersonalizacion;
    @FXML private Button btnQuitar;
    @FXML private Label lblTotal;
    @FXML private TextArea txtNotas;

    private Pedido existente;

    @FXML
    private void initialize() {
        spCantidad.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, MAX_CANTIDAD, 1));
    }

    /**
     * Muestra el diálogo y devuelve el id del pedido guardado, o vacío si se canceló.
     *
     * @param existente pedido completo a editar, o null para uno nuevo
     */
    public static Optional<Long> mostrar(Window duenio, List<Cliente> clientes, List<Producto> productos,
                                         Pedido existente, PedidoService servicio) {
        try {
            FXMLLoader loader = new FXMLLoader(ReposysApplication.class.getResource("views/pedido-dialogo.fxml"));
            Parent contenido = loader.load();
            PedidoDialogoController c = loader.getController();
            c.preparar(clientes, productos, existente);

            Dialog<Long> dialogo = new Dialog<>();
            dialogo.initOwner(duenio);
            dialogo.setResizable(true);
            dialogo.setTitle(existente == null ? "Nuevo pedido" : "Editar pedido");
            dialogo.setHeaderText(existente == null ? "Nuevo pedido" : "Editar pedido #" + existente.getId());
            DialogPane panel = dialogo.getDialogPane();
            panel.getStylesheets().add(ReposysApplication.class.getResource("css/estilos.css").toExternalForm());
            Screen pantalla = Screen.getScreensForRectangle(duenio.getX(), duenio.getY(),
                            duenio.getWidth(), duenio.getHeight()).stream()
                    .findFirst().orElse(Screen.getPrimary());
            ScrollPane formulario = new ScrollPane(contenido);
            formulario.getStyleClass().add("formulario-scroll");
            formulario.setFitToWidth(true);
            formulario.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            formulario.setPrefViewportWidth(Math.min(660, pantalla.getVisualBounds().getWidth() - 80));
            formulario.setPrefViewportHeight(Math.min(580, pantalla.getVisualBounds().getHeight() - 166));
            panel.setContent(formulario);
            ButtonType guardar = new ButtonType("Guardar", ButtonBar.ButtonData.OK_DONE);
            panel.getButtonTypes().addAll(guardar, ButtonType.CANCEL);

            Long[] guardado = new Long[1];
            // Se guarda antes de cerrar; si falla, consume el evento y el diálogo queda abierto.
            panel.lookupButton(guardar).addEventFilter(ActionEvent.ACTION, e -> {
                try {
                    guardado[0] = c.guardar(servicio);
                } catch (Exception ex) {
                    Alertas.error(ex);
                    e.consume();
                }
            });
            dialogo.setResultConverter(b -> b == guardar ? guardado[0] : null);
            dialogo.setOnShown(e -> c.cmbCliente.requestFocus());
            return dialogo.showAndWait();
        } catch (Exception e) {
            Alertas.error(e);
            return Optional.empty();
        }
    }

    private void preparar(List<Cliente> clientes, List<Producto> productos, Pedido existente) {
        this.existente = existente;

        cmbCliente.getItems().setAll(clientes);
        cmbProducto.getItems().setAll(productos);
        cmbProducto.setConverter(convertidor(p -> p.getNombre() + "  ·  " + Formato.cordobas(p.getPrecioVenta())));
        for (LocalTime h = APERTURA; !h.isAfter(CIERRE); h = h.plusMinutes(30)) {
            cmbHora.getItems().add(h);
        }
        dpFecha.setDayCellFactory(d -> new DateCell() {
            @Override
            public void updateItem(LocalDate fecha, boolean vacio) {
                super.updateItem(fecha, vacio);
                setDisable(vacio || fecha.isBefore(LocalDate.now()));
            }
        });

        colProducto.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProducto().getNombre()));
        colCantidad.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getCantidad())));
        colPrecio.setCellValueFactory(c -> new SimpleStringProperty(Formato.cordobas(c.getValue().getPrecioUnitario())));
        colSubtotal.setCellValueFactory(c -> new SimpleStringProperty(Formato.cordobas(c.getValue().getSubtotal())));
        colPersonalizacion.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getPersonalizacion() == null ? "" : c.getValue().getPersonalizacion()));
        tablaDetalles.setPlaceholder(new Label("Agregue al menos un producto."));
        btnQuitar.disableProperty().bind(tablaDetalles.getSelectionModel().selectedItemProperty().isNull());

        if (existente == null) {
            dpFecha.setValue(LocalDate.now().plusDays(1));
            cmbHora.setValue(LocalTime.of(10, 0));
        } else {
            // Las instancias del combo son otras: se busca el cliente por id
            clientes.stream().filter(cl -> cl.getId().equals(existente.getCliente().getId()))
                    .findFirst().ifPresent(cmbCliente::setValue);
            dpFecha.setValue(existente.getFechaEntrega().toLocalDate());
            LocalTime hora = existente.getFechaEntrega().toLocalTime();
            if (!cmbHora.getItems().contains(hora)) {
                cmbHora.getItems().add(hora);
                cmbHora.getItems().sort(null);
            }
            cmbHora.setValue(hora);
            txtNotas.setText(existente.getNotas());
            // Copias: lo que se edite aquí no toca el pedido original hasta guardar
            for (DetallePedido d : existente.getDetalles()) {
                tablaDetalles.getItems().add(new DetallePedido(null, d.getProducto(), d.getCantidad(),
                        d.getPrecioUnitario(), d.getPersonalizacion()));
            }
        }
        actualizarTotal();
    }

    @FXML
    private void agregarProducto() {
        Producto producto = cmbProducto.getValue();
        if (producto == null) {
            Alertas.advertencia("Seleccione un producto.");
            return;
        }
        int cantidad;
        try {
            cantidad = Integer.parseInt(spCantidad.getEditor().getText().strip());
        } catch (NumberFormatException e) {
            cantidad = 0;
        }
        if (cantidad < 1 || cantidad > MAX_CANTIDAD) {
            Alertas.advertencia("Ingrese una cantidad entera entre 1 y " + MAX_CANTIDAD + ".");
            spCantidad.getEditor().requestFocus();
            return;
        }
        String personalizacion = txtPersonalizacion.getText() == null || txtPersonalizacion.getText().isBlank()
                ? null : txtPersonalizacion.getText().trim();
        tablaDetalles.getItems().add(new DetallePedido(null, producto, cantidad,
                producto.getPrecioVenta(), personalizacion));
        cmbProducto.setValue(null);
        spCantidad.getValueFactory().setValue(1);
        spCantidad.getEditor().setText("1");
        txtPersonalizacion.clear();
        actualizarTotal();
        cmbProducto.requestFocus();
    }

    @FXML
    private void quitarProducto() {
        DetallePedido d = tablaDetalles.getSelectionModel().getSelectedItem();
        if (d != null) {
            tablaDetalles.getItems().remove(d);
            actualizarTotal();
        }
    }

    private void actualizarTotal() {
        lblTotal.setText(Formato.cordobas(tablaDetalles.getItems().stream()
                .map(DetallePedido::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add)));
    }

    /** Arma el pedido con lo escrito y lo envía al servicio, que valida las reglas de negocio. */
    private Long guardar(PedidoService servicio) {
        try {
            dpFecha.commitValue();
        } catch (java.time.format.DateTimeParseException e) {
            throw new ReglaNegocioException("Escriba una fecha de entrega válida o selecciónela en el calendario.");
        }
        if (dpFecha.getValue() == null || cmbHora.getValue() == null) {
            throw new ReglaNegocioException("Indique la fecha y la hora de entrega.");
        }
        Pedido pedido = new Pedido();
        pedido.setId(existente == null ? null : existente.getId());
        pedido.setCliente(cmbCliente.getValue());
        pedido.setFechaEntrega(LocalDateTime.of(dpFecha.getValue(), cmbHora.getValue()));
        pedido.setNotas(txtNotas.getText() == null || txtNotas.getText().isBlank() ? null : txtNotas.getText().trim());
        for (DetallePedido d : tablaDetalles.getItems()) {
            pedido.getDetalles().add(new DetallePedido(pedido, d.getProducto(), d.getCantidad(),
                    d.getPrecioUnitario(), d.getPersonalizacion()));
        }
        return (existente == null ? servicio.registrar(pedido) : servicio.actualizar(pedido)).getId();
    }

    private static <T> StringConverter<T> convertidor(java.util.function.Function<T, String> texto) {
        return new StringConverter<>() {
            @Override public String toString(T valor) { return valor == null ? "" : texto.apply(valor); }
            @Override public T fromString(String s) { return null; }
        };
    }
}
