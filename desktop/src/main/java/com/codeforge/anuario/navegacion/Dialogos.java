/**
 * @author Alain
 */
package com.codeforge.anuario.navegacion;

import com.codeforge.anuario.utiles.I18n;
import com.codeforge.anuario.utiles.Tipografia;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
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
     * Da a un aviso la hoja de estilo de la aplicación, para que no aparezca
     * con el aspecto por defecto de JavaFX.
     *
     * @param alerta aviso aún sin mostrar
     */
    public static void estilizar(Alert alerta) {
        URL hoja = Dialogos.class.getResource(ESTILOS);
        if (hoja != null) {
            alerta.getDialogPane().getStylesheets().add(hoja.toExternalForm());
        }
        alerta.getDialogPane().getStyleClass().add("dialogo");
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
        cargador.setResources(I18n.bundle());
        try {
            Stage ventana = new Stage();
            Parent contenido = cargador.load();
            Parent raiz = conCabecera(contenido, titulo, ventana);
            Tipografia.aplicar(raiz);
            double extra = raiz == contenido ? 0 : 112;
            Scene escena = new Scene(raiz, ancho, alto + extra);
            escena.getStylesheets().add(estilos.toExternalForm());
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

    /**
     * Añade la cabecera nocturna a los diálogos que aún no la traen.
     *
     * <p>Los formularios antiguos empiezan con un bloque de título claro. En
     * lugar de repetir la cabecera en cada FXML, se oculta ese bloque y se
     * envuelve el contenido en la carcasa de la maqueta: cabecera con título y
     * cierre, y cuerpo con margen.</p>
     *
     * @param contenido formulario cargado
     * @param titulo    título de la ventana
     * @param ventana   ventana que se cerrará con el botón
     * @return raíz con cabecera, o el mismo contenido si ya la tenía
     */
    private static Parent conCabecera(Parent contenido, String titulo, Stage ventana) {
        if (contieneClase(contenido, "dialogo__cabecera")) {
            return contenido;
        }
        if (contenido instanceof VBox caja && !caja.getChildren().isEmpty()) {
            var primero = caja.getChildren().get(0);
            if (contieneClase(primero, "dialogo__titulo")) {
                primero.setVisible(false);
                primero.setManaged(false);
            }
        }

        Label eyebrow = new Label(I18n.t("app.anuario") + " · CODEFORGE");
        eyebrow.getStyleClass().add("dialogo__eyebrow");
        Label nombre = new Label(titulo);
        nombre.getStyleClass().add("dialogo__titulo");
        nombre.setWrapText(true);
        VBox textos = new VBox(3, eyebrow, nombre);
        HBox.setHgrow(textos, Priority.ALWAYS);

        Button cerrar = new Button();
        cerrar.getStyleClass().add("dialogo__cerrar");
        cerrar.setGraphic(iconoCerrar());
        cerrar.setCancelButton(true);
        cerrar.setAccessibleText(I18n.t("comun.cerrar"));
        cerrar.setOnAction(evento -> ventana.close());

        HBox cabecera = new HBox(12, textos, cerrar);
        cabecera.getStyleClass().add("dialogo__cabecera");
        cabecera.setAlignment(Pos.TOP_LEFT);

        VBox cuerpo = new VBox(contenido);
        cuerpo.getStyleClass().add("dialogo__cuerpo");
        VBox.setVgrow(contenido, Priority.ALWAYS);
        if (contenido instanceof Region region) {
            region.setMaxWidth(Double.MAX_VALUE);
            region.setMaxHeight(Double.MAX_VALUE);
        }

        VBox raiz = new VBox(cabecera, cuerpo);
        raiz.getStyleClass().add("dialogo");
        VBox.setVgrow(cuerpo, Priority.ALWAYS);
        return raiz;
    }

    /**
     * Dibuja la cruz de cierre con el mismo trazo que los iconos de la barra.
     *
     * <p>El carácter «×» dependía de la fuente y salía diminuto y aplastado en
     * una caja de 32 px; el vector conserva el tamaño en cualquier tipografía.</p>
     *
     * @return cruz de 14 px de lado
     */
    private static SVGPath iconoCerrar() {
        SVGPath cruz = new SVGPath();
        cruz.getStyleClass().addAll("ico", "ico--claro");
        cruz.setContent("M5 5l14 14M19 5 5 19");
        cruz.setFill(Color.TRANSPARENT);
        cruz.setStroke(Color.web("#F2E8D5"));
        cruz.setStrokeWidth(1.75);
        return cruz;
    }

    /**
     * Busca una clase de estilo en un árbol de nodos.
     *
     * @param nodo  raíz donde buscar
     * @param clase clase de estilo buscada
     * @return {@code true} si algún nodo la declara
     */
    private static boolean contieneClase(javafx.scene.Node nodo, String clase) {
        if (nodo.getStyleClass().contains(clase)) {
            return true;
        }
        if (nodo instanceof Parent padre) {
            for (javafx.scene.Node hijo : padre.getChildrenUnmodifiable()) {
                if (contieneClase(hijo, clase)) {
                    return true;
                }
            }
        }
        return false;
    }
}
