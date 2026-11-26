package com.codeforge.anuario.navegacion;

import com.codeforge.anuario.utiles.Tipografia;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.net.URL;

/**
 * Ventanas modales del anuario.
 *
 * <p>Los formularios de alta, ubicación, medios e importación se cargan con su
 * propio FXML y su propio controlador, igual que las pantallas, y comparten la
 * hoja de estilo. Se abren como ventanas modales sobre la principal: mientras
 * están abiertas no se puede tocar el listado, lo que evita editar dos veces la
 * misma ficha por accidente.</p>
 */
public final class Dialogos {

    /** Raíz de los recursos de vista. */
    private static final String VISTAS = "/com/codeforge/anuario/vista/";

    /** Hoja de estilo del contrato de diseño. */
    private static final String ESTILOS = "/com/codeforge/anuario/estilos/anuario.css";

    private Dialogos() {
    }

    /**
     * Carga un formulario y lo muestra en modal, bloqueando hasta que se cierre.
     *
     * @param archivo     nombre del FXML dentro de {@code vista}
     * @param controlador controlador ya construido con sus dependencias
     * @param titulo      título de la ventana
     * @param ancho       ancho en píxeles
     * @param alto        alto en píxeles
     * @param duenio      ventana principal, o {@code null} si no la hay
     */
    public static void abrir(String archivo, Object controlador, String titulo,
                             double ancho, double alto, Window duenio) {
        URL vista = Dialogos.class.getResource(VISTAS + archivo);
        URL estilos = Dialogos.class.getResource(ESTILOS);
        if (vista == null || estilos == null) {
            throw new IllegalStateException("Faltan recursos para el diálogo " + archivo);
        }
        FXMLLoader cargador = new FXMLLoader(vista);
        cargador.setControllerFactory(tipo -> controlador);
        try {
            Parent raiz = cargador.load();
            Tipografia.aplicar(raiz);
            Scene escena = new Scene(raiz, ancho, alto);
            escena.getStylesheets().add(estilos.toExternalForm());
            Stage ventana = new Stage();
            ventana.initModality(Modality.WINDOW_MODAL);
            if (duenio != null) {
                ventana.initOwner(duenio);
            }
            ventana.setTitle(titulo);
            ventana.setScene(escena);
            ventana.setResizable(false);
            ventana.showAndWait();
        } catch (IOException fallo) {
            throw new IllegalStateException("No se pudo cargar el diálogo " + archivo, fallo);
        }
    }
}
