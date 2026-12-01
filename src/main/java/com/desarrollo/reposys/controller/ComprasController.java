package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.api.TipoCambio;
import com.desarrollo.reposys.api.TipoCambioApiClient;
import com.desarrollo.reposys.service.ItemCompra;
import com.desarrollo.reposys.service.ListaComprasService;
import com.desarrollo.reposys.util.Alertas;
import com.desarrollo.reposys.util.Formato;
import com.desarrollo.reposys.util.Tareas;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.stage.FileChooser;

import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Function;

public class ComprasController {
    @FXML private TableView<ItemCompra> tabla;
    @FXML private TableColumn<ItemCompra, String> ingrediente, requerido, existencia, cantidad, costo;
    @FXML private Label total, dolares, fuente;
    @FXML private Button exportar, actualizar;

    private final ListaComprasService servicio = new ListaComprasService();

    @FXML private void initialize() {
        columna(ingrediente, i -> i.ingrediente().getNombre());
        columna(requerido, i -> Formato.cantidad(i.requeridoPorPedidos()));
        columna(existencia, i -> Formato.cantidad(i.existencia()));
        columna(cantidad, i -> Formato.cantidad(i.cantidadAComprar()) + " " + i.ingrediente().getUnidad().getSimbolo());
        columna(costo, i -> Formato.cordobas(i.costoEstimado()));
        refrescar();
    }

    private void columna(TableColumn<ItemCompra, String> col, Function<ItemCompra, String> valor) {
        col.setCellValueFactory(c -> new ReadOnlyStringWrapper(valor.apply(c.getValue())));
    }

    @FXML private void refrescar() {
        actualizar.setDisable(true);
        exportar.setDisable(true);
        Tareas.enSegundoPlano("compras", servicio::generar, lista -> {
            tabla.getItems().setAll(lista);
            BigDecimal monto = servicio.costoTotal(lista);
            total.setText(Formato.cordobas(monto));
            exportar.setDisable(false);
            dolares.setText("Consultando tipo de cambio…");
            fuente.setText("");
            Tareas.enSegundoPlano("cambio-compras", new TipoCambioApiClient()::obtener,
                    tasa -> mostrarDolares(monto, tasa), error -> {
                        dolares.setText("Tipo de cambio no disponible");
                        actualizar.setDisable(false);
                    });
        }, error -> {
            actualizar.setDisable(false);
            Alertas.error(error);
        });
    }

    private void mostrarDolares(BigDecimal monto, TipoCambio tasa) {
        dolares.setText(Formato.dolares(monto.divide(tasa.cordobasPorDolar(), 2, RoundingMode.HALF_UP)));
        fuente.setText("1 US$ = " + Formato.cordobas(tasa.cordobasPorDolar())
                + (tasa.enLinea() ? "" : " · tasa de respaldo"));
        actualizar.setDisable(false);
    }

    @FXML private void exportarCsv() {
        if (exportar.isDisabled()) return;
        FileChooser selector = new FileChooser();
        selector.setTitle("Guardar lista de compras");
        selector.setInitialFileName("lista-de-compras.csv");
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV (*.csv)", "*.csv"));
        File archivo = selector.showSaveDialog(tabla.getScene().getWindow());
        if (archivo == null) return;

        List<ItemCompra> lista = List.copyOf(tabla.getItems());
        Tareas.enSegundoPlano("exportar-compras", () -> {
            StringBuilder csv = new StringBuilder("\ufeffIngrediente,Unidad,Requerido,Existencia,Comprar,Costo C$\r\n");
            for (ItemCompra item : lista) {
                String nombre = item.ingrediente().getNombre();
                if (nombre.stripLeading().matches("(?s)^[=+@-].*")) nombre = "'" + nombre;
                csv.append('"').append(nombre.replace("\"", "\"\"")).append("\",")
                        .append(item.ingrediente().getUnidad().getSimbolo()).append(',')
                        .append(item.requeridoPorPedidos().toPlainString()).append(',')
                        .append(item.existencia().toPlainString()).append(',')
                        .append(item.cantidadAComprar().toPlainString()).append(',')
                        .append(item.costoEstimado().setScale(2, RoundingMode.HALF_UP).toPlainString()).append("\r\n");
            }
            return Files.writeString(archivo.toPath(), csv);
        }, guardado -> {}, Alertas::error);
    }
}
