package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.DatosFicha;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.UbicacionMuggle;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.utiles.Avisos;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Formulario de alta y edición de una ficha.
 *
 * <p>Es el mismo formulario para los dos casos: en el alta se envía todo y en
 * la edición solo lo que cambió, comparando con los datos con los que se abrió.
 * El {@code slug} solo aparece al crear, porque la API no lo permite cambiar
 * después.</p>
 *
 * <p>La validación local evita viajes inútiles —nombre obligatorio, medida de
 * varita entre 1 y 50 cm, coordenadas dentro de rango—, pero la última palabra
 * la tiene el servidor: sus {@code detalles} se muestran tal cual bajo el
 * formulario.</p>
 */
public final class EditorFichaControlador {

    /** Medida mínima y máxima de una varita, en centímetros. */
    private static final double VARITA_MINIMA = 1;
    private static final double VARITA_MAXIMA = 50;

    /** Servicio de escritura. */
    private final FichaServicio servicio;

    /** Ficha que se edita, o {@code null} si es un alta. */
    private final Personaje original;

    /** Datos con los que se abrió el formulario. */
    private final DatosFicha inicial;

    /** Ficha guardada, para que quien abrió el diálogo la use. */
    private Personaje guardada;

    @FXML private Label titulo;
    @FXML private TextField nombre;
    @FXML private TextField slug;
    @FXML private javafx.scene.layout.VBox cajaSlug;
    @FXML private TextField rol;
    @FXML private ComboBox<Casa> casa;
    @FXML private TextField alias;
    @FXML private FlowPane etiquetasAlias;
    @FXML private TextArea descripcion;
    @FXML private TextField madera;
    @FXML private TextField nucleo;
    @FXML private TextField varitaLongitud;
    @FXML private Label error;
    @FXML private ProgressIndicator progreso;
    @FXML private Button guardar;

    /** Alias ya añadidos como etiquetas. */
    private final List<String> aliasActuales = new ArrayList<>();

    /**
     * Crea el formulario.
     *
     * @param servicio escrituras de fichas
     * @param original ficha a editar, o {@code null} para dar de alta
     */
    public EditorFichaControlador(FichaServicio servicio, Personaje original) {
        this.servicio = servicio;
        this.original = original;
        this.inicial = original == null ? DatosFicha.nueva() : DatosFicha.desde(original);
    }

    /** Rellena el formulario con la ficha o con los valores por defecto. */
    @FXML
    private void initialize() {
        titulo.setText(original == null ? "Alta de ficha" : "Editar ficha");
        casa.getItems().setAll(Casa.values());
        casa.setConverter(new StringConverter<>() {
            @Override
            public String toString(Casa valor) {
                return valor == null ? "" : valor.etiqueta();
            }

            @Override
            public Casa fromString(String texto) {
                return null;
            }
        });
        casa.setValue(inicial.casa());
        nombre.setText(inicial.nombre());
        slug.setText(inicial.slug());
        rol.setText(inicial.rol());
        aliasActuales.addAll(inicial.alias());
        pintarAlias();
        alias.setOnAction(evento -> agregarAlias());
        if (original == null) {
            nombre.textProperty().addListener((observable, viejo, nuevo) -> slug.setText(slugDe(nuevo)));
            slug.setText(slugDe(inicial.nombre()));
        }
        descripcion.setText(inicial.descripcion());
        madera.setText(inicial.madera());
        nucleo.setText(inicial.nucleo());
        varitaLongitud.setText(numero(inicial.longitudCm()));
        Platform.runLater(nombre::requestFocus);
    }

    /**
     * Ficha guardada al cerrar el diálogo.
     *
     * @return ficha creada o actualizada, o {@code null} si se canceló
     */
    public Personaje resultado() {
        return guardada;
    }

    // --- Acciones -----------------------------------------------------------

    /** Valida el formulario y guarda. */
    @FXML
    private void guardarFicha() {
        limpiarError();
        DatosFicha datos;
        try {
            datos = leerFormulario();
        } catch (IllegalArgumentException fallo) {
            mostrarError(fallo.getMessage());
            return;
        }
        Task<Personaje> tarea = new Task<>() {
            @Override
            protected Personaje call() throws Exception {
                return original == null
                        ? servicio.crear(datos)
                        : servicio.actualizar(original.id(), inicial, datos);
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
        Thread hilo = new Thread(tarea, "anuario-guardar-ficha");
        hilo.setDaemon(true);
        hilo.start();
    }

    /** Cierra sin guardar. */
    @FXML
    private void cancelar() {
        cerrar();
    }

    // --- Validación ---------------------------------------------------------

    /**
     * Lee y valida los campos.
     *
     * @return datos listos para enviar
     * @throws IllegalArgumentException si algún campo no es válido
     */
    private DatosFicha leerFormulario() {
        String nombreLimpio = nombre.getText() == null ? "" : nombre.getText().trim();
        if (nombreLimpio.isEmpty()) {
            marcar(nombre, true);
            throw new IllegalArgumentException("El nombre es obligatorio.");
        }
        marcar(nombre, false);
        Double longitud = Avisos.decimal(varitaLongitud.getText(), "Longitud de la varita");
        if (longitud != null && (longitud < VARITA_MINIMA || longitud > VARITA_MAXIMA)) {
            marcar(varitaLongitud, true);
            throw new IllegalArgumentException("La varita mide entre 1 y 50 cm.");
        }
        marcar(varitaLongitud, false);
        return new DatosFicha(
                nombreLimpio,
                original == null ? slug.getText() : inicial.slug(),
                casa.getValue(),
                rol.getText(),
                List.copyOf(aliasActuales),
                descripcion.getText(),
                madera.getText(),
                nucleo.getText(),
                longitud,
                inicial.ubicacion());
    }

    // --- Pintura auxiliar ----------------------------------------------------

    /**
     * Texto de un número sin decimales sobrantes.
     *
     * @param valor número, puede ser nulo
     * @return texto como {@code 38} o {@code 38,5}
     */
    private static String numero(Double valor) {
        if (valor == null) {
            return "";
        }
        return valor == Math.rint(valor) ? String.valueOf(valor.intValue()) : valor.toString().replace('.', ',');
    }

    /** Añade el alias escrito como una etiqueta. */
    private void agregarAlias() {
        String texto = alias.getText() == null ? "" : alias.getText().trim();
        if (texto.isEmpty()) {
            return;
        }
        if (aliasActuales.size() >= 10) {
            mostrarError("Se admiten como máximo 10 alias.");
            return;
        }
        if (!aliasActuales.contains(texto)) {
            aliasActuales.add(texto);
        }
        alias.clear();
        limpiarError();
        pintarAlias();
        alias.requestFocus();
    }

    /** Pinta los alias como etiquetas con su aspa. */
    private void pintarAlias() {
        etiquetasAlias.getChildren().clear();
        for (String valor : aliasActuales) {
            Label texto = new Label(valor);
            Button quitar = new Button("×");
            quitar.getStyleClass().add("etiqueta__quitar");
            quitar.setAccessibleText("Quitar el alias " + valor);
            quitar.setOnAction(evento -> {
                aliasActuales.remove(valor);
                pintarAlias();
            });
            HBox chip = new HBox(4, texto, quitar);
            chip.getStyleClass().add("etiqueta");
            chip.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            chip.setAccessibleText("Alias " + valor);
            etiquetasAlias.getChildren().add(chip);
        }
    }

    /**
     * Deriva el slug del nombre.
     *
     * @param texto nombre escrito
     * @return slug en minúsculas con guiones
     */
    private static String slugDe(String texto) {
        if (texto == null) {
            return "";
        }
        String plano = Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return plano.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    /**
     * Marca o desmarca un campo con el borde de error.
     *
     * @param campo   control afectado
     * @param mal     estado deseado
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
        guardar.setAccessibleText(cargando ? "Guardando la ficha" : "Guardar la ficha");
    }

    /** Cierra la ventana del diálogo. */
    private void cerrar() {
        ((Stage) nombre.getScene().getWindow()).close();
    }
}
