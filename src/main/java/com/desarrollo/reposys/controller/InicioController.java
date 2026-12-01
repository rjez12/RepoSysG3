package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.api.TipoCambio;
import com.desarrollo.reposys.api.TipoCambioApiClient;
import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.service.InventarioService;
import com.desarrollo.reposys.service.PedidoService;
import com.desarrollo.reposys.service.ResumenPedido;
import com.desarrollo.reposys.util.Estilos;
import com.desarrollo.reposys.util.Formato;
import com.desarrollo.reposys.util.Tareas;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.input.MouseButton;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

/**
 * Inicio: vitrina con la entrega más próxima, indicadores y agenda.
 * Las consultas corren en segundo plano; si fallan, los datos se muestran como «No disponible»
 * para que un cero nunca parezca un valor confirmado.
 */
public class InicioController {

    private static final TipoCambioApiClient API = new TipoCambioApiClient();

    /** Datos del resumen, consultados juntos en un solo hilo. */
    private record Resumen(List<ResumenPedido> pendientes, int bajoMinimo) {
    }

    @FXML private Label lblTipoCambio;
    @FXML private Label lblVitrinaEtiqueta;
    @FXML private Label lblVitrinaProducto;
    @FXML private Label lblVitrinaDetalle;
    @FXML private Button btnVerPedido;
    @FXML private Label lblPendientes;
    @FXML private Label lblHoy;
    @FXML private Label lblPorCobrar;
    @FXML private Label lblBajoMinimo;
    @FXML private BarChart<String, Number> graficoEntregas;
    @FXML private Label lblGrafico;
    @FXML private TableView<ResumenPedido> tablaProximos;
    @FXML private TableColumn<ResumenPedido, String> colEntrega;
    @FXML private TableColumn<ResumenPedido, String> colPedido;
    @FXML private TableColumn<ResumenPedido, String> colCliente;
    @FXML private TableColumn<ResumenPedido, EstadoPedido> colEstado;
    @FXML private TableColumn<ResumenPedido, String> colSaldo;

    private final PedidoService pedidoService = new PedidoService();
    private final InventarioService inventarioService = new InventarioService();
    private ResumenPedido proxima;

    @FXML
    private void initialize() {
        colEntrega.setCellValueFactory(c -> new SimpleStringProperty(Formato.entrega(c.getValue().fechaEntrega())));
        colPedido.setCellValueFactory(c -> new SimpleStringProperty(
                "#" + c.getValue().id() + "  " + c.getValue().descripcion()));
        colCliente.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().cliente()));
        colEstado.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().estado()));
        colEstado.setCellFactory(Estilos.celdaEstado());
        colSaldo.setCellValueFactory(c -> new SimpleStringProperty(Formato.cordobas(c.getValue().saldo())));

        // Doble clic o Enter en la agenda abren el pedido
        tablaProximos.setRowFactory(t -> {
            TableRow<ResumenPedido> fila = new TableRow<>();
            fila.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !fila.isEmpty()) {
                    abrir(fila.getItem());
                }
            });
            return fila;
        });
        tablaProximos.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ENTER) {
                abrir(tablaProximos.getSelectionModel().getSelectedItem());
            }
        });

        cargarResumen();
        cargarTipoCambio();
    }

    /** Lo llama la ventana principal cuando el monitor trae pedidos web nuevos. */
    void recargar() {
        cargarResumen();
    }

    @FXML
    private void verPedido() {
        abrir(proxima);
    }

    private void abrir(ResumenPedido pedido) {
        if (pedido != null && MainController.actual() != null) {
            MainController.actual().abrirPedido(pedido.id());
        }
    }

    private void cargarResumen() {
        tablaProximos.setPlaceholder(new Label("Cargando agenda…"));
        Tareas.enSegundoPlano("inicio-resumen",
                () -> new Resumen(pedidoService.listarPendientes(), inventarioService.listarBajoMinimo().size()),
                this::mostrarResumen,
                error -> mostrarError());
    }

    private void mostrarResumen(Resumen r) {
        List<ResumenPedido> agenda = r.pendientes().stream()
                .sorted(Comparator.comparing(ResumenPedido::fechaEntrega))
                .toList();
        LocalDate hoy = LocalDate.now();

        valor(lblPendientes, String.valueOf(agenda.size()));
        valor(lblHoy, String.valueOf(agenda.stream()
                .filter(p -> p.fechaEntrega().toLocalDate().equals(hoy)).count()));
        valor(lblPorCobrar, Formato.cordobas(agenda.stream()
                .map(ResumenPedido::saldo).reduce(BigDecimal.ZERO, BigDecimal::add)));
        valor(lblBajoMinimo, String.valueOf(r.bajoMinimo()));
        mostrarGrafico(agenda, hoy);

        tablaProximos.getItems().setAll(agenda.stream().limit(20).toList());
        tablaProximos.setPlaceholder(new Label("No hay entregas programadas."));

        proxima = agenda.isEmpty() ? null : agenda.get(0);
        if (proxima == null) {
            lblVitrinaProducto.setText("Sin entregas pendientes");
            lblVitrinaDetalle.setText("Los pedidos nuevos aparecerán aquí.");
            btnVerPedido.setDisable(true);
        } else {
            boolean atrasada = proxima.fechaEntrega().isBefore(java.time.LocalDateTime.now());
            lblVitrinaEtiqueta.setText(atrasada ? "Entrega atrasada" : "Próxima entrega");
            lblVitrinaProducto.setText(proxima.descripcion());
            lblVitrinaDetalle.setText(Formato.entrega(proxima.fechaEntrega()) + "  ·  " + proxima.cliente()
                    + "  ·  " + Formato.estado(proxima.estado()));
            btnVerPedido.setDisable(false);
        }
    }

    private void mostrarError() {
        graficoEntregas.getData().clear();
        lblGrafico.setText("Entregas por día · Sin conexión a la base de datos");
        for (Label l : List.of(lblPendientes, lblHoy, lblPorCobrar, lblBajoMinimo)) {
            l.setText("No disponible");
            if (!l.getStyleClass().contains("no-disponible")) {
                l.getStyleClass().add("no-disponible");
            }
        }
        tablaProximos.getItems().clear();
        tablaProximos.setPlaceholder(new Label("Sin conexión a la base de datos. La agenda no está disponible."));
        lblVitrinaEtiqueta.setText("Próxima entrega");
        lblVitrinaProducto.setText("No disponible");
        lblVitrinaDetalle.setText("No se pudo consultar la base de datos.");
        btnVerPedido.setDisable(true);
    }

    private void mostrarGrafico(List<ResumenPedido> agenda, LocalDate hoy) {
        var formatoDia = DateTimeFormatter.ofPattern("EEE dd/MM", java.util.Locale.forLanguageTag("es-NI"));
        var serie = new XYChart.Series<String, Number>();
        for (int i = 0; i < 7; i++) {
            LocalDate dia = hoy.plusDays(i);
            long total = agenda.stream().filter(p -> p.fechaEntrega().toLocalDate().equals(dia)).count();
            serie.getData().add(new XYChart.Data<>(formatoDia.format(dia), total));
        }
        var eje = (CategoryAxis) graficoEntregas.getXAxis();
        eje.getCategories().setAll(serie.getData().stream().map(XYChart.Data::getXValue).toList());
        graficoEntregas.getData().setAll(List.of(serie));
        lblGrafico.setText("Entregas activas en los próximos 7 días");
    }

    private void valor(Label etiqueta, String texto) {
        etiqueta.getStyleClass().remove("no-disponible");
        etiqueta.setText(texto);
    }

    /** La API se consulta en segundo plano para no congelar la ventana. */
    private void cargarTipoCambio() {
        Tareas.enSegundoPlano("tipo-cambio", API::obtener,
                (TipoCambio tc) -> lblTipoCambio.setText("1 US$ = C$ " + tc.cordobasPorDolar()
                        + (tc.enLinea() ? "  · en línea" : "  · sin conexión, valor de respaldo")),
                error -> lblTipoCambio.setText("Tipo de cambio no disponible"));
    }
}
