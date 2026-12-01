package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.ReposysApplication;
import com.desarrollo.reposys.util.Alertas;
import com.desarrollo.reposys.service.ImportacionService;
import com.desarrollo.reposys.service.MonitorNube;
import com.desarrollo.reposys.util.Animaciones;
import com.desarrollo.reposys.util.Config;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Tooltip;
import java.time.format.DateTimeFormatter;
import com.desarrollo.reposys.util.Tareas;
import javafx.scene.Cursor;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

import java.net.URL;
import java.util.List;

/**
 * Ventana principal: menú superior (Archivo, Reportes, Ayuda), barra lateral de módulos
 * y el contenido en el centro. Ctrl+1 … Ctrl+8 abren los módulos en el orden de la barra lateral.
 */
public class MainController {

    /** Módulos en el orden de la barra lateral y de los atajos Ctrl+1 … Ctrl+8. */
    private record Modulo(String nombre, String fxml, String responsable) {
    }

    private static final List<Modulo> MODULOS = List.of(
            new Modulo("Inicio", "inicio-view.fxml", null),
            new Modulo("Pedidos", "pedidos-view.fxml", "Jesser"),
            new Modulo("Clientes", "clientes-view.fxml", "Jesser"),
            new Modulo("Pagos", "pagos-view.fxml", "Jesser"),
            new Modulo("Ingredientes", "ingredientes-view.fxml", "Jimmy"),
            new Modulo("Productos y recetas", "productos-view.fxml", "Jimmy"),
            new Modulo("Planificación", "planificacion-view.fxml", "Jimmy"),
            new Modulo("Lista de compras", "compras-view.fxml", "Jimmy"));

    private static MainController instancia;

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

    @FXML private BorderPane raiz;
    @FXML private VBox menu;
    private final ReporteExportacion reportes = new ReporteExportacion();

    @FXML private void reporteComprobante() { reportes.comprobante(raiz.getScene().getWindow()); }
    @FXML private void reportePedidos() { reportes.pedidos(raiz.getScene().getWindow()); }
    @FXML private void reporteCompras() { reportes.compras(raiz.getScene().getWindow()); }
    @FXML private void reporteVentas() { reportes.ventas(raiz.getScene().getWindow()); }

    @FXML private Label lblNube;
    @FXML private CheckMenuItem chkSincronizacion;

    /** Controlador del módulo abierto, para recargarlo cuando llegan pedidos web. */
    private Object controladorActual;
    @FXML
    private void initialize() {
        instancia = this;
        raiz.sceneProperty().addListener((o, anterior, escena) -> {
            if (escena != null) {
                registrarAtajos(escena);
            }
        });
        abrir(MODULOS.get(0));
        prepararSincronizacion();
    }

    // ------------------------------------------------------------------ Sincronización (T6)

    private void prepararSincronizacion() {
        if (!Config.supabaseConfigurado()) {
            chkSincronizacion.setSelected(false);
            chkSincronizacion.setDisable(true);
            mostrarNube("Nube sin configurar", "nube-apagada");
            return;
        }
        try {
            MonitorNube monitor = ServiciosNube.monitor();
            // El monitor corre en su propio hilo: la interfaz sólo se toca con Platform.runLater
            monitor.alTerminarCiclo(ciclo -> Platform.runLater(() -> alTerminarCiclo(ciclo)));
            monitor.iniciar();
            chkSincronizacion.setSelected(true);
            mostrarNube("Sincronizando…", "nube-activa");
        } catch (RuntimeException e) {
            chkSincronizacion.setSelected(false);
            mostrarNube("Nube: " + e.getMessage(), "nube-error");
        }
    }

    /** Archivo → Sincronización automática: inicia o detiene el hilo del monitor. */
    @FXML
    private void alternarSincronizacion() {
        MonitorNube monitor = ServiciosNube.monitor();
        if (chkSincronizacion.isSelected()) {
            monitor.iniciar();
            mostrarNube("Sincronizando…", "nube-activa");
        } else {
            // detener() espera a que termine la vuelta en curso: se hace fuera del hilo de JavaFX
            mostrarNube("Deteniendo…", "nube-apagada");
            Tareas.enSegundoPlano("detener-monitor", () -> {
                monitor.detener();
                return true;
            }, ok -> mostrarNube("Sincronización en pausa", "nube-apagada"), Alertas::error);
        }
    }

    private void alTerminarCiclo(MonitorNube.Ciclo ciclo) {
        if (!chkSincronizacion.isSelected()) {
            return; // llegó una vuelta que ya estaba en curso cuando se pausó
        }
        if (ciclo.exitoso()) {
            mostrarNube("Sincronizado " + HORA.format(ciclo.momento()), "nube-activa");
        } else if (ciclo.error().contains("vinculado a otra base")) {
            mostrarNube("Nube vinculada a otra base: sin sincronizar", "nube-error");
            lblNube.setTooltip(new Tooltip(ciclo.error()));
        } else {
            mostrarNube("Sin conexión · reintenta cada " + ServiciosNube.monitor().intervaloSegundos() + " s",
                    "nube-error");
            lblNube.setTooltip(new Tooltip(ciclo.error()));
        }
        if (!ciclo.importados().isEmpty() || !ciclo.rechazados().isEmpty()) {
            Notificaciones.mostrar(raiz, textoNotificacion(ciclo));
            recargarModuloActual();
        }
    }

    private static String textoNotificacion(MonitorNube.Ciclo ciclo) {
        StringBuilder t = new StringBuilder();
        if (!ciclo.importados().isEmpty()) {
            t.append(ciclo.importados().size() == 1 ? "Nuevo pedido web" : ciclo.importados().size() + " pedidos web nuevos");
            ciclo.importados().forEach(p -> t.append("\n#").append(p.pedidoLocalId()).append(" · ").append(p.cliente()));
        }
        if (!ciclo.rechazados().isEmpty()) {
            if (!t.isEmpty()) {
                t.append("\n");
            }
            t.append(ciclo.rechazados().size()).append(" rechazado(s): ").append(ciclo.rechazados().get(0).motivo());
        }
        return t.toString();
    }

    private void recargarModuloActual() {
        if (controladorActual instanceof PedidosController pedidos) {
            pedidos.recargar();
        } else if (controladorActual instanceof InicioController inicio) {
            inicio.recargar();
        }
    }

    private void mostrarNube(String texto, String clase) {
        lblNube.setText(texto);
        lblNube.getStyleClass().removeAll("nube-activa", "nube-apagada", "nube-error");
        lblNube.getStyleClass().add(clase);
        if (!"nube-error".equals(clase)) {
            lblNube.setTooltip(null);
        }
    }

    /** Lo llama ReposysApplication.stop(): detiene el hilo del monitor de forma ordenada. */
    public static void cerrarServiciosNube() {
        ServiciosNube.detenerMonitor();
    }

    /** Acceso para que otras vistas (p. ej. Inicio → «Ver pedido») naveguen sin acoplarse entre sí. */
    public static MainController actual() {
        return instancia;
    }

    @FXML private void irInicio() { abrir(MODULOS.get(0)); }
    @FXML private void irPedidos() { abrir(MODULOS.get(1)); }
    @FXML private void irClientes() { abrir(MODULOS.get(2)); }
    @FXML private void irPagos() { abrir(MODULOS.get(3)); }
    @FXML private void irIngredientes() { abrir(MODULOS.get(4)); }
    @FXML private void irProductos() { abrir(MODULOS.get(5)); }
    @FXML private void irPlanificacion() { abrir(MODULOS.get(6)); }
    @FXML private void irCompras() { abrir(MODULOS.get(7)); }

    /** Abre Pedidos con ese pedido seleccionado y su ficha visible. */
    public void abrirPedido(Long pedidoId) {
        if (abrir(MODULOS.get(1)) instanceof PedidosController pedidos) {
            pedidos.seleccionarPedido(pedidoId);
        }
    }

    /** Abre Pagos con ese pedido seleccionado (desde la ficha de Pedidos). */
    public void abrirPagos(Long pedidoId) {
        if (abrir(MODULOS.get(3)) instanceof PagosController pagos) {
            pagos.seleccionarPedido(pedidoId);
        }
    }

    /** Archivo → Nuevo pedido (Ctrl+N): va a Pedidos y abre el diálogo. */
    @FXML
    private void nuevoPedido() {
        if (abrir(MODULOS.get(1)) instanceof PedidosController pedidos) {
            Platform.runLater(pedidos::nuevoPedido);
        }
    }

    /** Archivo → Importar pedidos web (Ctrl+I): trae de Supabase los pedidos RECIBIDOS. */
    @FXML
    private void importarPedidosWeb() {
        raiz.setCursor(Cursor.WAIT);
        Tareas.enSegundoPlano("importar-web",
                () -> ServiciosNube.importacion().importarRecibidos(),
                resultado -> {
                    raiz.setCursor(Cursor.DEFAULT);
                    Alertas.info(resumen(resultado));
                    if (!resultado.importados().isEmpty()) {
                        irPedidos();
                    }
                },
                error -> {
                    raiz.setCursor(Cursor.DEFAULT);
                    Alertas.error(error);
                });
    }

    /** Archivo → Publicar catálogo web: sube los productos activos a Supabase. */
    @FXML
    private void publicarCatalogo() {
        raiz.setCursor(Cursor.WAIT);
        Tareas.enSegundoPlano("publicar-catalogo", () -> ServiciosNube.catalogo().publicar(),
                cantidad -> {
                    raiz.setCursor(Cursor.DEFAULT);
                    Alertas.info(cantidad == 0
                            ? "No hay productos activos. El formulario web no mostrará productos."
                            : "Catálogo web actualizado: " + cantidad
                                    + (cantidad == 1 ? " producto publicado." : " productos publicados."));
                },
                error -> {
                    raiz.setCursor(Cursor.DEFAULT);
                    Alertas.error(error);
                });
    }

    static String resumen(ImportacionService.Resultado r) {
        if (r.sinNovedades()) {
            return "No hay pedidos web nuevos.";
        }
        StringBuilder texto = new StringBuilder();
        if (!r.importados().isEmpty()) {
            texto.append("Importados: ").append(r.importados().size()).append('\n');
            r.importados().forEach(p -> texto.append("  • ").append(p.codigo()).append(" → pedido #")
                    .append(p.pedidoLocalId()).append(" (").append(p.cliente()).append(")\n"));
        }
        if (!r.rechazados().isEmpty()) {
            texto.append("Rechazados: ").append(r.rechazados().size()).append('\n');
            r.rechazados().forEach(p -> texto.append("  • ").append(p.codigo()).append(": ")
                    .append(p.motivo()).append('\n'));
        }
        if (!r.errores().isEmpty()) {
            texto.append("Se reintentarán más tarde: ").append(r.errores().size()).append('\n');
            r.errores().forEach(e -> texto.append("  • ").append(e).append('\n'));
        }
        return texto.toString().trim();
    }

    @FXML
    private void salir() {
        Platform.exit();
    }

    @FXML
    private void acercaDe() {
        Alert alerta = new Alert(Alert.AlertType.INFORMATION);
        alerta.setTitle("Acerca de RepoSys");
        alerta.setHeaderText("RepoSys");
        alerta.setContentText("Sistema de gestión de pedidos de repostería\n"
                + "Equipo: Jesser Rodríguez y Jimmy Selva");
        alerta.showAndWait();
    }

    private void registrarAtajos(Scene escena) {
        KeyCode[] digitos = {KeyCode.DIGIT1, KeyCode.DIGIT2, KeyCode.DIGIT3, KeyCode.DIGIT4,
                KeyCode.DIGIT5, KeyCode.DIGIT6, KeyCode.DIGIT7, KeyCode.DIGIT8};
        for (int i = 0; i < MODULOS.size(); i++) {
            Modulo modulo = MODULOS.get(i);
            escena.getAccelerators().put(
                    new KeyCodeCombination(digitos[i], KeyCombination.SHORTCUT_DOWN), () -> abrir(modulo));
        }
    }

    /** Carga el módulo en el centro y devuelve su controlador (o null si aún no existe). */
    private Object abrir(Modulo modulo) {
        marcarActivo(modulo.nombre());
        URL recurso = ReposysApplication.class.getResource("views/" + modulo.fxml());
        Node vista;
        Object controlador = null;
        if (recurso == null) {
            vista = enConstruccion(modulo);
        } else {
            try {
                FXMLLoader loader = new FXMLLoader(recurso);
                vista = loader.load();
                controlador = loader.getController();
            } catch (Exception ex) {
                Alertas.error(ex);
                return null;
            }
        }
        raiz.setCenter(vista);
        controladorActual = controlador;
        Animaciones.entrar(vista);
        return controlador;
    }

    private void marcarActivo(String nombre) {
        menu.getChildren().stream()
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .forEach(b -> {
                    b.getStyleClass().remove("activo");
                    if (b.getText().equals(nombre)) {
                        b.getStyleClass().add("activo");
                    }
                });
    }

    private Node enConstruccion(Modulo modulo) {
        Label t = new Label(modulo.nombre());
        t.getStyleClass().add("titulo");
        Label m = new Label("Módulo pendiente de desarrollar"
                + (modulo.responsable() != null ? " (" + modulo.responsable() + ")" : "")
                + ". Ver DIVISION_TRABAJO.md");
        m.getStyleClass().add("nota");
        VBox caja = new VBox(10, t, m);
        caja.setAlignment(Pos.CENTER);
        return caja;
    }
}
