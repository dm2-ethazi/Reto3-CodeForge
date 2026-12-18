/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.ImportacionResultado;
import com.codeforge.anuario.modelo.ImportacionSolicitud;
import com.codeforge.anuario.modelo.PendienteRevision;
import com.codeforge.anuario.navegacion.Dialogos;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.utiles.Avisos;
import com.codeforge.anuario.utiles.I18n;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Diálogo de importación desde PotterDB.
 *
 * <p>El contrato es explícito: se importa una ficha concreta o una búsqueda
 * acotada, nunca un volcado. Cuando la búsqueda encuentra varias coincidencias,
 * el servidor no elige: devuelve los candidatos y aquí se elige uno, que se
 * importa en una segunda llamada con su {@code slug}.</p>
 *
 * <p>{@code forzarOrigen} sobrescribe lo editado a mano con los datos de
 * PotterDB. Sin marcar, la reimportación conserva los campos que alguien tocó.</p>
 *
 * <p>Lo que PotterDB no entrega en la forma del contrato no bloquea la
 * importación: la ficha entra y los valores dudosos quedan pendientes. Al
 * terminar se abre un diálogo por campo —primero los alias, luego el año— y el
 * botón «Revisar datos dudosos» permite volver a él mientras la ventana siga
 * abierta.</p>
 */
public final class ImportarControlador {

    /** Etiqueta del filtro sin casa. */
    private static final String TODAS = "Todas las casas";

    /** Servicio de escritura. */
    private final FichaServicio servicio;

    /** Coincidencias pendientes de elegir. */
    private final ObservableList<ImportacionResultado.Candidato> candidatos = FXCollections.observableArrayList();

    /** Datos dudosos de la última importación. */
    private List<PendienteRevision> pendientes = List.of();

    /** Indica si se importó algo, para recargar el listado al cerrar. */
    private boolean cambios;

    /** Último resumen del servidor, para enseñarlo al cerrar el diálogo. */
    private String ultimoResumen = "";

    @FXML private TextField busqueda;
    @FXML private ComboBox<String> casa;
    @FXML private Spinner<Integer> maximo;
    @FXML private CheckBox forzar;
    @FXML private Button buscar;
    @FXML private Button importarElegido;
    @FXML private Button revisar;
    @FXML private Label resumen;
    @FXML private Label estado;
    @FXML private Label error;
    @FXML private ProgressIndicator progreso;
    @FXML private ListView<ImportacionResultado.Candidato> lista;

    /**
     * Crea el diálogo.
     *
     * @param servicio importación y escrituras
     */
    public ImportarControlador(FichaServicio servicio) {
        this.servicio = servicio;
    }

    /** Prepara el formulario. */
    @FXML
    private void initialize() {
        List<String> casas = new java.util.ArrayList<>();
        casas.add(TODAS);
        casas.addAll(Arrays.stream(Casa.values()).map(Casa::etiqueta).toList());
        casa.getItems().setAll(casas);
        casa.setValue(TODAS);
        maximo.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                1, ImportacionSolicitud.MAXIMO_PERMITIDO, 10));
        lista.setItems(candidatos);
        lista.setPlaceholder(new Label("Las coincidencias aparecerán aquí."));
        lista.setOnMouseClicked(evento -> {
            if (evento.getClickCount() == 2) {
                importarCandidato();
            }
        });
        lista.getSelectionModel().selectedItemProperty().addListener(
                (observable, viejo, nuevo) -> importarElegido.setDisable(nuevo == null));
        importarElegido.setDisable(true);
        revisar.setDisable(true);
        error.setVisible(false);
        error.setManaged(false);
        progreso.setVisible(false);
        progreso.setManaged(false);
        resumen.setText("");
        anunciarEstado("Escribe un nombre o parte de él para buscar en PotterDB.");
        Platform.runLater(busqueda::requestFocus);
    }

    /**
     * Indica si se importó algo.
     *
     * @return {@code true} si hay que recargar el listado
     */
    public boolean huboCambios() {
        return cambios;
    }

    /**
     * Último resumen que devolvió el servidor.
     *
     * @return texto de la importación, o cadena vacía
     */
    public String resumen() {
        return ultimoResumen;
    }

    // --- Acciones -----------------------------------------------------------

    /** Busca en PotterDB con los datos del formulario. */
    @FXML
    private void buscarEnPotterdb() {
        String texto = busqueda.getText() == null ? "" : busqueda.getText().trim();
        if (texto.isEmpty()) {
            mostrarError("Escribe un nombre para buscar en PotterDB.");
            return;
        }
        limpiarError();
        ejecutar(ImportacionSolicitud.buscando(texto, casaSeleccionada(), maximo.getValue()), true);
    }

    /** Vuelve a abrir los datos dudosos de la última importación. */
    @FXML
    private void revisarPendientes() {
        abrirRevision();
    }

    /** Importa la coincidencia elegida en la lista. */
    @FXML
    private void importarCandidato() {
        ImportacionResultado.Candidato elegido = lista.getSelectionModel().getSelectedItem();
        if (elegido == null) {
            return;
        }
        limpiarError();
        ejecutar(new ImportacionSolicitud(elegido.slug(), null, null, 1, forzar.isSelected()), false);
    }

    /** Cierra el diálogo. */
    @FXML
    private void cerrarVentana() {
        ((Stage) busqueda.getScene().getWindow()).close();
    }

    // --- Carga --------------------------------------------------------------

    /**
     * Lanza la importación.
     *
     * @param solicitud petición preparada
     * @param conservarCandidatos si hay que repintar la lista con la respuesta
     */
    private void ejecutar(ImportacionSolicitud solicitud, boolean conservarCandidatos) {
        Task<ImportacionResultado> tarea = new Task<>() {
            @Override
            protected ImportacionResultado call() throws Exception {
                return servicio.importar(solicitud);
            }
        };
        tarea.setOnSucceeded(evento -> {
            ocupado(false);
            mostrar(tarea.getValue(), conservarCandidatos);
        });
        tarea.setOnFailed(evento -> {
            ocupado(false);
            mostrarError(Avisos.mensaje(tarea.getException()));
        });
        ocupado(true);
        Thread hilo = new Thread(tarea, "anuario-importar");
        hilo.setDaemon(true);
        hilo.start();
    }

    /**
     * Pinta el informe de la importación.
     *
     * @param informe resultado del servidor
     * @param conservarCandidatos si la lista se sustituye con los candidatos
     */
    private void mostrar(ImportacionResultado informe, boolean conservarCandidatos) {
        ultimoResumen = informe.resumen();
        resumen.setText(informe.resumen());
        boolean importada = informe.importados() + informe.actualizados() > 0;
        if (importada) {
            cambios = true;
        }
        // El resultado se ve de un vistazo: verde si entró la ficha.
        resumen.getStyleClass().removeAll("aviso--ok", "aviso--mal");
        if (importada) {
            resumen.getStyleClass().add("aviso--ok");
        }
        if (conservarCandidatos) {
            candidatos.setAll(informe.candidatos());
            if (informe.hayCandidatos()) {
                anunciarEstado(informe.candidatos().size() == 1
                        ? "Hay una coincidencia. Elígela para importarla."
                        : "Hay " + informe.candidatos().size() + " coincidencias. Elige una para importarla.");
                return;
            }
        }
        if (informe.editados() > 0 && !forzar.isSelected()) {
            avisarConservada(informe.editados());
        }
        pendientes = informe.pendientes();
        revisar.setDisable(pendientes.isEmpty());
        anunciarEstado(informe.importados() + informe.actualizados() > 0
                ? "Listo: la ficha ya está en el anuario."
                : "PotterDB no devolvió ninguna ficha que importar.");
        abrirRevision();
    }

    /**
     * Abre un diálogo por campo con datos dudosos.
     *
     * <p>Cada campo se decide entero: los cinco alias dudosos se resuelven con
     * una sola decisión. Las ventanas salen en orden y cada una abre la
     * siguiente al cerrarse. La revisión no bloquea nada: si se cierra sin
     * decidir, la ficha sigue guardada con el valor seguro y los pendientes
     * quedan en el servidor.</p>
     */
    private void abrirRevision() {
        if (pendientes.isEmpty()) {
            return;
        }
        Map<String, List<PendienteRevision>> grupos = new LinkedHashMap<>();
        for (PendienteRevision pendiente : pendientes) {
            grupos.computeIfAbsent(pendiente.campo(), clave -> new ArrayList<>()).add(pendiente);
        }
        Window duenio = busqueda.getScene().getWindow();
        for (Map.Entry<String, List<PendienteRevision>> grupo : grupos.entrySet()) {
            RevisionControlador dialogo =
                    new RevisionControlador(servicio, grupo.getKey(), grupo.getValue());
            Dialogos.abrir("revision.fxml", dialogo, I18n.t("revision.ventana"), 780, 560, duenio);
            if (dialogo.huboCambios()) {
                cambios = true;
                quitarResueltos(dialogo.resueltos());
            }
        }
        revisar.setDisable(pendientes.isEmpty());
        if (cambios) {
            anunciarEstado(I18n.t("revision.guardado"));
        }
    }

    /**
     * Avisa de que la ficha existía con cambios y no se sobrescribió.
     *
     * <p>El servidor conserva lo editado a mano salvo que se pida
     * {@code forzarOrigen}. En vez de dejar el contador «conservado» sin
     * explicar, se dice qué pasó y cómo traer los datos de PotterDB.</p>
     *
     * @param cuantos fichas que se conservaron como estaban
     */
    private void avisarConservada(int cuantos) {
        Alert aviso = new Alert(Alert.AlertType.WARNING);
        aviso.initOwner(busqueda.getScene().getWindow());
        aviso.setTitle(I18n.t("importar.conservado.titulo"));
        aviso.setHeaderText(I18n.t("importar.conservado.titulo"));
        aviso.setContentText(I18n.t("importar.conservado.cuerpo", cuantos));
        Dialogos.estilizar(aviso);
        aviso.showAndWait();
    }

    /**
     * Quita de la lista los pendientes que ya se decidieron.
     *
     * @param resueltos pendientes cerrados en la ventana anterior
     */
    private void quitarResueltos(List<PendienteRevision> resueltos) {
        List<PendienteRevision> quedan = new ArrayList<>();
        for (PendienteRevision pendiente : pendientes) {
            boolean cerrado = resueltos.stream()
                    .anyMatch(dato -> dato.id().equals(pendiente.id()));
            if (!cerrado) {
                quedan.add(pendiente);
            }
        }
        pendientes = List.copyOf(quedan);
    }

    /**
     * Casa elegida en el filtro.
     *
     * @return casa, o {@code null} si se importa sin casa fija
     */
    private Casa casaSeleccionada() {
        String texto = casa.getValue();
        if (texto == null || TODAS.equals(texto)) {
            return null;
        }
        return Arrays.stream(Casa.values())
                .filter(valor -> valor.etiqueta().equals(texto))
                .findFirst()
                .orElse(null);
    }

    /**
     * Bloquea el formulario mientras se consulta.
     *
     * @param ocupado estado deseado
     */
    private void ocupado(boolean ocupado) {
        progreso.setVisible(ocupado);
        progreso.setManaged(ocupado);
        buscar.setDisable(ocupado);
        importarElegido.setDisable(ocupado || lista.getSelectionModel().getSelectedItem() == null);
        buscar.setText(ocupado ? "Consultando…" : "Buscar e importar");
        buscar.setAccessibleText(ocupado ? "Consultando PotterDB" : "Buscar e importar");
    }

    /**
     * Escribe el estado y lo anuncia como región en vivo.
     *
     * @param texto mensaje para el usuario
     */
    private void anunciarEstado(String texto) {
        estado.setText(texto);
        estado.setAccessibleText(texto == null || texto.isBlank() ? "Estado de la importación" : texto);
        estado.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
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
        error.setAccessibleText("Error de la importación");
        error.setVisible(false);
        error.setManaged(false);
    }
}
