/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.EstadoCache;
import com.codeforge.anuario.modelo.PersonajeResumen;
import com.codeforge.anuario.modelo.SobreAnuario;
import com.codeforge.anuario.servicio.CacheServicio;
import com.codeforge.anuario.utiles.Avisos;
import com.codeforge.anuario.utiles.Formato;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressIndicator;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Diálogo de la caché {@code .anu}.
 *
 * <p>Enseña el estado que publica el servidor y la copia que hay en el equipo,
 * y permite descargarla o comprobarla sin conexión. La copia local se lee del
 * disco, no de la red: es la que se consultaría si la API no estuviera
 * disponible.</p>
 *
 * <p>El archivo se guarda byte a byte, comprobando antes la etiqueta de la
 * respuesta, y al leerlo se recalcula la huella del sobre. Si algo no cuadra, se
 * avisa y no se pinta el catálogo: mejor sin caché que con una caché falsa.</p>
 */
public final class CacheControlador {

    /** Servicio de la caché. */
    private final CacheServicio cache;

    /** Dirección de la API, para el resumen. */
    private final String origen;

    /** Archivo de la copia local que se lee y se sobrescribe. */
    private final Path archivo;

    /** Fichas leídas de la caché. */
    private final ObservableList<PersonajeResumen> fichas = FXCollections.observableArrayList();

    @FXML private Label version;
    @FXML private Label generado;
    @FXML private Label total;
    @FXML private Label huella;
    @FXML private Label copia;
    @FXML private Label ruta;
    @FXML private Label estado;
    @FXML private Label error;
    @FXML private ListView<PersonajeResumen> lista;
    @FXML private Button descargar;
    @FXML private ProgressIndicator progreso;

    /**
     * Crea el diálogo.
     *
     * @param cache  servicio de la caché
     * @param origen dirección de la API
     */
    public CacheControlador(CacheServicio cache, String origen) {
        this(cache, origen, rutaLocal());
    }

    /**
     * Crea el diálogo con una copia local concreta.
     *
     * @param cache   servicio de la caché
     * @param origen  dirección de la API
     * @param archivo archivo de la copia local
     */
    public CacheControlador(CacheServicio cache, String origen, Path archivo) {
        this.cache = cache;
        this.origen = origen;
        this.archivo = archivo;
    }

    /** Prepara la lista y consulta el estado y la copia local. */
    @FXML
    private void initialize() {
        lista.setItems(fichas);
        lista.setPlaceholder(new Label("Descarga el sobre o lee la copia local."));
        lista.setCellFactory(vista -> new CeldaFicha());
        ruta.setText(archivo.toString());
        error.setVisible(false);
        error.setManaged(false);
        progreso.setVisible(false);
        progreso.setManaged(false);
        version.setText("—");
        generado.setText("—");
        total.setText("—");
        huella.setText("—");
        copia.setText("Buscando…");
        anunciarEstado("Consultando " + origen + "…");
        consultarEstado();
        leerLocal();
    }

    /**
     * Ruta de la copia local del sobre.
     *
     * <p>Vive en la carpeta del usuario, fuera del proyecto: es un dato de
     * trabajo del equipo, no parte del código.</p>
     *
     * @return archivo {@code .anuario/anuario.anu}
     */
    public static Path rutaLocal() {
        return Path.of(System.getProperty("user.home"), ".anuario", SobreAnuario.nombreArchivo());
    }

    // --- Acciones -----------------------------------------------------------

    /** Descarga el sobre del servidor sobre la copia local. */
    @FXML
    private void descargarSobre() {
        guardarEn(archivo);
    }

    /** Descarga el sobre en la ruta que elija el usuario. */
    @FXML
    private void guardarComo() {
        FileChooser selector = new FileChooser();
        selector.setTitle("Guardar la caché del anuario");
        selector.setInitialFileName(SobreAnuario.nombreArchivo());
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("Sobre del anuario", "*.anu"));
        File destino = selector.showSaveDialog(ventana());
        if (destino != null) {
            guardarEn(destino.toPath());
        }
    }

    /** Vuelve a leer la copia local sin usar la red. */
    @FXML
    private void comprobarCopia() {
        leerLocal();
    }

    /** Cierra el diálogo. */
    @FXML
    private void cerrarVentana() {
        ((Stage) lista.getScene().getWindow()).close();
    }

    // --- Carga --------------------------------------------------------------

    /** Pide el estado publicado del sobre. */
    private void consultarEstado() {
        Task<EstadoCache> tarea = new Task<>() {
            @Override
            protected EstadoCache call() throws Exception {
                return cache.estado();
            }
        };
        tarea.setOnSucceeded(evento -> {
            EstadoCache datos = tarea.getValue();
            version.setText(String.valueOf(datos.version()));
            generado.setText(Formato.fechaHora(datos.generadoEn()));
            total.setText(Formato.fichas(datos.total()));
            huella.setText(datos.huellaCorta());
        });
        tarea.setOnFailed(evento -> mostrarError(Avisos.mensaje(tarea.getException())));
        lanzar(tarea);
    }

    /** Lee la copia local, si existe. */
    private void leerLocal() {
        if (!Files.isRegularFile(archivo)) {
            copia.setText("No hay copia local.");
            fichas.clear();
            return;
        }
        Task<SobreAnuario> tarea = new Task<>() {
            @Override
            protected SobreAnuario call() throws Exception {
                return cache.leer(archivo);
            }
        };
        tarea.setOnSucceeded(evento -> {
            pintar(tarea.getValue());
            copia.setText("Copia local verificada · " + Formato.fechaHora(tarea.getValue().generadoEn()));
        });
        tarea.setOnFailed(evento -> {
            copia.setText("La copia local no es válida.");
            fichas.clear();
            mostrarError(Avisos.mensaje(tarea.getException()));
        });
        lanzar(tarea);
    }

    /**
     * Descarga y guarda el sobre en una ruta.
     *
     * @param destino archivo de destino
     */
    private void guardarEn(Path destino) {
        Task<SobreAnuario> tarea = new Task<>() {
            @Override
            protected SobreAnuario call() throws Exception {
                if (destino.getParent() != null) {
                    try {
                        Files.createDirectories(destino.getParent());
                    } catch (IOException fallo) {
                        throw new IOException("No se pudo crear " + destino.getParent() + ".", fallo);
                    }
                }
                return cache.descargar(destino);
            }
        };
        tarea.setOnSucceeded(evento -> {
            ocupado(false);
            limpiarError();
            pintar(tarea.getValue());
            copia.setText("Guardada · " + Formato.fechaHora(tarea.getValue().generadoEn()));
            anunciarEstado("Caché guardada en " + destino + ".");
            ruta.setText(destino.toString());
        });
        tarea.setOnFailed(evento -> {
            ocupado(false);
            mostrarError(Avisos.mensaje(tarea.getException()));
        });
        ocupado(true);
        lanzar(tarea);
    }

    /**
     * Pinta el sobre leído y su resumen.
     *
     * @param sobre catálogo verificado
     */
    private void pintar(SobreAnuario sobre) {
        fichas.setAll(sobre.personajes());
        version.setText(String.valueOf(sobre.version()));
        generado.setText(Formato.fechaHora(sobre.generadoEn()));
        total.setText(Formato.fichas(sobre.total()));
        huella.setText(sobre.sha256() == null || sobre.sha256().length() < 12
                ? "—"
                : sobre.sha256().substring(0, 12) + "…");
        anunciarEstado("Sobre leído: " + sobre.personajes().size() + " fichas.");
    }

    /**
     * Bloquea el diálogo mientras se descarga.
     *
     * @param ocupado estado deseado
     */
    private void ocupado(boolean ocupado) {
        progreso.setVisible(ocupado);
        progreso.setManaged(ocupado);
        descargar.setDisable(ocupado);
        if (ocupado) {
            anunciarEstado("Descargando el sobre…");
        }
    }

    /**
     * Escribe el estado y lo anuncia como región en vivo.
     *
     * @param texto mensaje para el usuario
     */
    private void anunciarEstado(String texto) {
        estado.setText(texto);
        estado.setAccessibleText(texto == null || texto.isBlank() ? "Estado de la caché" : texto);
        estado.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /**
     * Ventana del diálogo.
     *
     * @return ventana que contiene la lista
     */
    private Stage ventana() {
        return (Stage) lista.getScene().getWindow();
    }

    /**
     * Muestra un error bajo el resumen.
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
        error.setAccessibleText("Error de la caché");
        error.setVisible(false);
        error.setManaged(false);
    }

    /**
     * Arranca la tarea en un hilo daemon.
     *
     * @param tarea trabajo de red o disco
     */
    private static void lanzar(Task<?> tarea) {
        Thread hilo = new Thread(tarea, "anuario-cache");
        hilo.setDaemon(true);
        hilo.start();
    }

    /** Celda de una ficha leída de la caché. */
    private static final class CeldaFicha extends ListCell<PersonajeResumen> {

        @Override
        protected void updateItem(PersonajeResumen fila, boolean vacia) {
            super.updateItem(fila, vacia);
            if (vacia || fila == null) {
                setText(null);
                return;
            }
            String casa = fila.casa() == null ? "Sin casa" : fila.casa().etiqueta();
            setText(fila.nombre() + "  ·  " + casa);
        }
    }
}
