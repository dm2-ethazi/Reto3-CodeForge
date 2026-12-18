/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.stage.Stage;

/**
 * Ayuda breve de la aplicación.
 *
 * <p>Recoge los atajos y las pautas de accesibilidad que el contrato exige en
 * el apartado 9.4, para que estén a mano sin salir de la ventana.</p>
 */
public final class AyudaControlador {

    /**
     * Cierra la ventana modal.
     *
     * <p>La ventana se toma del propio botón que dispara la acción, no de un
     * campo concreto del formulario: así la X y {@code Esc} siguen cerrando
     * aunque la cabecera cambie de controles.</p>
     *
     * @param evento clic en la X o pulsación de {@code Esc}
     */
    @FXML
    private void cerrar(ActionEvent evento) {
        if (evento.getSource() instanceof Node origen && origen.getScene() != null
                && origen.getScene().getWindow() instanceof Stage stage) {
            stage.close();
        }
    }
}
