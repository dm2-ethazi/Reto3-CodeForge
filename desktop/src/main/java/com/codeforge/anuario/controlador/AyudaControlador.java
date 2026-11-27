package com.codeforge.anuario.controlador;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.stage.Stage;

/**
 * Ayuda breve de la aplicación.
 *
 * <p>Recoge los atajos y las pautas de accesibilidad que el contrato exige en
 * el apartado 9.4, para que estén a mano sin salir de la ventana.</p>
 */
public final class AyudaControlador {

    @FXML private Label titulo;

    /** Cierra la ventana modal. */
    @FXML
    private void cerrar() {
        if (titulo != null && titulo.getScene() != null
                && titulo.getScene().getWindow() instanceof Stage stage) {
            stage.close();
        }
    }
}
