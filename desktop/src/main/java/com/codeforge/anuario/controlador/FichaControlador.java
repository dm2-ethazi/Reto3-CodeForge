/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.Editorial;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.UbicacionMuggle;
import com.codeforge.anuario.modelo.Varita;
import com.codeforge.anuario.servicio.MediosServicio;
import com.codeforge.anuario.utiles.Formato;
import com.codeforge.anuario.utiles.Recortes;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Controlador de la ficha lateral.
 *
 * <p>Pinta el retrato, la identidad, la rejilla de datos y las etiquetas
 * editoriales. El retrato se pide por su referencia {@code /media/{sha256}} y
 * se cachea; las etiquetas son lo único del bloque de BaseX que se muestra en
 * la ficha, porque el texto completo se edita en su propio diálogo.</p>
 */
public final class FichaControlador implements AutoCloseable {

    /**
     * Retrato listo para ampliar.
     *
     * @param imagen  foto descargada, sin recortar
     * @param nombre  nombre del personaje
     * @param casa    etiqueta de su casa, puede ser vacía
     */
    public record Foto(Image imagen, String nombre, String casa) {
    }

    private final MediosServicio medios;

    /** Aviso al anuario para enseñar la foto a pantalla completa. */
    private Consumer<Foto> alAmpliar;

    /** Personaje pintado, para descartar imágenes que llegan tarde. */
    private Personaje actual;

    @FXML private Label vacio;
    @FXML private javafx.scene.layout.VBox contenido;
    @FXML private StackPane avatar;
    @FXML private ImageView avatarImagen;
    @FXML private Label avatarIniciales;
    @FXML private Label avatarSello;
    @FXML private Button ampliar;
    @FXML private Label nombre;
    @FXML private Label chipCasa;
    @FXML private Label rol;
    @FXML private Label alta;
    @FXML private Label datosAlias;
    @FXML private Label varita;
    @FXML private Label ubicacion;
    @FXML private Label slug;
    @FXML private Label fechaNacimiento;
    @FXML private Label lugarNacimiento;
    @FXML private Label paisNacimiento;
    @FXML private Label especie;
    @FXML private Label genero;
    @FXML private Label linaje;
    @FXML private Label patronus;
    @FXML private Label animagus;
    @FXML private FlowPane etiquetas;
    @FXML private VBox biografiaEditorial;
    @FXML private VBox biografiaParrafos;
    @FXML private VBox citasEditorial;
    @FXML private VBox citasParrafos;
    @FXML private VBox curiosidadesEditorial;
    @FXML private VBox curiosidadesParrafos;
    @FXML private VBox etiquetasEditorial;
    @FXML private Label editorialVacio;

    /**
     * Crea el controlador.
     *
     * @param medios servicio de descarga y caché de imágenes
     */
    public FichaControlador(MediosServicio medios) {
        this.medios = medios;
    }

    /**
     * Apunta quién enseña la foto al pulsar el retrato.
     *
     * @param alAmpliar aviso con la foto lista, puede ser nulo
     */
    public void setAmpliar(Consumer<Foto> alAmpliar) {
        this.alAmpliar = alAmpliar;
    }

    /** Abre la foto del retrato a pantalla completa. */
    @FXML
    private void ampliarRetrato() {
        Image imagen = avatarImagen.getImage();
        if (actual == null || imagen == null || alAmpliar == null) {
            return;
        }
        alAmpliar.accept(new Foto(imagen, actual.nombre(), chipCasa.getText()));
    }

    /** Devuelve el foco al retrato al cerrar la foto. */
    public void enfocarRetrato() {
        if (ampliar.isVisible()) {
            ampliar.requestFocus();
        }
    }

    /** Deja la ficha en su estado vacío. */
    @FXML
    private void initialize() {
        limpiar();
    }

    /** Muestra el estado vacío. */
    public void limpiar() {
        actual = null;
        vacio.setText("Selecciona una ficha del listado para ver su expediente.");
        vacio.setVisible(true);
        vacio.setManaged(true);
        contenido.setVisible(false);
        contenido.setManaged(false);
        vacio.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /**
     * Avisa de que la ficha se está pidiendo.
     *
     * @param nombrePersonaje nombre que se está abriendo
     */
    public void mostrarCargando(String nombrePersonaje) {
        actual = null;
        vacio.setText("Abriendo el expediente de " + nombrePersonaje + "…");
        vacio.setVisible(true);
        vacio.setManaged(true);
        contenido.setVisible(false);
        contenido.setManaged(false);
        vacio.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /**
     * Muestra un fallo al abrir la ficha.
     *
     * @param mensaje explicación para el usuario
     */
    public void mostrarError(String mensaje) {
        actual = null;
        vacio.setText(mensaje);
        vacio.setVisible(true);
        vacio.setManaged(true);
        contenido.setVisible(false);
        contenido.setManaged(false);
        vacio.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /**
     * Pinta una ficha completa.
     *
     * @param personaje ficha recibida del servidor
     */
    public void mostrar(Personaje personaje) {
        actual = personaje;
        vacio.setVisible(false);
        vacio.setManaged(false);
        contenido.setVisible(true);
        contenido.setManaged(true);

        nombre.setText(personaje.nombre());
        nombre.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        avatar.setAccessibleText("Retrato de " + personaje.nombre());
        avatarImagen.setAccessibleText("Retrato de " + personaje.nombre());
        rol.setText(Formato.oGuion(personaje.rol()));
        alta.setText("Alta el " + Formato.fecha(personaje.creadoEn()));
        datosAlias.setText(personaje.alias().isEmpty()
                ? "—"
                : String.join(" · ", personaje.alias()));
        fechaNacimiento.setText(personaje.fechaNacimiento() == null
                ? "—"
                : personaje.fechaNacimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        lugarNacimiento.setText(Formato.oGuion(personaje.lugarNacimiento()));
        paisNacimiento.setText(Formato.oGuion(personaje.paisNacimiento()));

        pintarCasa(personaje.casa());
        pintarAvatar(personaje);
        varita.setText(describirVarita(personaje.varita()));
        ubicacion.setText(describirUbicacion(personaje.ubicacionMuggle()));
        slug.setText(personaje.slug());
        especie.setText(Formato.oGuion(personaje.especie()));
        genero.setText(Formato.oGuion(personaje.genero()));
        linaje.setText(Formato.oGuion(personaje.linaje()));
        patronus.setText(Formato.oGuion(personaje.patronus()));
        animagus.setText(Formato.oGuion(personaje.animagus()));
        pintarEditorial(personaje.editorial());
    }

    // --- Avatar y casa -------------------------------------------------------

    /**
     * Aplica el color de la casa al retrato y al chip.
     *
     * @param casa casa del personaje
     */
    private void pintarCasa(Casa casa) {
        chipCasa.setText(casa.etiqueta());
        chipCasa.setGraphic(new Circle(3.5, colorCasa(casa)));
        chipCasa.setGraphicTextGap(6);
        avatar.getStyleClass().removeIf(estilo -> estilo.startsWith("retrato--"));
        if (casa == Casa.SIN_CASA) {
            avatar.getStyleClass().add("retrato--sin-casa");
        }
    }

    /**
     * Color de la casa para el punto del chip.
     *
     * @param casa casa del personaje
     * @return color de la paleta
     */
    private static Color colorCasa(Casa casa) {
        return switch (casa) {
            case GRYFFINDOR -> Color.web("#7A2E33");
            case SLYTHERIN -> Color.web("#2E5247");
            case RAVENCLAW -> Color.web("#2C3E63");
            case HUFFLEPUFF -> Color.web("#C9A227");
            default -> Color.web("#3B4046");
        };
    }

    /**
     * Pinta el retrato o, si no hay, las iniciales.
     *
     * @param personaje ficha mostrada
     */
    private void pintarAvatar(Personaje personaje) {
        avatarImagen.setImage(null);
        avatarImagen.setVisible(false);
        avatarSello.setVisible(true);
        ampliar.setVisible(false);
        ampliar.setManaged(false);
        avatarIniciales.setText(Formato.iniciales(personaje.nombre()));
        avatarIniciales.setVisible(true);
        // La foto subida a mano sustituye a la que trajo la importación.
        String retrato = personaje.medios().foto();
        if (retrato == null || retrato.isBlank()) {
            return;
        }
        UUID esperado = personaje.id();
        Image miniatura = medios.cacheada(retrato, true);
        if (miniatura != null) {
            pintarAvatar(miniatura);
        }
        Image completa = medios.cacheada(retrato, false);
        if (completa != null) {
            pintarAvatar(completa);
            return;
        }
        medios.pedir(retrato, false, imagen -> {
            if (actual != null && esperado.equals(actual.id())) {
                pintarAvatar(imagen);
            }
        }, null);
    }

    /**
     * Coloca la imagen en el retrato.
     *
     * @param imagen retrato descargado
     */
    private void pintarAvatar(Image imagen) {
        avatarImagen.setViewport(Recortes.centrado(imagen.getWidth(), imagen.getHeight()));
        avatarImagen.setImage(imagen);
        avatarImagen.setVisible(true);
        avatarIniciales.setVisible(false);
        avatarSello.setVisible(false);
        ampliar.setVisible(true);
        ampliar.setManaged(true);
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
     * Pinta el lugar muggle con sus coordenadas.
     *
     * @param lugar ubicación de la ficha, puede ser nula
     * @return texto para la rejilla
     */
    private static String describirUbicacion(UbicacionMuggle lugar) {
        if (lugar == null) {
            return "—";
        }
        return lugar.nombreLugar() + "\n"
                + Formato.coordenada(lugar.latitud()) + " · " + Formato.coordenada(lugar.longitud());
    }

    // --- Editorial -----------------------------------------------------------

    /**
     * Pinta las etiquetas del bloque editorial.
     *
     * @param editorial contenido editorial, puede ser nulo
     */
    private void pintarEditorial(Editorial editorial) {
        boolean hay = editorial != null && editorial.hayContenido();
        editorialVacio.setVisible(!hay);
        editorialVacio.setManaged(!hay);
        pintarParrafos(biografiaEditorial, biografiaParrafos, editorial == null ? List.of() : editorial.biografia());
        pintarParrafos(citasEditorial, citasParrafos, editorial == null ? List.of() : editorial.citas());
        pintarParrafos(
                curiosidadesEditorial,
                curiosidadesParrafos,
                editorial == null ? List.of() : editorial.curiosidades());
        pintarEtiquetas(editorial);
    }

    /**
     * Pinta una lista de textos del editorial, una línea por párrafo.
     *
     * @param bloque    caja con el título de la sección
     * @param parrafos  caja donde van los párrafos
     * @param textos    textos del documento, puede estar vacía
     */
    private static void pintarParrafos(VBox bloque, VBox parrafos, List<String> textos) {
        parrafos.getChildren().clear();
        boolean hay = !textos.isEmpty();
        bloque.setVisible(hay);
        bloque.setManaged(hay);
        for (String texto : textos) {
            Label parrafo = new Label(texto);
            parrafo.getStyleClass().add("ficha__desc");
            parrafo.setWrapText(true);
            parrafos.getChildren().add(parrafo);
        }
    }

    /**
     * Pinta las etiquetas editoriales como chips.
     *
     * @param editorial bloque editorial, puede ser nulo
     */
    private void pintarEtiquetas(Editorial editorial) {
        etiquetas.getChildren().clear();
        boolean hay = editorial != null && !editorial.etiquetas().isEmpty();
        etiquetasEditorial.setVisible(hay);
        etiquetasEditorial.setManaged(hay);
        if (!hay) {
            return;
        }
        editorial.etiquetas().forEach(texto -> {
            Label chip = new Label(texto);
            chip.getStyleClass().add("etiqueta");
            chip.setAccessibleText("Etiqueta editorial " + texto);
            etiquetas.getChildren().add(chip);
        });
    }

    /** La ficha no mantiene recursos abiertos. */
    @Override
    public void close() {
        actual = null;
    }
}
