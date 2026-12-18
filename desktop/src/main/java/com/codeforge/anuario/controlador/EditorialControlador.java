/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.DocumentoXml;
import com.codeforge.anuario.modelo.Editorial;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.servicio.EditorialServicio;
import com.codeforge.anuario.utiles.Avisos;
import com.codeforge.anuario.utiles.Formato;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

/**
 * Diálogo del bloque editorial XML.
 *
 * <p>El editorial no se guarda en PostgreSQL sino en el documento XML de la
 * ficha, y la escritura va condicionada a la etiqueta de versión que se leyó al
 * abrir el diálogo. Si entre la lectura y el guardado alguien más ha tocado el
 * texto, el servidor contesta {@code CONFLICTO_EDICION}: aquí se avisa y se
 * bloquea el botón, porque volver a guardar pisaría el trabajo ajeno.</p>
 *
 * <p>Cada campo acepta una entrada por línea, que es como se revisa un
 * editorial: los párrafos se separan con saltos de línea y las etiquetas con
 * comas.</p>
 */
public final class EditorialControlador {

    /** Código con el que el servidor avisa de una escritura desfasada. */
    private static final String CONFLICTO = "CONFLICTO_EDICION";

    /** Servicio de lectura y escritura del XML. */
    private final EditorialServicio servicio;

    /** Ficha cuyo editorial se edita. */
    private final Personaje personaje;

    /** Etiqueta del documento leído; sin ella no se guarda. */
    private String etag;

    /** Ficha con el editorial guardado, o {@code null} si se cancela. */
    private Personaje resultado;

    /** Indica si una edición ajena invalida lo escrito. */
    private boolean bloqueado;

    @FXML private Label titulo;
    @FXML private Label documento;
    @FXML private Label revision;
    @FXML private TextArea biografia;
    @FXML private TextArea citas;
    @FXML private TextArea curiosidades;
    @FXML private TextField etiquetas;
    @FXML private Label estado;
    @FXML private Label error;
    @FXML private Button guardar;
    @FXML private ProgressIndicator progreso;

    /**
     * Crea el diálogo.
     *
     * @param servicio servicio del editorial
     * @param personaje ficha que se edita
     */
    public EditorialControlador(EditorialServicio servicio, Personaje personaje) {
        this.servicio = servicio;
        this.personaje = personaje;
    }

    /** Rellena el formulario y pide la etiqueta del documento. */
    @FXML
    private void initialize() {
        titulo.setText("Editorial de " + personaje.nombre());
        Editorial actual = personaje.editorial();
        if (actual != null) {
            biografia.setText(EditorialServicio.texto(actual.biografia()));
            citas.setText(EditorialServicio.texto(actual.citas()));
            curiosidades.setText(EditorialServicio.texto(actual.curiosidades()));
            etiquetas.setText(EditorialServicio.etiquetasComoTexto(actual.etiquetas()));
            revision.setText(actual.revisionUsuario() == null
                    ? "Sin revisión registrada."
                    : "Última revisión: " + actual.revisionUsuario()
                            + " · " + Formato.fechaHora(actual.revisionFecha()));
        } else {
            revision.setText("El documento aún no tiene bloque editorial.");
        }
        error.setVisible(false);
        error.setManaged(false);
        progreso.setVisible(false);
        progreso.setManaged(false);
        guardar.setDisable(true);
        anunciarEstado("Leyendo el documento de BaseX…");
        Platform.runLater(biografia::requestFocus);
        leerDocumento();
    }

    /**
     * Ficha con el editorial guardado.
     *
     * @return ficha recargada, o {@code null} si no se guardó
     */
    public Personaje resultado() {
        return resultado;
    }

    // --- Acciones -----------------------------------------------------------

    /** Guarda los cuatro campos con la etiqueta leída al abrir. */
    @FXML
    private void guardarEditorial() {
        if (etag == null || bloqueado) {
            return;
        }
        Editorial editorial = new Editorial(
                EditorialServicio.lineas(biografia.getText()),
                EditorialServicio.lineas(citas.getText()),
                EditorialServicio.lineas(curiosidades.getText()),
                EditorialServicio.etiquetas(etiquetas.getText()),
                personaje.editorial() == null ? null : personaje.editorial().revisionUsuario(),
                personaje.editorial() == null ? null : personaje.editorial().revisionFecha());
        Task<Personaje> tarea = new Task<>() {
            @Override
            protected Personaje call() throws Exception {
                return servicio.guardar(personaje, editorial, etag);
            }
        };
        tarea.setOnSucceeded(evento -> {
            ocupado(false);
            resultado = tarea.getValue();
            cerrarVentana();
        });
        tarea.setOnFailed(evento -> {
            ocupado(false);
            mostrarError(Avisos.mensaje(tarea.getException()));
            if (tarea.getException() instanceof ErrorApi fallo && CONFLICTO.equals(fallo.codigo())) {
                bloquear();
            }
        });
        ocupado(true);
        lanzar(tarea);
    }

    /** Cierra el diálogo sin guardar. */
    @FXML
    private void cerrarVentana() {
        ((Stage) biografia.getScene().getWindow()).close();
    }

    // --- Carga --------------------------------------------------------------

    /** Pide el documento para quedarse con su etiqueta de versión. */
    private void leerDocumento() {
        Task<DocumentoXml> tarea = new Task<>() {
            @Override
            protected DocumentoXml call() throws Exception {
                return servicio.documento(personaje.slug());
            }
        };
        tarea.setOnSucceeded(evento -> {
            etag = tarea.getValue().etag();
            if (tarea.getValue().conEtiqueta()) {
                documento.setText("Documento XML · etiqueta " + abreviatura(etag));
                anunciarEstado("Puedes editar: se guardará sobre esta versión del documento.");
                guardar.setDisable(false);
            } else {
                guardar.setDisable(true);
                mostrarError("El servidor no envió la etiqueta del documento; no se puede editar sin ella.");
            }
        });
        tarea.setOnFailed(evento -> {
            guardar.setDisable(true);
            anunciarEstado("");
            mostrarError(Avisos.mensaje(tarea.getException()));
        });
        lanzar(tarea);
    }

    // --- Apoyo --------------------------------------------------------------

    /**
     * Bloquea el guardado tras un conflicto.
     */
    private void bloquear() {
        bloqueado = true;
        guardar.setDisable(true);
        anunciarEstado("Cierra la ventana y vuelve a abrir la ficha para no pisar los cambios ajenos.");
    }

    /**
     * Bloquea los campos mientras se escribe.
     *
     * @param ocupado estado deseado
     */
    private void ocupado(boolean ocupado) {
        progreso.setVisible(ocupado);
        progreso.setManaged(ocupado);
        guardar.setDisable(ocupado || bloqueado || etag == null);
        biografia.setDisable(ocupado);
        citas.setDisable(ocupado);
        curiosidades.setDisable(ocupado);
        etiquetas.setDisable(ocupado);
        if (ocupado) {
            anunciarEstado("Guardando el editorial…");
        }
    }

    /**
     * Escribe el estado y lo anuncia como región en vivo.
     *
     * @param texto mensaje para el usuario
     */
    private void anunciarEstado(String texto) {
        estado.setText(texto);
        estado.setAccessibleText(texto == null || texto.isBlank() ? "Estado del editorial" : texto);
        estado.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /**
     * Abrevia una etiqueta larga para la cabecera.
     *
     * @param valor etiqueta completa
     * @return primeros caracteres
     */
    private static String abreviatura(String valor) {
        if (valor == null) {
            return "—";
        }
        String limpia = valor.replace("\"", "");
        return limpia.length() <= 16 ? limpia : limpia.substring(0, 16) + "…";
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

    /**
     * Arranca la tarea en un hilo daemon.
     *
     * @param tarea trabajo de red
     */
    private static void lanzar(Task<?> tarea) {
        Thread hilo = new Thread(tarea, "anuario-editorial");
        hilo.setDaemon(true);
        hilo.start();
    }
}
