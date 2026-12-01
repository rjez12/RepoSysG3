package com.desarrollo.reposys.util;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.util.Duration;

/** Una transición activa por nodo. */
public final class Animaciones {

    private static final String CLAVE = "reposys.animacion";
    private static final Duration ENTRADA = Duration.millis(200);

    private Animaciones() {
    }

    public static void entrar(Node nodo) {
        FadeTransition fade = new FadeTransition(ENTRADA, nodo);
        fade.setFromValue(0);
        fade.setToValue(1);
        TranslateTransition mover = new TranslateTransition(ENTRADA, nodo);
        mover.setFromY(8);
        mover.setToY(0);
        reproducir(nodo, new ParallelTransition(fade, mover));
    }

    public static void resaltar(Node nodo) {
        nodo.getStyleClass().add("resaltada");
        FadeTransition bajar = new FadeTransition(Duration.millis(180), nodo);
        bajar.setFromValue(1);
        bajar.setToValue(0.55);
        FadeTransition subir = new FadeTransition(Duration.millis(220), nodo);
        subir.setToValue(1);
        SequentialTransition destello = new SequentialTransition(bajar, subir);
        destello.setCycleCount(2);
        destello.setOnFinished(e -> nodo.getStyleClass().remove("resaltada"));
        reproducir(nodo, destello);
    }

    private static void reproducir(Node nodo, Animation animacion) {
        if (nodo.getProperties().get(CLAVE) instanceof Animation anterior) {
            anterior.stop();
            nodo.getStyleClass().remove("resaltada");
        }
        nodo.setOpacity(1);
        nodo.setTranslateY(0);
        nodo.getProperties().put(CLAVE, animacion);
        animacion.play();
    }
}
