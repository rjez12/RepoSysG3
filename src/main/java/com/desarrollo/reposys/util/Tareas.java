package com.desarrollo.reposys.util;

import javafx.concurrent.Task;

import java.util.concurrent.Callable;
import java.util.function.Consumer;

/** Ejecuta el trabajo fuera de JavaFX y devuelve allí el resultado. */
public final class Tareas {

    private Tareas() {
    }

    public static <T> Task<T> enSegundoPlano(String nombre, Callable<T> trabajo,
                                             Consumer<T> alTerminar, Consumer<Throwable> alFallar) {
        Task<T> tarea = new Task<>() {
            @Override
            protected T call() throws Exception {
                return trabajo.call();
            }
        };
        tarea.setOnSucceeded(e -> alTerminar.accept(tarea.getValue()));
        tarea.setOnFailed(e -> alFallar.accept(tarea.getException()));
        Thread hilo = new Thread(tarea, nombre);
        hilo.setDaemon(true);
        hilo.start();
        return tarea;
    }
}
