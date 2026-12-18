/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.InformeAnuario;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.servicio.InformeServicio;
import com.codeforge.anuario.utiles.Avisos;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Diálogo de informes.
 *
 * <p>Muestra los agregados que devuelve {@code /informes/anuario} —totales,
 * casas, roles y material disponible— y permite guardar el PDF compuesto por
 * JasperReports o el CSV del listado con los filtros activos. El servidor no
 * acepta filtros en los agregados, así que las cifras son siempre del catálogo
 * completo.</p>
 */
public final class InformeControlador {

    private static final System.Logger REGISTRO = System.getLogger(InformeControlador.class.getName());

    private final ApiCliente api;
    private final FichaServicio escrituras;
    private final FiltroPersonajes filtro;

    @FXML private Label total;
    @FXML private Label casas;
    @FXML private Label roles;
    @FXML private Label detalle;
    @FXML private Label error;
    @FXML private VBox barras;
    @FXML private ProgressIndicator progreso;

    /**
     * Crea el diálogo.
     *
     * @param api        cliente de la API
     * @param escrituras servicio de exportación CSV
     * @param filtro     filtros activos del listado
     */
    public InformeControlador(ApiCliente api, FichaServicio escrituras, FiltroPersonajes filtro) {
        this.api = api;
        this.escrituras = escrituras;
        this.filtro = filtro;
    }

    /** Pide los agregados al servidor. */
    @FXML
    private void initialize() {
        error.setVisible(false);
        error.setManaged(false);
        progreso.setVisible(true);
        Task<InformeAnuario> tarea = new Task<>() {
            @Override
            protected InformeAnuario call() throws Exception {
                return api.informe();
            }
        };
        tarea.setOnSucceeded(evento -> {
            progreso.setVisible(false);
            pintar(tarea.getValue());
        });
        tarea.setOnFailed(evento -> {
            progreso.setVisible(false);
            fallo(tarea.getException());
        });
        Thread hilo = new Thread(tarea, "anuario-informe-datos");
        hilo.setDaemon(true);
        hilo.start();
    }

    /**
     * Pinta las cifras y las barras por casa.
     *
     * @param datos agregados recibidos
     */
    private void pintar(InformeAnuario datos) {
        total.setText(String.valueOf(datos.total()));
        casas.setText(String.valueOf(datos.porCasa().size()));
        roles.setText(String.valueOf(datos.porRol().size()));
        detalle.setText(datos.conRetrato() + " con retrato · "
                + datos.conVideo() + " con vídeo · "
                + datos.conUbicacionMuggle() + " con ubicación muggle. Fuente: GET /informes/anuario.");
        barras.getChildren().clear();
        int maximo = datos.porCasa().stream().mapToInt(InformeAnuario.TotalCasa::total).max().orElse(1);
        datos.porCasa().stream()
                .sorted((uno, otro) -> Integer.compare(otro.total(), uno.total()))
                .forEach(fila -> barras.getChildren().add(barra(fila, maximo)));
    }

    /**
     * Crea una fila de la gráfica de casas.
     *
     * @param fila   recuento de una casa
     * @param maximo total de la casa mayor
     * @return fila lista para el panel
     */
    private HBox barra(InformeAnuario.TotalCasa fila, int maximo) {
        Label nombre = new Label(fila.etiqueta());
        nombre.getStyleClass().add("nombre");
        nombre.setMinWidth(96);
        nombre.setPrefWidth(96);

        javafx.scene.control.ProgressBar pista = new javafx.scene.control.ProgressBar(
                maximo == 0 ? 0 : (double) fila.total() / maximo);
        pista.getStyleClass().add("barra-progreso");
        pista.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(pista, Priority.ALWAYS);
        pista.setAccessibleText(fila.etiqueta() + ": " + fila.total() + " fichas");

        Label cuenta = new Label(String.valueOf(fila.total()));
        cuenta.getStyleClass().add("cuenta");
        cuenta.setMinWidth(34);

        HBox caja = new HBox(12, nombre, pista, cuenta);
        caja.getStyleClass().add("barra-casa");
        caja.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        return caja;
    }

    /** Guarda el informe PDF. */
    @FXML
    private void generarPdf() {
        File destino = elegir("Guardar el informe del anuario", "informe-anuario.pdf",
                new FileChooser.ExtensionFilter("Documento PDF", "*.pdf"));
        if (destino == null) {
            return;
        }
        Task<Void> tarea = new Task<>() {
            @Override
            protected Void call() throws Exception {
                InformeAnuario datos = api.informe();
                new InformeServicio().guardar(datos, api.origen(),
                        InformeServicio.galeria(api, filtro), destino.toPath());
                return null;
            }
        };
        tarea.setOnSucceeded(evento -> {
            progreso.setVisible(false);
            detalle.setText("Informe guardado en " + destino.getName() + ".");
        });
        tarea.setOnFailed(evento -> {
            progreso.setVisible(false);
            fallo(tarea.getException());
        });
        progreso.setVisible(true);
        lanzar(tarea, "informe-pdf");
    }

    /** Guarda el CSV con los filtros del listado. */
    @FXML
    private void exportarCsv() {
        File destino = elegir("Guardar el catálogo en CSV", "anuario.csv",
                new FileChooser.ExtensionFilter("Archivo CSV", "*.csv"));
        if (destino == null) {
            return;
        }
        Task<Void> tarea = new Task<>() {
            @Override
            protected Void call() throws Exception {
                byte[] datos = escrituras.exportar(filtro);
                try {
                    Files.write(destino.toPath(), datos);
                } catch (IOException fallo) {
                    throw ErrorApi.respuestaInvalida("No se pudo escribir " + destino.getName() + ".", fallo);
                }
                return null;
            }
        };
        tarea.setOnSucceeded(evento -> {
            progreso.setVisible(false);
            detalle.setText("Catálogo exportado en " + destino.getName() + ".");
        });
        tarea.setOnFailed(evento -> {
            progreso.setVisible(false);
            fallo(tarea.getException());
        });
        progreso.setVisible(true);
        lanzar(tarea, "informe-csv");
    }

    /** Cierra el diálogo. */
    @FXML
    private void cerrar() {
        if (total.getScene() != null && total.getScene().getWindow() instanceof Stage stage) {
            stage.close();
        }
    }

    /**
     * Abre el selector de archivo.
     *
     * @param titulo   título del diálogo
     * @param nombre   nombre propuesto
     * @param filtro   extensión admitida
     * @return archivo elegido, o {@code null}
     */
    private File elegir(String titulo, String nombre, FileChooser.ExtensionFilter filtro) {
        FileChooser selector = new FileChooser();
        selector.setTitle(titulo);
        selector.setInitialFileName(nombre);
        selector.getExtensionFilters().add(filtro);
        return selector.showSaveDialog(total.getScene() == null ? null : total.getScene().getWindow());
    }

    /**
     * Muestra un fallo.
     *
     * @param causa excepción recibida
     */
    private void fallo(Throwable causa) {
        REGISTRO.log(System.Logger.Level.WARNING, "Fallo en el informe", causa);
        error.setText(Avisos.mensaje(causa));
        error.setVisible(true);
        error.setManaged(true);
    }

    /**
     * Lanza una tarea en un hilo daemon.
     *
     * @param tarea  trabajo de fondo
     * @param nombre nombre del hilo
     */
    private static void lanzar(Task<?> tarea, String nombre) {
        Thread hilo = new Thread(tarea, "anuario-" + nombre);
        hilo.setDaemon(true);
        hilo.start();
    }
}
