/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.Medios;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.servicio.MediosServicio;
import com.codeforge.anuario.utiles.Avisos;
import com.codeforge.anuario.utiles.I18n;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;

/**
 * Diálogo de medios de una ficha.
 *
 * <p>El contrato deja subir dos cosas: el autorretrato —imagen de hasta 5 MB en
 * JPEG, PNG o WebP— y el vídeo de presentación —MP4 de hasta 80 MB y 60
 * segundos—. El retrato principal no se sube a mano: llega con la importación
 * de PotterDB.</p>
 *
 * <p>El tamaño se comprueba antes de enviar para no gastar la subida en un
 * archivo que el servidor va a rechazar; el formato y la duración los valida
 * el servidor, que es quien manda.</p>
 */
public final class MediosControlador {

    /** Tamaño máximo del autorretrato. */
    private static final long MAX_IMAGEN = 5L * 1024 * 1024;

    /** Tamaño máximo del vídeo. */
    private static final long MAX_VIDEO = 60L * 1024 * 1024;

    /** Servicio de escritura. */
    private final FichaServicio servicio;

    /** Caché de imágenes, para las vistas previas. */
    private final MediosServicio medios;

    /** Ficha que se está tocando. */
    private Personaje personaje;

    /** Sección que recibe el foco: {@code foto} o {@code video}. */
    private final String foco;

    /** Indica si se subió algo, para recargar el listado al cerrar. */
    private boolean cambios;

    @FXML private Label subtitulo;
    @FXML private ImageView autorretrato;
    @FXML private ImageView poster;
    @FXML private Label estadoAutorretrato;
    @FXML private Label estadoVideo;
    @FXML private Label aviso;
    @FXML private Label error;
    @FXML private ProgressIndicator progreso;
    @FXML private Button subirAutorretrato;
    @FXML private Button subirVideo;

    /**
     * Crea el diálogo.
     *
     * @param servicio escrituras de fichas
     * @param medios   caché de imágenes
     * @param personaje ficha cuyos medios se cambian
     */
    public MediosControlador(FichaServicio servicio, MediosServicio medios, Personaje personaje) {
        this(servicio, medios, personaje, "foto");
    }

    /**
     * Crea el diálogo con una sección enfocada.
     *
     * @param servicio  escrituras de fichas
     * @param medios    caché de imágenes
     * @param personaje ficha cuyos medios se cambian
     * @param foco      {@code foto} o {@code video}
     */
    public MediosControlador(FichaServicio servicio, MediosServicio medios, Personaje personaje,
                             String foco) {
        this.servicio = servicio;
        this.medios = medios;
        this.personaje = personaje;
        this.foco = foco;
    }

    /** Pinta la ficha y sus medios actuales. */
    @FXML
    private void initialize() {
        subtitulo.setText(personaje.nombre());
        error.setVisible(false);
        error.setManaged(false);
        progreso.setVisible(false);
        progreso.setManaged(false);
        aviso.setText("");
        pintar();
        if ("video".equals(foco)) {
            javafx.application.Platform.runLater(subirVideo::requestFocus);
        } else {
            javafx.application.Platform.runLater(subirAutorretrato::requestFocus);
        }
    }

    /**
     * Ficha con los medios nuevos.
     *
     * @return ficha actualizada
     */
    public Personaje resultado() {
        return personaje;
    }

    /**
     * Indica si se subió algún medio.
     *
     * @return {@code true} si hay que recargar la ficha
     */
    public boolean huboCambios() {
        return cambios;
    }

    // --- Acciones -----------------------------------------------------------

    /** Elige y sube un autorretrato. */
    @FXML
    private void elegirAutorretrato() {
        File archivo = elegir("Elegir autorretrato",
                new FileChooser.ExtensionFilter("Imágenes (JPEG, PNG o WebP)", "*.jpg", "*.jpeg", "*.png", "*.webp"));
        if (archivo == null) {
            return;
        }
        if (archivo.length() > MAX_IMAGEN) {
            mostrarError("La imagen ocupa " + megas(archivo.length()) + " y el máximo son 5 MB.");
            return;
        }
        byte[] contenido = leer(archivo);
        if (contenido == null) {
            return;
        }
        String tipo = tipoImagen(archivo.getName());
        if (tipo == null) {
            mostrarError("Solo se admiten JPEG, PNG o WebP.");
            return;
        }
        Task<Personaje> tarea = new Task<>() {
            @Override
            protected Personaje call() throws Exception {
                return servicio.subirAutorretrato(personaje.id(), archivo.getName(), tipo, contenido);
            }
        };
        enviar(tarea, "Autorretrato actualizado.", subirAutorretrato);
    }

    /** Elige y sube el vídeo de presentación. */
    @FXML
    private void elegirVideo() {
        File archivo = elegir("Elegir vídeo",
                new FileChooser.ExtensionFilter("Vídeo MP4", "*.mp4"));
        if (archivo == null) {
            return;
        }
        if (archivo.length() > MAX_VIDEO) {
            mostrarError("El vídeo ocupa " + megas(archivo.length()) + " y el máximo son 60 MiB.");
            return;
        }
        byte[] contenido = leer(archivo);
        if (contenido == null) {
            return;
        }
        Task<Personaje> tarea = new Task<>() {
            @Override
            protected Personaje call() throws Exception {
                return servicio.subirVideo(personaje.id(), archivo.getName(), contenido);
            }
        };
        enviar(tarea, "Vídeo actualizado.", subirVideo);
    }

    /** Cierra el diálogo. */
    @FXML
    private void cerrarVentana() {
        ((Stage) subtitulo.getScene().getWindow()).close();
    }

    // --- Auxiliares ---------------------------------------------------------

    /**
     * Lanza la subida y actualiza la ficha al terminar.
     *
     * @param tarea  subida preparada
     * @param texto  mensaje de éxito
     * @param boton  botón que se bloquea mientras sube
     */
    private void enviar(Task<Personaje> tarea, String texto, Button boton) {
        limpiarError();
        aviso.setText("");
        tarea.setOnSucceeded(evento -> {
            personaje = tarea.getValue();
            cambios = true;
            ocupado(false, boton);
            pintar();
            aviso.setText(texto);
            aviso.setAccessibleText(texto);
            aviso.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
        });
        tarea.setOnFailed(evento -> {
            ocupado(false, boton);
            mostrarError(Avisos.mensaje(tarea.getException()));
        });
        ocupado(true, boton);
        Thread hilo = new Thread(tarea, "anuario-subir-medio");
        hilo.setDaemon(true);
        hilo.start();
    }

    /**
     * Bloquea los botones mientras hay una subida en marcha.
     *
     * @param subiendo estado deseado
     * @param boton    botón pulsado
     */
    private void ocupado(boolean subiendo, Button boton) {
        progreso.setVisible(subiendo);
        progreso.setManaged(subiendo);
        subirAutorretrato.setDisable(subiendo);
        subirVideo.setDisable(subiendo);
        boton.setText(subiendo ? "Subiendo…" : boton.getText().replace("Subiendo…", ""));
        if (!subiendo) {
            pintarBotones();
        }
    }

    /**
     * Repinta las vistas previas con lo que la ficha ya tiene.
     *
     * <p>La ficha enseña el retrato del catálogo y, si no lo hay, la foto subida
     * a mano; el diálogo hace la misma elección para que se vea lo que la
     * persona tiene antes de cambiarlo.</p>
     */
    private void pintar() {
        Medios actuales = Medios.oVacios(personaje.medios());
        String propia = referencia(actuales.autorretrato());
        String catalogo = referencia(actuales.retrato());
        String video = referencia(actuales.video());
        String imagen = propia != null ? propia : catalogo;

        autorretrato.setImage(null);
        poster.setImage(null);

        if (propia != null) {
            estadoAutorretrato.setText(I18n.t("medios.estado.autorretrato"));
        } else if (catalogo != null) {
            estadoAutorretrato.setText(I18n.t("medios.estado.retrato"));
        } else {
            estadoAutorretrato.setText(I18n.t("medios.estado.sinAutorretrato"));
        }
        estadoVideo.setText(I18n.t(video == null
                ? "medios.estado.sinVideo" : "medios.estado.video"));
        autorretrato.setAccessibleText(imagen == null
                ? "Sin autorretrato" : "Retrato de " + personaje.nombre());
        poster.setAccessibleText(video == null
                ? "Sin vídeo" : "Póster del vídeo de " + personaje.nombre());
        pintar(imagen, autorretrato);
        pintar(video, poster);
        pintarBotones();
    }

    /**
     * Referencia de un medio, si existe.
     *
     * @param referencia referencia del servidor, puede venir nula o vacía
     * @return la referencia, o {@code null} si no hay medio
     */
    private static String referencia(String referencia) {
        return referencia == null || referencia.isBlank() ? null : referencia;
    }

    /** Escribe en los botones si toca subir o cambiar el medio. */
    private void pintarBotones() {
        Medios actuales = Medios.oVacios(personaje.medios());
        subirAutorretrato.setText(referencia(actuales.autorretrato()) != null
                ? I18n.t("medios.autorretrato.cambiar") : I18n.t("medios.autorretrato"));
        subirVideo.setText(referencia(actuales.video()) != null
                ? I18n.t("medios.video.cambiar") : I18n.t("medios.video"));
    }

    /**
     * Pide una imagen con la miniatura del medio.
     *
     * @param referencia referencia del servidor, puede ser nula
     * @param vista      vista que la recibe
     */
    private void pintar(String referencia, ImageView vista) {
        if (referencia == null) {
            return;
        }
        var cache = medios.cacheada(referencia, true);
        if (cache != null) {
            vista.setImage(cache);
            return;
        }
        medios.pedir(referencia, true, vista::setImage, null);
    }

    /**
     * Abre el selector de archivos.
     *
     * @param titulo   título de la ventana
     * @param filtro   filtros de extensión
     * @return archivo elegido, o {@code null} si se canceló
     */
    private File elegir(String titulo, FileChooser.ExtensionFilter filtro) {
        FileChooser selector = new FileChooser();
        selector.setTitle(titulo);
        selector.getExtensionFilters().add(filtro);
        Window duenio = subtitulo.getScene().getWindow();
        return selector.showOpenDialog(duenio);
    }

    /**
     * Lee el archivo elegido.
     *
     * @param archivo archivo del disco
     * @return contenido, o {@code null} si no se pudo leer
     */
    private byte[] leer(File archivo) {
        try {
            return Files.readAllBytes(archivo.toPath());
        } catch (IOException fallo) {
            mostrarError("No se pudo leer " + archivo.getName() + ".");
            return null;
        }
    }

    /**
     * Tipo MIME según la extensión.
     *
     * @param nombre nombre del archivo
     * @return tipo MIME, o {@code null} si no es una imagen admitida
     */
    private static String tipoImagen(String nombre) {
        String limpio = nombre.toLowerCase(Locale.ROOT);
        if (limpio.endsWith(".jpg") || limpio.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (limpio.endsWith(".png")) {
            return "image/png";
        }
        if (limpio.endsWith(".webp")) {
            return "image/webp";
        }
        return null;
    }

    /**
     * Tamaño en megas con un decimal.
     *
     * @param bytes tamaño en bytes
     * @return texto como {@code 6,4 MB}
     */
    private static String megas(long bytes) {
        return String.format(Locale.forLanguageTag("es-ES"), "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /**
     * Muestra un error bajo las tarjetas.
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
        error.setAccessibleText("Error de los medios");
        error.setVisible(false);
        error.setManaged(false);
    }
}
