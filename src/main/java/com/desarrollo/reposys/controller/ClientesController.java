package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.model.Cliente;
import com.desarrollo.reposys.service.ClienteService;
import com.desarrollo.reposys.util.Alertas;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.scene.control.*;

public class ClientesController {

    @FXML private TableView<Cliente> tabla;
    @FXML private TableColumn<Cliente, String> colNombre;
    @FXML private TableColumn<Cliente, String> colTelefono;
    @FXML private TableColumn<Cliente, String> colDireccion;
    @FXML private TextField txtBuscar;
    @FXML private TextField txtNombre;
    @FXML private TextField txtTelefono;
    @FXML private TextField txtDireccion;
    @FXML private TextArea txtNotas;
    @FXML private Label tituloFormulario;
    @FXML private Button btnEliminar;

    private final ClienteService servicio = new ClienteService();
    private Cliente seleccionado;

    @FXML
    private void initialize() {
        colNombre.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNombre()));
        colTelefono.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getTelefono()));
        colDireccion.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDireccion()));
        tabla.getSelectionModel().selectedItemProperty().addListener((o, a, n) -> {
            if (n != null) mostrar(n);
        });
        txtBuscar.textProperty().addListener((o, a, n) -> refrescar());
        limpiar();
        refrescar();
    }

    @FXML
    private void guardar() {
        try {
            Cliente cliente = seleccionado != null ? seleccionado : new Cliente();
            cliente.setNombre(txtNombre.getText());
            cliente.setTelefono(txtTelefono.getText());
            cliente.setDireccion(txtDireccion.getText());
            cliente.setNotas(txtNotas.getText());
            servicio.guardar(cliente);
            limpiar();
            refrescar();
        } catch (Exception e) {
            Alertas.error(e);
            refrescar();
        }
    }

    @FXML
    private void eliminar() {
        if (seleccionado == null) {
            Alertas.advertencia("Seleccione un cliente de la tabla.");
            return;
        }
        if (Alertas.confirmar("¿Eliminar \"" + seleccionado.getNombre() + "\"?")) {
            try {
                servicio.eliminar(seleccionado.getId());
                limpiar();
                refrescar();
            } catch (Exception e) {
                Alertas.error(e);
            }
        }
    }

    @FXML
    private void nuevo() {
        limpiar();
        txtNombre.requestFocus();
    }

    private void limpiar() {
        seleccionado = null;
        tituloFormulario.setText("Nuevo cliente");
        btnEliminar.setDisable(true);
        tabla.getSelectionModel().clearSelection();
        txtNombre.clear();
        txtTelefono.clear();
        txtDireccion.clear();
        txtNotas.clear();
    }

    private void mostrar(Cliente cliente) {
        seleccionado = cliente;
        tituloFormulario.setText("Editar cliente");
        btnEliminar.setDisable(false);
        txtNombre.setText(cliente.getNombre());
        txtTelefono.setText(cliente.getTelefono());
        txtDireccion.setText(cliente.getDireccion());
        txtNotas.setText(cliente.getNotas());
    }

    private void refrescar() {
        try {
            tabla.getItems().setAll(servicio.buscar(txtBuscar == null ? "" : txtBuscar.getText()));
            tabla.setPlaceholder(new Label("Sin clientes registrados"));
        } catch (Exception e) {
            tabla.getItems().clear();
            tabla.setPlaceholder(new Label("Sin conexión a la base de datos"));
        }
    }
}
