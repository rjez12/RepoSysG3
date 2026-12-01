package com.desarrollo.reposys;

import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.service.RecursoService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.TextArea;
import javafx.scene.layout.Region;
import javafx.stage.Stage;

public class ReposysApplication extends Application {

    @Override
    public void start(Stage stage) throws Exception {
        verificarConexion();

        FXMLLoader loader = new FXMLLoader(ReposysApplication.class.getResource("views/main-view.fxml"));
        Scene scene = new Scene(loader.load(), 1200, 760);
        scene.getStylesheets().add(ReposysApplication.class.getResource("css/estilos.css").toExternalForm());
        stage.setTitle("RepoSys - Gestión de pedidos de repostería");
        stage.setMinWidth(1000);
        stage.setMinHeight(640);
        stage.setScene(scene);
        stage.show();
    }

    /** Conecta (y crea las tablas) antes de mostrar la ventana; si falla, explica cómo configurarlo. */
    private void verificarConexion() {
        try {
            JPAUtil.getEntityManagerFactory();
            new RecursoService().crearRecursosPorDefecto();
        } catch (Exception e) {
            String causa = causaRaiz(e);
            // El motivo siempre queda en la consola; la traza completa sólo con -Dreposys.debug=true
            System.err.println("No se pudo conectar a la base de datos: " + causa);
            if (Boolean.getBoolean("reposys.debug")) {
                e.printStackTrace();
            }
            Alert a = new Alert(Alert.AlertType.ERROR,
                    "No se pudo conectar a la base de datos.\n\nMotivo: " + causa + "\n\n"
                            + "Revise REPOSYS_DB_URL, REPOSYS_DB_USER, REPOSYS_DB_PASSWORD y, si la base "
                            + "está en Supabase, REPOSYS_DB_SCHEMA=reposys. Más detalles abajo.");
            a.setHeaderText("Error de conexión");
            TextArea detalle = new TextArea(cadenaDeCausas(e));
            detalle.setEditable(false);
            detalle.setWrapText(true);
            detalle.setPrefRowCount(8);
            a.getDialogPane().setExpandableContent(detalle);
            a.getDialogPane().setPrefWidth(620);
            a.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
            a.setResizable(true);
            a.showAndWait();
        }
    }

    /** El mensaje más específico: el de la excepción más profunda (p. ej. "password authentication failed"). */
    static String causaRaiz(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        String m = t.getMessage();
        return m == null || m.isBlank() ? t.getClass().getSimpleName() : m;
    }

    private static String cadenaDeCausas(Throwable e) {
        StringBuilder texto = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            texto.append(t.getClass().getSimpleName()).append(": ").append(t.getMessage()).append('\n');
        }
        return texto.toString().trim();
    }

    @Override
    public void stop() {
        // Primero el hilo de sincronización (termina su vuelta), después la base de datos
        com.desarrollo.reposys.controller.MainController.cerrarServiciosNube();
        JPAUtil.cerrar();
    }
}
