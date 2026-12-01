package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.model.Cliente;
import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.Pedido;
import com.desarrollo.reposys.model.Producto;
import com.desarrollo.reposys.service.ClienteService;
import com.desarrollo.reposys.service.PedidoService;
import com.desarrollo.reposys.service.ProductoService;
import com.desarrollo.reposys.service.ResumenPedido;
import com.desarrollo.reposys.util.Alertas;
import com.desarrollo.reposys.util.Animaciones;
import com.desarrollo.reposys.util.Estilos;
import com.desarrollo.reposys.util.Formato;
import com.desarrollo.reposys.util.Tareas;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pedidos con dos vistas sobre los mismos datos:
 * «Tablero» (taller: una columna por estado) y «Lista» (despacho: tabla).
 * La ficha lateral y la selección se comparten entre ambas.
 */
public class PedidosController {

    private static final List<EstadoPedido> ESTADOS_ACTIVOS = List.of(
            EstadoPedido.PENDIENTE, EstadoPedido.CONFIRMADO, EstadoPedido.EN_PRODUCCION, EstadoPedido.LISTO);
    private static final List<EstadoPedido> ESTADOS_CERRADOS = List.of(
            EstadoPedido.ENTREGADO, EstadoPedido.CANCELADO);

    /** Catálogos que necesita el diálogo, consultados juntos en segundo plano. */
    private record Catalogos(List<Cliente> clientes, List<Producto> productos, Pedido pedido) {
    }

    @FXML private VBox raiz;
    @FXML private Label lblSubtitulo;
    @FXML private Button btnNuevo;
    @FXML private Button btnEditar;
    @FXML private Button btnActualizar;
    @FXML private ToggleGroup grupoVista;
    @FXML private ToggleButton btnTablero;
    @FXML private ToggleButton btnLista;
    @FXML private CheckBox chkCerrados;
    @FXML private ScrollPane vistaTablero;
    @FXML private HBox tablero;
    @FXML private TableView<ResumenPedido> tabla;
    @FXML private TableColumn<ResumenPedido, String> colEntrega;
    @FXML private TableColumn<ResumenPedido, String> colPedido;
    @FXML private TableColumn<ResumenPedido, String> colCliente;
    @FXML private TableColumn<ResumenPedido, EstadoPedido> colEstado;
    @FXML private TableColumn<ResumenPedido, String> colSaldo;
    @FXML private VBox ficha;
    @FXML private VBox fichaVacia;
    @FXML private VBox fichaContenido;
    @FXML private Label lblFichaNumero;
    @FXML private Label lblFichaProducto;
    @FXML private HBox boxFichaEstado;
    @FXML private Label lblFichaCliente;
    @FXML private Label lblFichaEntrega;
    @FXML private Label lblFichaTotal;
    @FXML private Label lblFichaPagado;
    @FXML private Label lblFichaSaldo;
    @FXML private ComboBox<EstadoPedido> cmbEstado;
    @FXML private Button btnGuardarEstado;
    @FXML private Button btnVerificar;
    @FXML private Button btnRegistrarPago;

    private final PedidoService pedidoService = new PedidoService();
    private final ClienteService clienteService = new ClienteService();
    private final ProductoService productoService = new ProductoService();

    private final Map<Long, VBox> tarjetas = new HashMap<>();
    private List<ResumenPedido> pedidos = List.of();
    private ResumenPedido seleccionado;
    /** Pedido que debe quedar seleccionado cuando termine la carga en curso. */
    private Long idPorSeleccionar;
    /** Evita que la selección de la tabla y la del tablero se llamen en bucle. */
    private boolean sincronizando;

    @FXML
    private void initialize() {
        configurarTabla();
        configurarVistas();

        cmbEstado.setConverter(new StringConverter<>() {
            @Override public String toString(EstadoPedido e) { return Formato.estado(e); }
            @Override public EstadoPedido fromString(String s) { return null; }
        });
        btnGuardarEstado.disableProperty().bind(cmbEstado.valueProperty().isNull());

        raiz.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.F5) {
                actualizar();
                e.consume();
            } else if (e.isShortcutDown() && e.getCode() == KeyCode.E && !btnEditar.isDisabled()) {
                editar();
                e.consume();
            }
        });

        cargar(null);
    }

    // ------------------------------------------------------------------ API para otras vistas

    /** Llamado desde Inicio («Ver pedido»): selecciona el pedido cuando los datos estén listos. */
    public void seleccionarPedido(Long id) {
        if (pedidos.stream().anyMatch(p -> p.id().equals(id))) {
            seleccionarPorId(id);
        } else {
            idPorSeleccionar = id;
        }
    }

    // ------------------------------------------------------------------ Acciones de la barra

    @FXML
    void nuevoPedido() {
        abrirDialogo(null);
    }

    @FXML
    private void editar() {
        if (seleccionado == null) {
            return;
        }
        if (seleccionado.estado() != EstadoPedido.PENDIENTE) {
            Alertas.advertencia("Sólo se pueden editar pedidos pendientes. El pedido #" + seleccionado.id()
                    + " está " + Formato.estado(seleccionado.estado()).toLowerCase() + ".");
            return;
        }
        abrirDialogo(seleccionado.id());
    }

    /** Lo llama la ventana principal cuando el monitor trae pedidos web nuevos. */
    void recargar() {
        actualizar();
    }

    @FXML
    private void actualizar() {
        cargar(seleccionado != null ? seleccionado.id() : null);
    }

    @FXML
    private void guardarEstado() {
        EstadoPedido nuevo = cmbEstado.getValue();
        if (seleccionado == null || nuevo == null) {
            return;
        }
        // Confirmar descuenta insumos y reserva horno: siempre se revisa antes en el diálogo
        if (nuevo == EstadoPedido.CONFIRMADO) {
            verificar();
            return;
        }
        if (nuevo == EstadoPedido.CANCELADO && !Alertas.confirmar("¿Cancelar el pedido #" + seleccionado.id()
                + "? Si estaba confirmado se devolverán los ingredientes y se liberará el horno.")) {
            return;
        }
        Long id = seleccionado.id();
        ocupado(true);
        Tareas.enSegundoPlano("cambiar-estado",
                () -> {
                    pedidoService.cambiarEstado(id, nuevo);
                    return id;
                },
                ok -> {
                    ocupado(false);
                    cargar(id, true);
                    ServiciosNube.sincronizarEstadoEnSegundoPlano(id);
                },
                error -> {
                    ocupado(false);
                    Alertas.error(error);
                });
    }

    /** Revisa insumos y horario en segundo plano y muestra el diálogo de confirmación. */
    @FXML
    private void verificar() {
        if (seleccionado == null) {
            return;
        }
        Long id = seleccionado.id();
        ocupado(true);
        Tareas.enSegundoPlano("verificar-pedido", () -> pedidoService.verificar(id),
                v -> {
                    ocupado(false);
                    if (VerificacionDialogoController.mostrar(raiz.getScene().getWindow(), v, pedidoService)) {
                        cargar(id, true);
                        ServiciosNube.sincronizarEstadoEnSegundoPlano(id);
                    }
                },
                error -> {
                    ocupado(false);
                    Alertas.error(error);
                });
    }

    @FXML
    private void registrarPago() {
        if (seleccionado != null && MainController.actual() != null) {
            MainController.actual().abrirPagos(seleccionado.id());
        }
    }

    // ------------------------------------------------------------------ Carga de datos

    private void cargar(Long idAMantener) {
        cargar(idAMantener, false);
    }

    /** Consulta en segundo plano y vuelve a dibujar ambas vistas conservando la selección. */
    private void cargar(Long idAMantener, boolean resaltar) {
        if (idAMantener != null && idPorSeleccionar == null) {
            idPorSeleccionar = idAMantener;
        }
        List<EstadoPedido> estados = estadosVisibles();
        tabla.setPlaceholder(new Label("Cargando pedidos…"));
        btnActualizar.setDisable(true);
        Tareas.enSegundoPlano("pedidos", () -> pedidoService.listar(estados),
                lista -> {
                    btnActualizar.setDisable(false);
                    pedidos = lista;
                    dibujar(estados);
                    Long id = idPorSeleccionar;
                    idPorSeleccionar = null;
                    if (id != null && seleccionarPorId(id) && resaltar && tarjetas.get(id) != null) {
                        Animaciones.resaltar(tarjetas.get(id));
                    } else if (id == null || seleccionado == null) {
                        limpiarSeleccion();
                    }
                },
                error -> {
                    btnActualizar.setDisable(false);
                    idPorSeleccionar = null;
                    pedidos = List.of();
                    tarjetas.clear();
                    tablero.getChildren().setAll(mensajeTablero(
                            "Sin conexión a la base de datos. No se pudieron consultar los pedidos."));
                    tabla.getItems().clear();
                    tabla.setPlaceholder(new Label("Sin conexión a la base de datos."));
                    limpiarSeleccion();
                });
    }

    private List<EstadoPedido> estadosVisibles() {
        List<EstadoPedido> estados = new ArrayList<>(ESTADOS_ACTIVOS);
        if (chkCerrados.isSelected()) {
            estados.addAll(ESTADOS_CERRADOS);
        }
        return estados;
    }

    // ------------------------------------------------------------------ Tablero

    private void dibujar(List<EstadoPedido> estados) {
        tarjetas.clear();
        List<Node> columnas = new ArrayList<>();
        for (EstadoPedido estado : estados) {
            columnas.add(columna(estado, pedidos.stream().filter(p -> p.estado() == estado).toList()));
        }
        tablero.getChildren().setAll(columnas);

        sincronizando = true;
        tabla.getItems().setAll(pedidos);
        sincronizando = false;
        tabla.setPlaceholder(new Label("No hay pedidos en estos estados."));
        lblSubtitulo.setText(pedidos.isEmpty()
                ? "No hay pedidos por ahora. Registre uno con «Nuevo pedido»."
                : pedidos.size() + (pedidos.size() == 1 ? " pedido" : " pedidos")
                        + ". Seleccione uno para ver su ficha y avanzar su estado.");
    }

    private VBox columna(EstadoPedido estado, List<ResumenPedido> deEstado) {
        Label titulo = new Label(Formato.estado(estado));
        titulo.getStyleClass().add("columna-titulo");
        Label contador = new Label(String.valueOf(deEstado.size()));
        contador.getStyleClass().add("columna-contador");
        Region espacio = new Region();
        HBox.setHgrow(espacio, Priority.ALWAYS);
        HBox cabecera = new HBox(8, titulo, espacio, contador);
        cabecera.setAlignment(Pos.CENTER_LEFT);

        VBox tarjetasColumna = new VBox(10);
        if (deEstado.isEmpty()) {
            Label vacia = new Label("Sin pedidos");
            vacia.getStyleClass().add("columna-vacia");
            tarjetasColumna.getChildren().add(vacia);
        }
        for (ResumenPedido p : deEstado) {
            VBox tarjeta = tarjeta(p);
            tarjetas.put(p.id(), tarjeta);
            tarjetasColumna.getChildren().add(tarjeta);
        }
        ScrollPane desplazable = new ScrollPane(tarjetasColumna);
        desplazable.setFitToWidth(true);
        desplazable.getStyleClass().add("tablero-scroll");
        desplazable.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(desplazable, Priority.ALWAYS);

        VBox columna = new VBox(cabecera, desplazable);
        columna.getStyleClass().addAll("columna", Estilos.claseEstado(estado));
        columna.setMinWidth(220);
        columna.setPrefWidth(240);
        columna.setMaxWidth(260);
        return columna;
    }

    private VBox tarjeta(ResumenPedido p) {
        Label numero = new Label("#" + p.id());
        numero.getStyleClass().add("tarjeta-numero");
        Region espacio = new Region();
        HBox.setHgrow(espacio, Priority.ALWAYS);
        HBox arriba = new HBox(6, numero, espacio, Estilos.pildoraEstado(p.estado()));
        arriba.setAlignment(Pos.CENTER_LEFT);

        Label producto = new Label(p.descripcion());
        producto.getStyleClass().add("tarjeta-producto");
        producto.setWrapText(true);
        Label cliente = new Label(p.cliente() + "  ·  " + Formato.entrega(p.fechaEntrega()));
        cliente.getStyleClass().add("tarjeta-cliente");
        cliente.setWrapText(true);

        VBox tarjeta = new VBox(arriba, producto, cliente);
        tarjeta.getStyleClass().add("tarjeta-pedido");
        tarjeta.setFocusTraversable(true);
        tarjeta.setOnMouseClicked(e -> {
            tarjeta.requestFocus();
            seleccionar(p);
        });
        tarjeta.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
                seleccionar(p);
                e.consume();
            }
        });
        return tarjeta;
    }

    private Node mensajeTablero(String texto) {
        Label l = new Label(texto);
        l.getStyleClass().add("nota");
        l.setWrapText(true);
        return l;
    }

    // ------------------------------------------------------------------ Lista (despacho)

    private void configurarTabla() {
        colEntrega.setCellValueFactory(c -> new SimpleStringProperty(Formato.entrega(c.getValue().fechaEntrega())));
        colPedido.setCellValueFactory(c -> new SimpleStringProperty(
                "#" + c.getValue().id() + "  " + c.getValue().descripcion()));
        colCliente.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().cliente()));
        colEstado.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().estado()));
        colEstado.setCellFactory(Estilos.celdaEstado());
        colSaldo.setCellValueFactory(c -> new SimpleStringProperty(Formato.cordobas(c.getValue().saldo())));
        tabla.getSelectionModel().selectedItemProperty().addListener((o, a, n) -> {
            if (!sincronizando && n != null) {
                seleccionar(n);
            }
        });
    }

    private void configurarVistas() {
        // Siempre debe haber una vista elegida
        grupoVista.selectedToggleProperty().addListener((o, anterior, nuevo) -> {
            if (nuevo == null) {
                grupoVista.selectToggle(anterior);
                return;
            }
            boolean esTablero = nuevo == btnTablero;
            mostrarVista(vistaTablero, esTablero);
            mostrarVista(tabla, !esTablero);
            Animaciones.entrar(esTablero ? vistaTablero : tabla);
            if (seleccionado != null && !esTablero) {
                tabla.scrollTo(seleccionado);
            }
        });
    }

    private static void mostrarVista(Node vista, boolean visible) {
        vista.setVisible(visible);
        vista.setManaged(visible);
    }

    // ------------------------------------------------------------------ Selección y ficha

    private boolean seleccionarPorId(Long id) {
        Optional<ResumenPedido> p = pedidos.stream().filter(x -> x.id().equals(id)).findFirst();
        p.ifPresentOrElse(this::seleccionar, this::limpiarSeleccion);
        return p.isPresent();
    }

    private void seleccionar(ResumenPedido p) {
        boolean cambio = seleccionado == null || !seleccionado.id().equals(p.id());
        seleccionado = p;

        tarjetas.forEach((id, t) -> t.getStyleClass().remove("seleccionada"));
        VBox tarjeta = tarjetas.get(p.id());
        if (tarjeta != null) {
            tarjeta.getStyleClass().add("seleccionada");
        }
        sincronizando = true;
        tabla.getSelectionModel().select(p);
        sincronizando = false;

        btnEditar.setDisable(false);
        mostrarFicha(p, cambio);
    }

    private void limpiarSeleccion() {
        seleccionado = null;
        tarjetas.values().forEach(t -> t.getStyleClass().remove("seleccionada"));
        sincronizando = true;
        tabla.getSelectionModel().clearSelection();
        sincronizando = false;
        btnEditar.setDisable(true);
        mostrarVista(fichaContenido, false);
        mostrarVista(fichaVacia, true);
    }

    private void mostrarFicha(ResumenPedido p, boolean animar) {
        lblFichaNumero.setText("#" + p.id());
        lblFichaProducto.setText(p.descripcion());
        boxFichaEstado.getChildren().setAll(Estilos.pildoraEstado(p.estado()));
        lblFichaCliente.setText(p.cliente());
        lblFichaEntrega.setText("Entrega: " + Formato.fechaHora(p.fechaEntrega()));
        lblFichaTotal.setText("Total: " + Formato.cordobas(p.total()));
        lblFichaPagado.setText("Pagado: " + Formato.cordobas(p.pagado()));
        lblFichaSaldo.setText(Formato.cordobas(p.saldo()) + " de saldo");

        Set<EstadoPedido> siguientes = p.estado().siguientesPermitidos();
        cmbEstado.getItems().setAll(siguientes.isEmpty() ? EnumSet.noneOf(EstadoPedido.class) : siguientes);
        cmbEstado.setValue(null);
        cmbEstado.setDisable(siguientes.isEmpty());
        cmbEstado.setPromptText(siguientes.isEmpty() ? "Pedido cerrado" : "Siguiente estado");
        mostrarVista(btnVerificar, p.estado() == EstadoPedido.PENDIENTE);
        btnRegistrarPago.setDisable(p.estado() == EstadoPedido.CANCELADO || p.saldo().signum() == 0);

        mostrarVista(fichaVacia, false);
        mostrarVista(fichaContenido, true);
        if (animar) {
            Animaciones.entrar(fichaContenido);
        }
    }

    private void ocupado(boolean ocupado) {
        raiz.setCursor(ocupado ? Cursor.WAIT : Cursor.DEFAULT);
        cmbEstado.setDisable(ocupado || cmbEstado.getItems().isEmpty());
        btnNuevo.setDisable(ocupado);
        btnEditar.setDisable(ocupado || seleccionado == null);
    }

    // ------------------------------------------------------------------ Diálogo nuevo / editar

    /** Consulta clientes, productos y (si se edita) el pedido completo; luego abre el diálogo. */
    private void abrirDialogo(Long pedidoId) {
        ocupado(true);
        Tareas.enSegundoPlano("catalogos-pedido",
                () -> new Catalogos(clienteService.listar(), productoService.listarActivos(),
                        pedidoId == null ? null : pedidoService.buscarCompleto(pedidoId)),
                c -> {
                    ocupado(false);
                    if (c.clientes().isEmpty()) {
                        Alertas.advertencia("Registre al menos un cliente antes de crear pedidos.");
                        return;
                    }
                    if (c.productos().isEmpty() && c.pedido() == null) {
                        Alertas.advertencia("No hay productos activos. Deben cargarse en «Productos y recetas».");
                        return;
                    }
                    PedidoDialogoController.mostrar(raiz.getScene().getWindow(), c.clientes(), c.productos(),
                                    c.pedido(), pedidoService)
                            .ifPresent(id -> cargar(id, true));
                },
                error -> {
                    ocupado(false);
                    Alertas.error(error);
                });
    }
}
