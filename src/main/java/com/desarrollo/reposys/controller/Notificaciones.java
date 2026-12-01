package com.desarrollo.reposys.controller;

import com.desarrollo.reposys.ReposysApplication;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * Aviso flotante en la esquina inferior derecha que desaparece solo, para avisar de
 * pedidos web sin interrumpir lo que el usuario está haciendo (a diferencia de un Alert).
 * Un clic lo cierra. Si llega otro aviso, reemplaza al anterior.
 */
final class Notificaciones {

    private static Popup actual;

    private Notificaciones() {
    }

    static void mostrar(Node referencia, String texto) {
        if (referencia.getScene() == null || referencia.getScene().getWindow() == null) {
            return;
        }
        if (actual != null) {
            actual.hide();
        }
        Label titulo = new Label("RepoSys");
        titulo.getStyleClass().add("toast-titulo");
        Label cuerpo = new Label(texto);
        cuerpo.getStyleClass().add("toast-texto");
        cuerpo.setWrapText(true);
        cuerpo.setMaxWidth(320);
        VBox caja = new VBox(4, titulo, cuerpo);
        caja.getStyleClass().add("toast");
        caja.getStylesheets().add(ReposysApplication.class.getResource("css/estilos.css").toExternalForm());

        Popup popup = new Popup();
        popup.getContent().add(caja);
        popup.setAutoFix(true);
        caja.setOnMouseClicked(e -> popup.hide());

        Window ventana = referencia.getScene().getWindow();
        popup.show(ventana);
        Bounds b = caja.getBoundsInLocal();
        popup.setX(ventana.getX() + ventana.getWidth() - b.getWidth() - 28);
        popup.setY(ventana.getY() + ventana.getHeight() - b.getHeight() - 28);
        actual = popup;

        caja.setOpacity(0);
        FadeTransition entrar = new FadeTransition(Duration.millis(200), caja);
        entrar.setToValue(1);
        FadeTransition salir = new FadeTransition(Duration.millis(400), caja);
        salir.setToValue(0);
        SequentialTransition secuencia = new SequentialTransition(entrar, new PauseTransition(Duration.seconds(7)), salir);
        secuencia.setOnFinished(e -> popup.hide());
        secuencia.play();
    }
}
