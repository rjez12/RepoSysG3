package com.desarrollo.reposys.util;

import com.desarrollo.reposys.service.ReglaNegocioException;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

public final class Alertas {

    private Alertas() {
    }

    public static void info(String mensaje) {
        mostrar(Alert.AlertType.INFORMATION, "Información", mensaje);
    }

    public static void advertencia(String mensaje) {
        mostrar(Alert.AlertType.WARNING, "Atención", mensaje);
    }

    /** Muestra el mensaje de una regla de negocio tal cual; los errores técnicos, resumidos. */
    public static void error(Throwable e) {
        if (e instanceof ReglaNegocioException) {
            advertencia(e.getMessage());
        } else {
            e.printStackTrace();
            mostrar(Alert.AlertType.ERROR, "Error", "Ocurrió un error inesperado:\n" + e.getMessage());
        }
    }

    public static boolean confirmar(String mensaje) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, mensaje, ButtonType.YES, ButtonType.NO);
        a.setHeaderText(null);
        a.setTitle("Confirmar");
        ajustarTamano(a);
        return a.showAndWait().filter(b -> b == ButtonType.YES).isPresent();
    }

    private static void mostrar(Alert.AlertType tipo, String titulo, String mensaje) {
        Alert a = new Alert(tipo, mensaje, ButtonType.OK);
        a.setHeaderText(null);
        a.setTitle(titulo);
        ajustarTamano(a);
        a.showAndWait();
    }

    /** Los mensajes largos (resúmenes, motivos de rechazo) se ajustan en vez de cortarse con "…". */
    private static void ajustarTamano(Alert a) {
        a.getDialogPane().setPrefWidth(560);
        a.getDialogPane().setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        a.setResizable(true);
    }
}
