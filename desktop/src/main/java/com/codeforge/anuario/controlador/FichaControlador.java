package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.Editorial;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.UbicacionMuggle;
import com.codeforge.anuario.modelo.Varita;
import com.codeforge.anuario.servicio.MediosServicio;
import com.codeforge.anuario.utiles.Formato;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;

import java.util.List;
import java.util.UUID;

/**
 * Controlador de la ficha del personaje.
 *
 * <p>La ficha vive dentro del anuario como FXML incluido: comparte los
 * servicios de la aplicación y se limita a pintar lo que le entrega el
 * controlador del listado. Los medios se piden por su referencia
 * {@code /media/{sha256}} y se cachean; el vídeo solo se descarga cuando se
 * pulsa reproducir, y se detiene al cambiar de personaje o al cerrar la
 * pantalla.</p>
 */
public final class FichaControlador implements AutoCloseable {

    private static final System.Logger REGISTRO = System.getLogger(FichaControlador.class.getName());

    /** Ancho del retrato en la ficha. */
    private static final double ANCHO_RETRATO = 210;

    /** Ancho del autorretrato. */
    private static final double ANCHO_AUTORRETRATO = 132;

    /** Ancho del vídeo. */
    private static final double ANCHO_VIDEO = 232;

    private final MediosServicio medios;

    /** Personaje pintado, para descartar imágenes que llegan tarde. */
    private Personaje actual;

    /** Reproductor activo, si hay vídeo en marcha. */
    private MediaPlayer reproductor;

    /** Marco donde se coloca el vídeo. */
    private StackPane marcoVideo;

    /** Botón de reproducción del vídeo en curso. */
    private Button botonVideo;

    @FXML private Label vacio;
    @FXML private VBox contenido;
    @FXML private StackPane avatar;
    @FXML private ImageView avatarImagen;
    @FXML private Label avatarIniciales;
    @FXML private Label nombre;
    @FXML private Label chipCasa;
    @FXML private Label rol;
    @FXML private Label alias;
    @FXML private Label descripcion;
    @FXML private Label varita;
    @FXML private Label ubicacion;
    @FXML private Label coordenadas;
    @FXML private Label alta;
    @FXML private Label actualizado;
    @FXML private Label slug;
    @FXML private FlowPane mediosPane;
    @FXML private Label mediosVacio;
    @FXML private VBox editorialContenido;
    @FXML private Label editorialVacio;

    /**
     * Crea el controlador.
     *
     * @param medios servicio de descarga y caché de imágenes
     */
    public FichaControlador(MediosServicio medios) {
        this.medios = medios;
    }

    /** Deja la ficha en su estado vacío. */
    @FXML
    private void initialize() {
        limpiar();
    }

    /** Muestra el estado vacío. */
    public void limpiar() {
        detenerVideo();
        actual = null;
        vacio.setText("Selecciona una ficha del listado para ver su expediente.");
        vacio.setVisible(true);
        vacio.setManaged(true);
        contenido.setVisible(false);
        contenido.setManaged(false);
        vacio.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.TEXT);
    }

    /**
     * Avisa de que la ficha se está pidiendo.
     *
     * @param nombrePersonaje nombre que se está abriendo
     */
    public void mostrarCargando(String nombrePersonaje) {
        detenerVideo();
        actual = null;
        vacio.setText("Abriendo el expediente de " + nombrePersonaje + "…");
        vacio.setVisible(true);
        vacio.setManaged(true);
        contenido.setVisible(false);
        contenido.setManaged(false);
        vacio.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.TEXT);
    }

    /**
     * Muestra un fallo al abrir la ficha.
     *
     * @param mensaje explicación para el usuario
     */
    public void mostrarError(String mensaje) {
        detenerVideo();
        actual = null;
        vacio.setText(mensaje);
        vacio.setVisible(true);
        vacio.setManaged(true);
        contenido.setVisible(false);
        contenido.setManaged(false);
        vacio.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.TEXT);
    }

    /**
     * Pinta una ficha completa.
     *
     * @param personaje ficha recibida del servidor
     */
    public void mostrar(Personaje personaje) {
        detenerVideo();
        actual = personaje;
        vacio.setVisible(false);
        vacio.setManaged(false);
        contenido.setVisible(true);
        contenido.setManaged(true);

        nombre.setText(personaje.nombre());
        nombre.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        avatar.setAccessibleText("Retrato de " + personaje.nombre());
        avatarImagen.setAccessibleText("Retrato de " + personaje.nombre());
        mediosPane.setAccessibleText("Medios de " + personaje.nombre());
        rol.setText(Formato.oGuion(personaje.rol()));
        alias.setText(personaje.alias().isEmpty()
                ? "Sin alias registrados."
                : "También: " + String.join(" · ", personaje.alias()));
        descripcion.setText(personaje.descripcion() == null || personaje.descripcion().isBlank()
                ? "Sin descripción en el catálogo."
                : personaje.descripcion());

        pintarCasa(personaje.casa());
        pintarAvatar(personaje);
        varita.setText(describirVarita(personaje.varita()));
        pintarUbicacion(personaje.ubicacionMuggle());
        alta.setText(Formato.fecha(personaje.creadoEn()));
        actualizado.setText(Formato.fechaHora(personaje.actualizadoEn()));
        slug.setText(personaje.slug());

        pintarMedios(personaje);
        pintarEditorial(personaje.editorial());
    }

    // --- Avatar y casa -------------------------------------------------------

    /**
     * Aplica el color de la casa al chip.
     *
     * @param casa casa del personaje
     */
    private void pintarCasa(Casa casa) {
        chipCasa.setText(casa.etiqueta());
        chipCasa.getStyleClass().removeIf(estilo -> estilo.startsWith("casa--"));
        chipCasa.getStyleClass().add("casa--" + casa.clave());
    }

    /**
     * Pinta el retrato o, si no hay, las iniciales.
     *
     * @param personaje ficha mostrada
     */
    private void pintarAvatar(Personaje personaje) {
        avatarImagen.setImage(null);
        avatarImagen.setVisible(false);
        avatarIniciales.setText(Formato.iniciales(personaje.nombre()));
        avatarIniciales.setVisible(true);
        String retrato = personaje.medios().retrato();
        if (retrato == null) {
            return;
        }
        Image cache = medios.cacheada(retrato, true);
        if (cache != null) {
            pintarAvatar(cache);
            return;
        }
        UUID esperado = personaje.id();
        medios.pedir(retrato, true, imagen -> {
            if (actual != null && esperado.equals(actual.id())) {
                pintarAvatar(imagen);
            }
        }, null);
    }

    /**
     * Coloca la imagen en el avatar.
     *
     * @param imagen retrato descargado
     */
    private void pintarAvatar(Image imagen) {
        avatarImagen.setImage(imagen);
        avatarImagen.setVisible(true);
        avatarIniciales.setVisible(false);
    }

    // --- Datos ---------------------------------------------------------------

    /**
     * Describe la varita.
     *
     * @param datos varita de la ficha, puede ser nula
     * @return texto de una línea o un guion
     */
    private static String describirVarita(Varita datos) {
        return datos == null || !datos.utilizada() ? "—" : datos.descripcion();
    }

    /**
     * Pinta el lugar muggle y sus coordenadas.
     *
     * @param lugar ubicación de la ficha, puede ser nula
     */
    private void pintarUbicacion(UbicacionMuggle lugar) {
        if (lugar == null) {
            ubicacion.setText("—");
            coordenadas.setText("");
            return;
        }
        ubicacion.setText(lugar.nombreLugar());
        coordenadas.setText(Formato.coordenada(lugar.latitud()) + " · " + Formato.coordenada(lugar.longitud()));
    }

    // --- Medios --------------------------------------------------------------

    /**
     * Pinta las tarjetas de retrato, autorretrato y vídeo.
     *
     * @param personaje ficha mostrada
     */
    private void pintarMedios(Personaje personaje) {
        mediosPane.getChildren().clear();
        boolean hay = false;
        if (personaje.medios().retrato() != null) {
            mediosPane.getChildren().add(tarjeta("RETRATO", imagen(personaje.medios().retrato(), ANCHO_RETRATO, false)));
            hay = true;
        }
        if (personaje.medios().autorretrato() != null) {
            mediosPane.getChildren().add(tarjeta("AUTORRETRATO",
                    imagen(personaje.medios().autorretrato(), ANCHO_AUTORRETRATO, false)));
            hay = true;
        }
        if (personaje.medios().video() != null) {
            mediosPane.getChildren().add(tarjeta("VÍDEO", video(personaje.medios().video())));
            hay = true;
        }
        mediosVacio.setVisible(!hay);
        mediosVacio.setManaged(!hay);
    }

    /**
     * Crea una imagen que se rellena cuando llega la descarga.
     *
     * @param referencia referencia del medio
     * @param ancho      ancho en píxeles
     * @param miniatura  si se pide la versión reducida
     * @return vista preparada
     */
    private Node imagen(String referencia, double ancho, boolean miniatura) {
        ImageView vista = new ImageView();
        vista.setFitWidth(ancho);
        vista.setPreserveRatio(true);
        vista.setSmooth(true);
        StackPane marco = new StackPane(vista);
        marco.getStyleClass().add("media__marco");
        marco.setMinHeight(72);
        vista.setAccessibleText("Imagen del personaje");
        marco.setAccessibleText("Imagen del personaje");
        Image cache = medios.cacheada(referencia, miniatura);
        if (cache != null) {
            vista.setImage(cache);
        } else {
            medios.pedir(referencia, miniatura, vista::setImage,
                    fallo -> REGISTRO.log(System.Logger.Level.WARNING, "No se pudo cargar un medio", fallo));
        }
        return marco;
    }

    /**
     * Crea la tarjeta de vídeo con su póster y su botón.
     *
     * @param referencia referencia del vídeo
     * @return tarjeta lista para el flujo
     */
    private Node video(String referencia) {
        StackPane marco = new StackPane();
        marco.getStyleClass().add("media__marco");
        marco.setMinHeight(72);
        ImageView poster = new ImageView();
        poster.setFitWidth(ANCHO_VIDEO);
        poster.setPreserveRatio(true);
        marco.getChildren().add(poster);
        medios.pedir(referencia, true, poster::setImage, null);

        Button boton = new Button("Reproducir");
        boton.getStyleClass().add("boton-video");
        boton.setAccessibleText("Reproducir el vídeo de presentación");
        marco.setAccessibleText("Vídeo de presentación");
        Label descripcion = new Label("Vídeo de presentación de "
                + (actual == null ? "el personaje" : actual.nombre())
                + ". Se reproduce sin subtítulos.");
        descripcion.getStyleClass().add("media__titulo");
        descripcion.setWrapText(true);
        descripcion.setMaxWidth(ANCHO_VIDEO);
        VBox caja = new VBox(6, marco, boton, descripcion);
        caja.setAlignment(Pos.TOP_LEFT);
        boton.setOnAction(evento -> alternarVideo(referencia, marco, boton));
        return caja;
    }

    /**
     * Arranca, pausa o reanuda el vídeo.
     *
     * @param referencia referencia del vídeo
     * @param marco      contenedor donde se coloca la imagen
     * @param boton      botón que alterna la reproducción
     */
    private void alternarVideo(String referencia, StackPane marco, Button boton) {
        if (reproductor != null && marco == marcoVideo) {
            if (reproductor.getStatus() == MediaPlayer.Status.PLAYING) {
                reproductor.pause();
                boton.setText("Reanudar");
                boton.setAccessibleText("Reanudar el vídeo de presentación");
            } else {
                reproductor.play();
                boton.setText("Pausar");
                boton.setAccessibleText("Pausar el vídeo de presentación");
            }
            return;
        }
        detenerVideo();
        try {
            Media media = new Media(medios.url(referencia, false));
            reproductor = new MediaPlayer(media);
            MediaView vista = new MediaView(reproductor);
            vista.setFitWidth(ANCHO_VIDEO);
            vista.setPreserveRatio(true);
            marco.getChildren().setAll(vista);
            marcoVideo = marco;
            botonVideo = boton;
            boton.setText("Pausar");
            reproductor.setOnEndOfMedia(() -> {
                boton.setText("Reproducir");
                reproductor.seek(reproductor.getStartTime());
                reproductor.pause();
            });
            reproductor.setOnError(() -> {
                boton.setText("No se pudo reproducir");
                REGISTRO.log(System.Logger.Level.WARNING, "Error de reproducción del vídeo");
            });
            reproductor.play();
        } catch (RuntimeException fallo) {
            detenerVideo();
            boton.setText("No se pudo reproducir");
            REGISTRO.log(System.Logger.Level.WARNING, "No se pudo preparar el vídeo", fallo);
        }
    }

    /** Para y libera el reproductor activo. */
    private void detenerVideo() {
        if (reproductor != null) {
            reproductor.stop();
            reproductor.dispose();
            reproductor = null;
        }
        if (marcoVideo != null) {
            marcoVideo.getChildren().clear();
            marcoVideo = null;
        }
        if (botonVideo != null) {
            botonVideo.setText("Reproducir");
            botonVideo = null;
        }
    }

    // --- Editorial -----------------------------------------------------------

    /**
     * Pinta el bloque editorial de BaseX.
     *
     * @param editorial contenido editorial, puede ser nulo
     */
    private void pintarEditorial(Editorial editorial) {
        editorialContenido.getChildren().clear();
        boolean hay = editorial != null && editorial.hayContenido();
        editorialVacio.setVisible(!hay);
        editorialVacio.setManaged(!hay);
        if (!hay) {
            return;
        }
        anadirLista("Biografía", editorial.biografia(), "editorial__parrafo");
        anadirLista("Citas", editorial.citas(), "editorial__cita");
        anadirLista("Curiosidades", editorial.curiosidades(), "editorial__dato");
        if (!editorial.etiquetas().isEmpty()) {
            FlowPane etiquetas = new FlowPane(6, 6);
            editorial.etiquetas().forEach(texto -> {
                Label chip = new Label(texto);
                chip.getStyleClass().add("etiqueta");
                etiquetas.getChildren().add(chip);
            });
            editorialContenido.getChildren().add(seccion("Etiquetas", etiquetas));
        }
        if (editorial.revisionUsuario() != null) {
            Label revision = new Label("Revisado por " + editorial.revisionUsuario()
                    + " · " + Formato.fecha(editorial.revisionFecha()));
            revision.getStyleClass().add("editorial__revision");
            editorialContenido.getChildren().add(revision);
        }
    }

    /**
     * Añade una lista editorial con su título.
     *
     * @param titulo    título de la sección
     * @param textos    párrafos
     * @param estilo    clase de cada párrafo
     */
    private void anadirLista(String titulo, List<String> textos, String estilo) {
        if (textos.isEmpty()) {
            return;
        }
        VBox caja = new VBox(6);
        textos.forEach(texto -> {
            Label parrafo = new Label(texto);
            parrafo.getStyleClass().add(estilo);
            parrafo.setWrapText(true);
            caja.getChildren().add(parrafo);
        });
        editorialContenido.getChildren().add(seccion(titulo, caja));
    }

    /**
     * Envoltorio de una sección editorial.
     *
     * @param titulo   título en mono
     * @param contenido contenido de la sección
     * @return bloque listo para añadir
     */
    private static Node seccion(String titulo, Node contenido) {
        Label etiqueta = new Label(titulo.toUpperCase(java.util.Locale.ROOT));
        etiqueta.getStyleClass().add("editorial__titulo");
        VBox caja = new VBox(6, etiqueta, contenido);
        caja.getStyleClass().add("editorial__bloque");
        return caja;
    }

    /**
     * Tarjeta de medio con su título.
     *
     * @param titulo    título en mono
     * @param contenido contenido de la tarjeta
     * @return tarjeta lista para el flujo
     */
    private static Node tarjeta(String titulo, Node contenido) {
        Label etiqueta = new Label(titulo);
        etiqueta.getStyleClass().add("media__titulo");
        VBox caja = new VBox(6, etiqueta, contenido);
        caja.getStyleClass().add("media");
        return caja;
    }

    /** Para el vídeo al cambiar de pantalla. */
    @Override
    public void close() {
        detenerVideo();
    }
}
