package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.service.FormatoReporte;
import com.desarrollo.reposys.service.JasperReporteService;
import com.desarrollo.reposys.service.ReporteService;
import com.desarrollo.reposys.util.Alertas;
import com.desarrollo.reposys.util.Tareas;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.function.Function;

final class ReporteExportacion {
    private final ReporteService servicio = new JasperReporteService();

    void comprobante(Window ventana) {
        TextInputDialog dialogo = new TextInputDialog();
        dialogo.initOwner(ventana);
        dialogo.setTitle("Comprobante de pago");
        dialogo.setHeaderText("Número del pedido");
        dialogo.showAndWait().ifPresent(texto -> {
            try {
                comprobante(ventana, Long.parseLong(texto.strip().replaceFirst("^#", "")));
            } catch (NumberFormatException error) {
                Alertas.advertencia("Ingrese un número de pedido válido.");
            }
        });
    }

    void comprobante(Window ventana, Long pedidoId) {
        exportar(ventana, "comprobante-" + pedidoId, formato -> servicio.comprobantePago(pedidoId, formato));
    }

    void pedidos(Window ventana) {
        porFechas(ventana, "pedidos-por-fechas", "Pedidos por fechas", servicio::pedidosPorFechas);
    }

    void ventas(Window ventana) {
        porFechas(ventana, "ventas-por-producto", "Ventas por producto", servicio::ventasPorProducto);
    }

    void compras(Window ventana) {
        exportar(ventana, "lista-de-compras", servicio::listaCompras);
    }

    private interface ConFechas {
        byte[] generar(LocalDate desde, LocalDate hasta, FormatoReporte formato);
    }

    private void porFechas(Window ventana, String nombre, String titulo, ConFechas reporte) {
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.initOwner(ventana);
        dialogo.setTitle(titulo);
        dialogo.setHeaderText("Rango de fechas de entrega");
        var hoy = LocalDate.now();
        DatePicker desde = new DatePicker(hoy.withDayOfMonth(1));
        DatePicker hasta = new DatePicker(hoy);
        GridPane campos = new GridPane();
        campos.setHgap(12);
        campos.setVgap(8);
        campos.addRow(0, new Label("Desde"), desde);
        campos.addRow(1, new Label("Hasta"), hasta);
        dialogo.getDialogPane().setContent(campos);
        dialogo.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        if (dialogo.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;

        LocalDate inicio = desde.getValue();
        LocalDate fin = hasta.getValue();
        if (inicio == null || fin == null || fin.isBefore(inicio)) {
            Alertas.advertencia("Seleccione un rango de fechas válido.");
            return;
        }
        exportar(ventana, nombre, formato -> reporte.generar(inicio, fin, formato));
    }

    private void exportar(Window ventana, String nombre, Function<FormatoReporte, byte[]> generar) {
        FileChooser selector = new FileChooser();
        var pdf = new FileChooser.ExtensionFilter("PDF (*.pdf)", "*.pdf");
        var excel = new FileChooser.ExtensionFilter("Excel (*.xlsx)", "*.xlsx");
        selector.getExtensionFilters().setAll(pdf, excel);
        selector.setSelectedExtensionFilter(pdf);
        selector.setTitle("Guardar reporte");
        selector.setInitialFileName(nombre);
        var archivo = selector.showSaveDialog(ventana);
        if (archivo == null) return;
        var formato = selector.getSelectedExtensionFilter() == excel ? FormatoReporte.EXCEL : FormatoReporte.PDF;
        String extension = formato == FormatoReporte.EXCEL ? ".xlsx" : ".pdf";
        String ruta = archivo.getAbsolutePath();
        if (!ruta.toLowerCase(java.util.Locale.ROOT).endsWith(extension)) ruta += extension;
        Path destino = Path.of(ruta);
        if (!destino.equals(archivo.toPath().toAbsolutePath()) && Files.exists(destino)
                && !Alertas.confirmar("¿Reemplazar " + destino.getFileName() + "?")) return;

        Alert progreso = new Alert(Alert.AlertType.INFORMATION);
        progreso.initOwner(ventana);
        progreso.setTitle("Generar reporte");
        progreso.setHeaderText("Generando " + destino.getFileName());
        var barra = new ProgressBar();
        barra.setPrefWidth(260);
        progreso.getDialogPane().setContent(barra);
        progreso.getDialogPane().lookupButton(ButtonType.OK).setVisible(false);
        progreso.setOnCloseRequest(evento -> evento.consume());

        var tarea = Tareas.enSegundoPlano("exportar-reporte", () -> {
            byte[] datos = generar.apply(formato);
            Path temporal = Files.createTempFile(destino.getParent(), "reposys-", ".tmp");
            try {
                Files.write(temporal, datos);
                try {
                    return Files.move(temporal, destino, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (java.nio.file.AtomicMoveNotSupportedException error) {
                    return Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporal);
            }
        }, resultado -> {
            progreso.setOnCloseRequest(null);
            progreso.close();
            Alertas.info("Reporte guardado en " + resultado);
        }, error -> {
            progreso.setOnCloseRequest(null);
            progreso.close();
            Alertas.error(error);
        });
        barra.progressProperty().bind(tarea.progressProperty());
        progreso.show();
    }
}
