package com.desarrollo.reposys;

import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.service.RecursoService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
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
            if (Boolean.getBoolean("reposys.debug")) e.printStackTrace();
            String detalle = e.getMessage() == null ? "" : e.getMessage();
            Alert a = new Alert(Alert.AlertType.ERROR,
                    "No se pudo conectar a PostgreSQL.\n\n"
                            + "Verifique que PostgreSQL esté encendido y que exista la base \"reposys\". "
                            + "Configure REPOSYS_DB_USER y REPOSYS_DB_PASSWORD en el entorno; "
                            + "no se usan credenciales por defecto.\n\n" + detalle);
            a.setHeaderText("Error de conexión");
            a.showAndWait();
        }
    }

    @Override
    public void stop() {
        // Primero el hilo de sincronización (termina su vuelta), después la base de datos
        com.desarrollo.reposys.controller.MainController.cerrarServiciosNube();
        JPAUtil.cerrar();
    }
}
