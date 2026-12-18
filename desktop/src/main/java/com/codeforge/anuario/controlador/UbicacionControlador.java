/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.UbicacionMuggle;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.utiles.Avisos;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.stage.Stage;

/**
 * Formulario del lugar muggle de una ficha.
 *
 * <p>El contrato guarda un punto y su nombre: latitud y longitud decimales
 * (WGS 84) y el sitio tal y como se diría en una conversación. Los tres campos
 * van juntos: el servidor rechaza una ubicación a medias.</p>
 */
public final class UbicacionControlador {

    /** Servicio de escritura. */
    private final FichaServicio servicio;

    /** Ficha que se edita. */
    private final Personaje personaje;

    /** Ficha guardada, o {@code null}. */
    private Personaje guardada;

    @FXML private Label subtitulo;
    @FXML private TextField lugarNombre;
    @FXML private TextField latitud;
    @FXML private TextField longitud;
    @FXML private Label error;
    @FXML private ProgressIndicator progreso;
    @FXML private Button guardar;

    /**
     * Crea el formulario.
     *
     * @param servicio escrituras de fichas
     * @param personaje ficha a la que se cambia el lugar
     */
    public UbicacionControlador(FichaServicio servicio, Personaje personaje) {
        this.servicio = servicio;
        this.personaje = personaje;
    }

    /** Rellena el formulario con la ubicación actual, si la hay. */
    @FXML
    private void initialize() {
        subtitulo.setText(personaje.nombre());
        UbicacionMuggle lugar = personaje.ubicacionMuggle();
        if (lugar != null) {
            lugarNombre.setText(lugar.nombreLugar());
            latitud.setText(String.valueOf(lugar.latitud()).replace('.', ','));
            longitud.setText(String.valueOf(lugar.longitud()).replace('.', ','));
        }
        Platform.runLater(lugarNombre::requestFocus);
    }

    /**
     * Ficha guardada al cerrar.
     *
     * @return ficha con la nueva ubicación, o {@code null} si se canceló
     */
    public Personaje resultado() {
        return guardada;
    }

    /** Valida y guarda la ubicación. */
    @FXML
    private void guardarUbicacion() {
        limpiarError();
        String lugar = lugarNombre.getText() == null ? "" : lugarNombre.getText().trim();
        if (lugar.isEmpty()) {
            marcar(lugarNombre, true);
            mostrarError("El nombre del lugar es obligatorio.");
            return;
        }
        marcar(lugarNombre, false);
        Double lat;
        Double lon;
        try {
            lat = Avisos.decimal(latitud.getText(), "Latitud");
            lon = Avisos.decimal(longitud.getText(), "Longitud");
        } catch (IllegalArgumentException fallo) {
            mostrarError(fallo.getMessage());
            return;
        }
        if (lat == null || lon == null) {
            marcar(latitud, lat == null);
            marcar(longitud, lon == null);
            mostrarError("Hacen falta la latitud y la longitud.");
            return;
        }
        if (lat < -90 || lat > 90) {
            marcar(latitud, true);
            mostrarError("La latitud va de -90 a 90.");
            return;
        }
        if (lon < -180 || lon > 180) {
            marcar(longitud, true);
            mostrarError("La longitud va de -180 a 180.");
            return;
        }
        marcar(latitud, false);
        marcar(longitud, false);
        UbicacionMuggle destino = new UbicacionMuggle(lat, lon, lugar);
        Task<Personaje> tarea = new Task<>() {
            @Override
            protected Personaje call() throws Exception {
                return servicio.guardarUbicacion(personaje.id(), destino);
            }
        };
        tarea.setOnSucceeded(evento -> {
            guardada = tarea.getValue();
            cerrar();
        });
        tarea.setOnFailed(evento -> {
            marcarCargando(false);
            mostrarError(Avisos.mensaje(tarea.getException()));
        });
        marcarCargando(true);
        Thread hilo = new Thread(tarea, "anuario-guardar-ubicacion");
        hilo.setDaemon(true);
        hilo.start();
    }

    /** Cierra sin guardar. */
    @FXML
    private void cancelar() {
        cerrar();
    }

    /**
     * Marca un campo con el borde de error.
     *
     * @param campo control afectado
     * @param mal   estado deseado
     */
    private static void marcar(TextInputControl campo, boolean mal) {
        campo.getStyleClass().remove("entrada--mal");
        if (mal) {
            campo.getStyleClass().add("entrada--mal");
        }
    }

    /**
     * Muestra un error bajo el formulario.
     *
     * @param texto mensaje para el usuario
     */
    private void mostrarError(String texto) {
        error.setText(texto);
        error.setAccessibleText(texto);
        error.setVisible(true);
        error.setManaged(true);
        error.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /** Esconde el aviso de error. */
    private void limpiarError() {
        error.setText("");
        error.setAccessibleText("Error del formulario");
        error.setVisible(false);
        error.setManaged(false);
    }

    /**
     * Bloquea el formulario mientras se guarda.
     *
     * @param cargando estado deseado
     */
    private void marcarCargando(boolean cargando) {
        progreso.setVisible(cargando);
        progreso.setManaged(cargando);
        guardar.setDisable(cargando);
        guardar.setText(cargando ? "Guardando…" : "Guardar");
        guardar.setAccessibleText(cargando ? "Guardando la ubicación" : "Guardar la ubicación");
    }

    /** Cierra la ventana del diálogo. */
    private void cerrar() {
        ((Stage) lugarNombre.getScene().getWindow()).close();
    }
}
