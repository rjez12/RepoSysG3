package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.ReposysApplication;
import com.desarrollo.reposys.util.Alertas;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

import java.net.URL;
import java.util.List;

/** Ventana principal: menú lateral que carga cada módulo en el centro. */
public class MainController {

    @FXML private BorderPane raiz;
    @FXML private VBox menu;

    @FXML
    private void initialize() {
        abrir("inicio-view.fxml", "Inicio");
    }

    // Persona 1 (Jesser): pedidos, clientes y pagos
    @FXML private void irInicio(javafx.event.ActionEvent e) { abrir("inicio-view.fxml", "Inicio"); }
    @FXML private void irPedidos(javafx.event.ActionEvent e) { abrir("pedidos-view.fxml", "Pedidos — Jesser"); }
    @FXML private void irClientes(javafx.event.ActionEvent e) { abrir("clientes-view.fxml", "Clientes — Jesser"); }
    @FXML private void irPagos(javafx.event.ActionEvent e) { abrir("pagos-view.fxml", "Pagos — Jesser"); }

    // Persona 2 (Jimmy): producción e inventario
    @FXML private void irIngredientes(javafx.event.ActionEvent e) { abrir("ingredientes-view.fxml", "Ingredientes — Jimmy"); }
    @FXML private void irProductos(javafx.event.ActionEvent e) { abrir("productos-view.fxml", "Productos y recetas — Jimmy"); }
    @FXML private void irPlanificacion(javafx.event.ActionEvent e) { abrir("planificacion-view.fxml", "Planificación — Jimmy"); }
    @FXML private void irCompras(javafx.event.ActionEvent e) { abrir("compras-view.fxml", "Lista de compras — Jimmy"); }

    @FXML private void salir() { javafx.application.Platform.exit(); }
    @FXML private void acercaDe() {
        javafx.scene.control.Alert alerta = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION);
        alerta.setTitle("Acerca de RepoSys");
        alerta.setHeaderText("RepoSys");
        alerta.setContentText("Sistema de gestión de repostería\nEquipo: Jesser Rodríguez y Jimmy Selva");
        alerta.showAndWait();
    }

    private void abrir(String fxml, String titulo) {
        marcarActivo(titulo.contains(" — ") ? titulo.substring(0, titulo.indexOf(" — ")) : titulo);
        URL recurso = ReposysApplication.class.getResource("views/" + fxml);
        if (recurso == null) {
            raiz.setCenter(enConstruccion(titulo));
            return;
        }
        try {
            Node vista = FXMLLoader.load(recurso);
            raiz.setCenter(vista);
        } catch (Exception ex) {
            Alertas.error(ex);
        }
    }

    private void marcarActivo(String modulo) {
        List<Node> botones = menu.getChildren();
        botones.forEach(b -> b.getStyleClass().remove("activo"));
        botones.stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getText().equals(modulo)).findFirst()
                .ifPresent(b -> b.getStyleClass().add("activo"));
    }

    private Node enConstruccion(String titulo) {
        Label t = new Label(titulo);
        t.getStyleClass().add("titulo");
        Label m = new Label("Módulo pendiente de desarrollar. Ver DIVISION_TRABAJO.md");
        VBox caja = new VBox(10, t, m);
        caja.setAlignment(Pos.CENTER);
        return caja;
    }
}
