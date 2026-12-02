package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.api.SupabaseImagenesClient;
import com.desarrollo.reposys.model.*;
import com.desarrollo.reposys.service.*;
import com.desarrollo.reposys.util.*;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

public class ProductosController {
    @FXML private TableView<Producto> productos;
    @FXML private TableView<ItemReceta> receta;
    @FXML private TableColumn<Producto, String> nombre, precio, costo, margen;
    @FXML private TableColumn<Producto, Producto> foto;
    @FXML private TableColumn<ItemReceta, String> insumo, cantidad;
    @FXML private TextField txtNombre, txtPrecio, txtPreparacion, txtHorno, txtCapacidad, txtCantidad;
    @FXML private TextArea descripcion;
    @FXML private ComboBox<Ingrediente> ingredientes;
    @FXML private Label resumen;
    @FXML private Label tituloEditor;
    @FXML private ScrollPane scrollEditor;
    @FXML private Button guardar, desactivar;
    @FXML private ImageView imagen;
    @FXML private Button adjuntarImagen;

    private final ProductoService servicio = new ProductoService();
    private final SupabaseImagenesClient imagenes = new SupabaseImagenesClient();

    @FXML private void initialize() {
        foto.setCellValueFactory(c -> new javafx.beans.property.ReadOnlyObjectWrapper<>(c.getValue()));
        foto.setCellFactory(columna -> new TableCell<>() {
            private final ImageView miniatura = new ImageView();
            {
                miniatura.setFitWidth(64);
                miniatura.setFitHeight(48);
                miniatura.setPreserveRatio(true);
            }

            @Override
            protected void updateItem(Producto p, boolean vacio) {
                super.updateItem(p, vacio);
                if (vacio || p == null) {
                    setGraphic(null);
                } else {
                    mostrarEn(miniatura, p, 64, 48);
                    setGraphic(miniatura);
                }
            }
        });
        nombre.setCellValueFactory(c -> texto(c.getValue().getNombre()));
        precio.setCellValueFactory(c -> texto(Formato.cordobas(c.getValue().getPrecioVenta())));
        costo.setCellValueFactory(c -> texto(Formato.cordobas(ProductoService.costoUnitario(c.getValue()))));
        margen.setCellValueFactory(c -> texto(ProductoService.margenPorcentaje(c.getValue()) + " %"));
        insumo.setCellValueFactory(c -> texto(c.getValue().getIngrediente().getNombre()));
        cantidad.setCellValueFactory(c -> texto(Formato.cantidad(c.getValue().getCantidad())
                + " " + c.getValue().getIngrediente().getUnidad().getSimbolo()));
        productos.getSelectionModel().selectedItemProperty().addListener((obs, anterior, seleccionado) -> mostrar(seleccionado));
        receta.getSelectionModel().selectedItemProperty().addListener((obs, anterior, seleccionado) -> {
            if (seleccionado != null) {
                ingredientes.setValue(seleccionado.getIngrediente());
                txtCantidad.setText(seleccionado.getCantidad().toPlainString());
            }
        });
        txtPrecio.textProperty().addListener((obs, anterior, nuevo) -> actualizarResumen());
        limpiarSeleccion();
        refrescar();
    }

    @FXML private void nuevo() {
        limpiarSeleccion();
        txtNombre.requestFocus();
    }

    private void limpiarSeleccion() {
        boolean habiaSeleccion = productos.getSelectionModel().getSelectedItem() != null;
        productos.getSelectionModel().clearSelection();
        if (!habiaSeleccion) mostrar(null);
    }

    private void mostrar(Producto seleccionado) {
        Producto p = seleccionado == null ? new Producto() : seleccionado;
        tituloEditor.setText(seleccionado == null ? "Nuevo producto" : "Editar producto");
        scrollEditor.setVvalue(0);
        receta.getItems().setAll(p.getReceta());
        ingredientes.setValue(null);
        txtCantidad.clear();
        txtNombre.setText(p.getNombre());
        descripcion.setText(p.getDescripcion());
        mostrarImagen(p.getImagenRuta());
        txtPrecio.setText(p.getPrecioVenta().toPlainString());
        txtPreparacion.setText(Integer.toString(p.getMinutosPreparacion()));
        txtHorno.setText(Integer.toString(p.getMinutosHorno()));
        txtCapacidad.setText(Integer.toString(p.getUnidadesPorHorneada()));
        actualizarResumen();
    }

    @FXML private void agregarIngrediente() {
        Ingrediente ingrediente = ingredientes.getValue();
        if (ingrediente == null) {
            Alertas.advertencia("Seleccione un ingrediente.");
            return;
        }
        try {
            var cantidadNueva = Formato.leerDecimal(txtCantidad.getText(), "Cantidad");
            if (cantidadNueva.signum() <= 0) throw new ReglaNegocioException("La cantidad debe ser mayor que cero.");
            ItemReceta item = new ItemReceta(null, ingrediente, cantidadNueva);
            for (int i = 0; i < receta.getItems().size(); i++) {
                ItemReceta anterior = receta.getItems().get(i);
                if (anterior.getIngrediente().getId().equals(ingrediente.getId())) {
                    receta.getItems().set(i, item);
                    actualizarResumen();
                    return;
                }
            }
            receta.getItems().add(item);
            actualizarResumen();
        } catch (ReglaNegocioException error) {
            Alertas.error(error);
        }
    }

    @FXML private void quitarIngrediente() {
        receta.getItems().remove(receta.getSelectionModel().getSelectedItem());
        actualizarResumen();
    }

    @FXML private void guardar() {
        if (guardar.isDisabled()) return;
        try {
            Producto p = new Producto();
            Producto seleccionado = productos.getSelectionModel().getSelectedItem();
            if (seleccionado != null) p.setId(seleccionado.getId());
            p.setNombre(txtNombre.getText().trim());
            p.setDescripcion(descripcion.getText());
            p.setPrecioVenta(Formato.leerDecimal(txtPrecio.getText(), "Precio de venta"));
            p.setMinutosPreparacion(entero(txtPreparacion, "Preparación"));
            p.setMinutosHorno(entero(txtHorno, "Horneado"));
            p.setUnidadesPorHorneada(entero(txtCapacidad, "Unidades por horneada"));
            receta.getItems().forEach(i -> p.agregarIngrediente(i.getIngrediente(), i.getCantidad()));
            ejecutar(() -> servicio.guardar(p), resultado -> refrescar(resultado.getId()));
        } catch (ReglaNegocioException error) {
            Alertas.error(error);
        }
    }

    @FXML private void desactivar() {
        Producto seleccionado = productos.getSelectionModel().getSelectedItem();
        if (seleccionado == null || guardar.isDisabled()) return;
        if (!Alertas.confirmar("¿Desactivar " + seleccionado.getNombre() + "?")) return;
        ejecutar(() -> {
            servicio.desactivar(seleccionado.getId());
            return null;
        }, resultado -> refrescar());
    }

    private void refrescar() {
        refrescar(null);
    }

    private void refrescar(Long productoId) {
        ejecutar(() -> new Datos(servicio.listarActivos(), new InventarioService().listarActivos()), datos -> {
            productos.getItems().setAll(datos.productos());
            ingredientes.getItems().setAll(datos.ingredientes());
            limpiarSeleccion();
            if (productoId != null) {
                datos.productos().stream().filter(p -> productoId.equals(p.getId())).findFirst()
                        .ifPresent(p -> productos.getSelectionModel().select(p));
            }
        });
    }

    @FXML private void adjuntarImagen() {
        if (adjuntarImagen.isDisabled()) return;
        Producto seleccionado = productos.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            Alertas.advertencia("Guarde o seleccione un producto antes de adjuntar la imagen.");
            return;
        }
        FileChooser selector = new FileChooser();
        selector.setTitle("Elegir imagen del producto");
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("Imágenes PNG y JPEG",
                "*.png", "*.jpg", "*.jpeg"));
        var archivo = selector.showOpenDialog(productos.getScene().getWindow());
        if (archivo == null) return;
        ejecutar(() -> servicio.adjuntarImagen(seleccionado.getId(), archivo.toPath()), ruta -> {
            seleccionado.setImagenRuta(ruta);
            if (productos.getSelectionModel().getSelectedItem() == seleccionado) mostrarImagen(ruta);
        });
    }

    /** Foto propia si existe; si no, la ilustración predeterminada según el nombre. */
    private void mostrarImagen(String ruta) {
        Producto actual = productos.getSelectionModel().getSelectedItem();
        if (actual == null) {
            imagen.setImage(null);
            return;
        }
        actual.setImagenRuta(ruta);
        mostrarEn(imagen, actual, 250, 188);
        productos.refresh(); // la miniatura de la lista también cambia
    }

    private void mostrarEn(ImageView vista, Producto p, double ancho, double alto) {
        Image predeterminada = GaleriaPredeterminada.para(p.getNombre());
        String url = null;
        try {
            url = imagenes.urlPublica(p.getImagenRuta());
        } catch (ReglaNegocioException error) {
            // Sin Supabase configurado: se queda la ilustración.
        }
        if (url == null) {
            vista.setImage(predeterminada);
            return;
        }
        Image foto = new Image(url, ancho, alto, true, true, true);
        foto.errorProperty().addListener((obs, antes, fallo) -> {
            if (fallo && vista.getImage() == foto) vista.setImage(predeterminada);
        });
        vista.setImage(foto);
    }

    private <T> void ejecutar(Callable<T> trabajo, Consumer<T> listo) {
        guardar.setDisable(true);
        desactivar.setDisable(true);
        adjuntarImagen.setDisable(true);
        Tareas.enSegundoPlano("productos", trabajo, dato -> {
            guardar.setDisable(false);
            desactivar.setDisable(false);
            adjuntarImagen.setDisable(false);
            listo.accept(dato);
        }, error -> {
            guardar.setDisable(false);
            desactivar.setDisable(false);
            adjuntarImagen.setDisable(false);
            Alertas.error(error);
        });
    }

    private void actualizarResumen() {
        Producto muestra = new Producto();
        muestra.setReceta(receta.getItems());
        String costoUnitario = "Costo unitario " + Formato.cordobas(ProductoService.costoUnitario(muestra));
        try {
            muestra.setPrecioVenta(Formato.leerDecimal(txtPrecio.getText(), "Precio"));
            resumen.setText(costoUnitario + " · Margen " + ProductoService.margenPorcentaje(muestra) + " %");
        } catch (ReglaNegocioException error) {
            resumen.setText(costoUnitario);
        }
    }

    private int entero(TextField campo, String nombreCampo) {
        try {
            return Integer.parseInt(campo.getText().trim());
        } catch (NumberFormatException error) {
            throw new ReglaNegocioException(nombreCampo + " debe ser un número entero.");
        }
    }

    private ReadOnlyStringWrapper texto(String valor) {
        return new ReadOnlyStringWrapper(valor);
    }

    private record Datos(List<Producto> productos, List<Ingrediente> ingredientes) {}
}
