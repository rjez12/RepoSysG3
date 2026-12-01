package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.MetodoPago;
import com.desarrollo.reposys.model.Pago;
import com.desarrollo.reposys.service.PagoService;
import com.desarrollo.reposys.service.PedidoService;
import com.desarrollo.reposys.service.ResumenPedido;
import com.desarrollo.reposys.util.Alertas;
import com.desarrollo.reposys.util.Animaciones;
import com.desarrollo.reposys.util.Estilos;
import com.desarrollo.reposys.util.Formato;
import com.desarrollo.reposys.util.Tareas;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.scene.Cursor;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/** Pagos: cuenta de cada pedido, historial de abonos y registro de nuevos pagos. */
public class PagosController {

    /** Los cancelados no reciben pagos; los entregados se listan para consultar su historial. */
    private static final EnumSet<EstadoPedido> ESTADOS = EnumSet.complementOf(EnumSet.of(EstadoPedido.CANCELADO));

    @FXML private VBox raiz;
    @FXML private TextField txtBuscar;
    @FXML private CheckBox chkSoloSaldo;
    @FXML private TableView<ResumenPedido> tablaPedidos;
    @FXML private TableColumn<ResumenPedido, String> colPedido;
    @FXML private TableColumn<ResumenPedido, String> colCliente;
    @FXML private TableColumn<ResumenPedido, EstadoPedido> colEstado;
    @FXML private TableColumn<ResumenPedido, String> colTotal;
    @FXML private TableColumn<ResumenPedido, String> colSaldo;
    @FXML private VBox fichaVacia;
    @FXML private VBox fichaContenido;
    @FXML private Label lblNumero;
    @FXML private Label lblCliente;
    @FXML private Label lblTotal;
    @FXML private Label lblPagado;
    @FXML private Label lblSaldo;
    @FXML private TableView<Pago> tablaPagos;
    @FXML private TableColumn<Pago, String> colFecha;
    @FXML private TableColumn<Pago, String> colMonto;
    @FXML private TableColumn<Pago, String> colMetodo;
    @FXML private TextField txtMonto;
    @FXML private Button btnSaldoCompleto;
    @FXML private ComboBox<MetodoPago> cmbMetodo;
    @FXML private TextField txtReferencia;
    @FXML private Button btnRegistrar;

    private final PedidoService pedidoService = new PedidoService();
    private final PagoService pagoService = new PagoService();

    private List<ResumenPedido> pedidos = List.of();
    private ResumenPedido seleccionado;
    private Long idPorSeleccionar;

    @FXML
    private void initialize() {
        colPedido.setCellValueFactory(c -> new SimpleStringProperty(
                "#" + c.getValue().id() + "  " + c.getValue().descripcion()));
        colCliente.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().cliente()));
        colEstado.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().estado()));
        colEstado.setCellFactory(Estilos.celdaEstado());
        colTotal.setCellValueFactory(c -> new SimpleStringProperty(Formato.cordobas(c.getValue().total())));
        colSaldo.setCellValueFactory(c -> new SimpleStringProperty(Formato.cordobas(c.getValue().saldo())));

        colFecha.setCellValueFactory(c -> new SimpleStringProperty(Formato.fechaHora(c.getValue().getFecha())));
        colMonto.setCellValueFactory(c -> new SimpleStringProperty(Formato.cordobas(c.getValue().getMonto())));
        colMetodo.setCellValueFactory(c -> new SimpleStringProperty(metodo(c.getValue().getMetodo())
                + (c.getValue().getReferencia() == null ? "" : " · " + c.getValue().getReferencia())));
        tablaPagos.setPlaceholder(new Label("Sin pagos registrados."));

        cmbMetodo.getItems().setAll(MetodoPago.values());
        cmbMetodo.setConverter(new StringConverter<>() {
            @Override public String toString(MetodoPago m) { return metodo(m); }
            @Override public MetodoPago fromString(String s) { return null; }
        });
        cmbMetodo.setValue(MetodoPago.EFECTIVO);

        tablaPedidos.getSelectionModel().selectedItemProperty().addListener((o, a, n) -> {
            if (n != null) {
                mostrarCuenta(n);
            }
        });
        txtBuscar.textProperty().addListener((o, a, n) -> filtrar());
        chkSoloSaldo.setOnAction(e -> filtrar());

        cargar(null);
    }

    /** Llamado desde la ficha de Pedidos: muestra la cuenta de ese pedido. */
    public void seleccionarPedido(Long id) {
        chkSoloSaldo.setSelected(false); // que aparezca aunque ya esté pagado
        if (pedidos.isEmpty()) {
            idPorSeleccionar = id;
        } else {
            filtrar();
            seleccionarPorId(id);
        }
    }

    @FXML
    private void usarSaldo() {
        if (seleccionado != null) {
            txtMonto.setText(seleccionado.saldo().toPlainString());
        }
    }

    @FXML
    private void registrar() {
        if (seleccionado == null) {
            return;
        }
        BigDecimal monto;
        try {
            monto = Formato.leerDecimal(txtMonto.getText(), "Monto");
        } catch (Exception e) {
            Alertas.error(e);
            return;
        }
        Long id = seleccionado.id();
        MetodoPago metodo = cmbMetodo.getValue();
        String referencia = txtReferencia.getText() == null || txtReferencia.getText().isBlank()
                ? null : txtReferencia.getText().trim();
        ocupado(true);
        Tareas.enSegundoPlano("registrar-pago", () -> pagoService.registrar(id, monto, metodo, referencia),
                pago -> {
                    ocupado(false);
                    txtMonto.clear();
                    txtReferencia.clear();
                    cargar(id);
                },
                error -> {
                    ocupado(false);
                    Alertas.error(error);
                });
    }

    private void cargar(Long idAMantener) {
        if (idAMantener != null) {
            idPorSeleccionar = idAMantener;
        }
        tablaPedidos.setPlaceholder(new Label("Cargando pedidos…"));
        Tareas.enSegundoPlano("pagos-pedidos", () -> pedidoService.listar(ESTADOS),
                lista -> {
                    pedidos = lista;
                    filtrar();
                    Long id = idPorSeleccionar;
                    idPorSeleccionar = null;
                    if (id != null) {
                        seleccionarPorId(id);
                    }
                },
                error -> {
                    pedidos = List.of();
                    tablaPedidos.getItems().clear();
                    tablaPedidos.setPlaceholder(new Label("Sin conexión a la base de datos."));
                    limpiar();
                });
    }

    private void filtrar() {
        String texto = txtBuscar.getText() == null ? "" : txtBuscar.getText().trim().toLowerCase(Locale.ROOT)
                .replace("#", "");
        List<ResumenPedido> visibles = pedidos.stream()
                .filter(p -> !chkSoloSaldo.isSelected() || p.saldo().signum() > 0)
                .filter(p -> texto.isEmpty() || p.cliente().toLowerCase(Locale.ROOT).contains(texto)
                        || String.valueOf(p.id()).equals(texto))
                .toList();
        tablaPedidos.getItems().setAll(visibles);
        tablaPedidos.setPlaceholder(new Label(pedidos.isEmpty()
                ? "No hay pedidos registrados." : "Ningún pedido coincide con el filtro."));
        if (seleccionado != null && visibles.stream().noneMatch(p -> p.id().equals(seleccionado.id()))) {
            limpiar();
        } else if (seleccionado != null) {
            seleccionarPorId(seleccionado.id());
        }
    }

    private void seleccionarPorId(Long id) {
        tablaPedidos.getItems().stream().filter(p -> p.id().equals(id)).findFirst().ifPresent(p -> {
            tablaPedidos.getSelectionModel().select(p);
            tablaPedidos.scrollTo(p);
        });
    }

    private void mostrarCuenta(ResumenPedido p) {
        boolean cambio = seleccionado == null || !seleccionado.id().equals(p.id());
        seleccionado = p;
        lblNumero.setText("#" + p.id());
        lblCliente.setText(p.cliente() + "  ·  " + p.descripcion());
        lblTotal.setText("Total: " + Formato.cordobas(p.total()));
        lblPagado.setText("Pagado: " + Formato.cordobas(p.pagado()));
        lblSaldo.setText(p.saldo().signum() == 0 ? "Pagado por completo" : Formato.cordobas(p.saldo()) + " de saldo");
        boolean puedePagar = p.saldo().signum() > 0;
        txtMonto.setDisable(!puedePagar);
        btnSaldoCompleto.setDisable(!puedePagar);
        btnRegistrar.setDisable(!puedePagar);

        fichaVacia.setVisible(false);
        fichaVacia.setManaged(false);
        fichaContenido.setVisible(true);
        fichaContenido.setManaged(true);
        if (cambio) {
            Animaciones.entrar(fichaContenido);
        }

        tablaPagos.setPlaceholder(new Label("Cargando historial…"));
        Long id = p.id();
        Tareas.enSegundoPlano("historial-pagos", () -> pagoService.historial(id),
                historial -> {
                    if (seleccionado != null && seleccionado.id().equals(id)) {
                        tablaPagos.getItems().setAll(historial);
                        tablaPagos.setPlaceholder(new Label("Sin pagos registrados."));
                    }
                },
                error -> tablaPagos.setPlaceholder(new Label("Historial no disponible.")));
    }

    private void limpiar() {
        seleccionado = null;
        tablaPedidos.getSelectionModel().clearSelection();
        fichaContenido.setVisible(false);
        fichaContenido.setManaged(false);
        fichaVacia.setVisible(true);
        fichaVacia.setManaged(true);
    }

    private void ocupado(boolean ocupado) {
        raiz.setCursor(ocupado ? Cursor.WAIT : Cursor.DEFAULT);
        btnRegistrar.setDisable(ocupado);
    }

    private static String metodo(MetodoPago m) {
        if (m == null) {
            return "";
        }
        return switch (m) {
            case EFECTIVO -> "Efectivo";
            case TRANSFERENCIA -> "Transferencia";
            case TARJETA -> "Tarjeta";
        };
    }
}
