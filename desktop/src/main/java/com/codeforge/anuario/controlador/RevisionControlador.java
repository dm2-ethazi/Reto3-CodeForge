/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.PendienteRevision;
import com.codeforge.anuario.navegacion.Dialogos;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.servicio.ValidacionRevision;
import com.codeforge.anuario.utiles.Avisos;
import com.codeforge.anuario.utiles.I18n;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Diálogo de los datos dudosos de un solo campo.
 *
 * <p>Se abre uno por campo, en el orden en que llegaron: primero los alias, y
 * al cerrarse, el año o lo que quede. La tabla enseña todos los valores de ese
 * campo y, a la derecha, el motivo por el que son dudosos. Una sola decisión
 * cierra todos los pendientes del campo: no hay que normalizar cinco alias uno
 * a uno.</p>
 *
 * <p>Tres caminos: elegir una o varias filas y pulsar «Mantener los elegidos»
 * guarda esos valores de PotterDB; escribir en el campo y pulsar «Normalizar»
 * guarda el texto y descarta los valores de origen; «No normalizar» descarta
 * todos y deja el campo vacío. Las dos decisiones que borran el resto piden
 * confirmación.</p>
 */
public final class RevisionControlador {

    /** Decisión que guarda un valor en la ficha. */
    private static final String ACEPTAR = "ACEPTAR";

    /** Decisión que deja el campo sin el dato dudoso. */
    private static final String DESCARTAR = "DESCARTAR";

    /** Servicio de escritura. */
    private final FichaServicio servicio;

    /** Campo al que pertenecen los datos dudosos. */
    private final String campo;

    /** Valores dudosos de ese campo. */
    private final ObservableList<PendienteRevision> pendientes;

    /** Pendientes que se cerraron en esta ventana. */
    private final List<PendienteRevision> resueltos = new ArrayList<>();

    /** Indica si se resolvió algo, para recargar el listado al cerrar. */
    private boolean cambios;

    @FXML private Label subtitulo;
    @FXML private TableView<PendienteRevision> tabla;
    @FXML private TableColumn<PendienteRevision, String> colValor;
    @FXML private TableColumn<PendienteRevision, String> colPropuesta;
    @FXML private TableColumn<PendienteRevision, String> colMotivo;
    @FXML private Label sugerencias;
    @FXML private Label contador;
    @FXML private TextField texto;
    @FXML private Label error;
    @FXML private Label aviso;
    @FXML private Button mantener;
    @FXML private Button normalizar;
    @FXML private Button noNormalizar;
    @FXML private ProgressIndicator progreso;

    /**
     * Crea el diálogo.
     *
     * @param servicio    escrituras de fichas y revisiones
     * @param campo       campo del que se decide
     * @param datos       valores dudosos de ese campo
     */
    public RevisionControlador(FichaServicio servicio, String campo, List<PendienteRevision> datos) {
        this.servicio = servicio;
        this.campo = campo;
        this.pendientes = FXCollections.observableArrayList(datos);
    }

    /** Prepara la tabla y el formulario. */
    @FXML
    private void initialize() {
        subtitulo.setText(campoLegible(campo));
        colValor.setCellValueFactory(fila ->
                new SimpleStringProperty(texto(fila.getValue().valorOrigen())));
        // El valor de origen puede no caber: el tooltip lo enseña entero.
        colValor.setCellFactory(columna -> new TableCell<>() {
            @Override
            protected void updateItem(String valor, boolean vacia) {
                super.updateItem(valor, vacia);
                setText(vacia ? null : valor);
                setTooltip(vacia || valor == null || valor.isBlank() ? null : new Tooltip(valor));
            }
        });
        colPropuesta.setCellValueFactory(fila ->
                new SimpleStringProperty(texto(fila.getValue().valorPropuesto())));
        colMotivo.setCellValueFactory(fila ->
                new SimpleStringProperty(motivoLegible(fila.getValue().motivo())));
        tabla.setItems(pendientes);
        tabla.setPlaceholder(new Label(I18n.t("revision.listo")));
        tabla.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        tabla.getSelectionModel().selectedItemProperty().addListener(
                (observable, viejo, nuevo) -> pintar(nuevo));
        error.setVisible(false);
        error.setManaged(false);
        progreso.setVisible(false);
        progreso.setManaged(false);
        aviso.setText("");
        texto.setText("");
        mantener.setDisable(true);
        if (!pendientes.isEmpty()) {
            tabla.getSelectionModel().selectFirst();
        }
        actualizar();
    }

    /**
     * Pendientes que se cerraron en esta ventana.
     *
     * @return datos ya resueltos
     */
    public List<PendienteRevision> resueltos() {
        return List.copyOf(resueltos);
    }

    /**
     * Indica si se resolvió algún pendiente.
     *
     * @return {@code true} si hay que recargar el listado
     */
    public boolean huboCambios() {
        return cambios;
    }

    // --- Acciones -----------------------------------------------------------

    /** Guarda los valores de las filas elegidas y descarta el resto. */
    @FXML
    private void mantenerElegidos() {
        List<PendienteRevision> elegidos = List.copyOf(tabla.getSelectionModel().getSelectedItems());
        if (elegidos.isEmpty()) {
            mostrarError(I18n.t("revision.eligeFila"));
            return;
        }
        limpiarError();
        Map<PendienteRevision, String> valores = new LinkedHashMap<>();
        for (PendienteRevision elegido : elegidos) {
            // Se guarda la columna «Propuesta»: el valor de origen puede ser un
            // texto largo que el modelo no admite, como un rango de fechas.
            String propuesta = texto(elegido.valorPropuesto()).trim();
            valores.put(elegido, propuesta.isEmpty() ? texto(elegido.valorOrigen()) : propuesta);
        }
        aplicar(valores);
    }

    /** Guarda el texto escrito y descarta todos los valores de origen. */
    @FXML
    private void normalizar() {
        PendienteRevision primero = tabla.getSelectionModel().getSelectedItem();
        if (primero == null && !pendientes.isEmpty()) {
            primero = pendientes.get(0);
        }
        if (primero == null) {
            return;
        }
        limpiarError();
        ValidacionRevision.Resultado resultado = ValidacionRevision.validar(campo, texto.getText());
        if (!resultado.valido()) {
            mostrarError(resultado.error());
            texto.requestFocus();
            return;
        }
        String valor = resultado.valor();
        int cuantos = pendientes.size();
        if (!confirmar(I18n.t("revision.confirmar.texto.titulo"),
                I18n.t("revision.confirmar.texto.cuerpo", valor, cuantos))) {
            return;
        }
        Map<PendienteRevision, String> valores = new LinkedHashMap<>();
        valores.put(primero, valor);
        aplicar(valores);
    }

    /** Descarta todos los valores dudosos del campo. */
    @FXML
    private void noNormalizar() {
        if (pendientes.isEmpty()) {
            return;
        }
        limpiarError();
        if (!confirmar(I18n.t("revision.confirmar.descartar.titulo"),
                I18n.t("revision.confirmar.descartar.cuerpo", campoLegible(campo)))) {
            return;
        }
        aplicar(Map.of());
    }

    // --- Auxiliares ---------------------------------------------------------

    /**
     * Envía la decisión del campo y cierra la ventana.
     *
     * @param aceptados valor que se guarda en cada pendiente elegido; los que
     *                  no están en el mapa se descartan
     */
    private void aplicar(Map<PendienteRevision, String> aceptados) {
        List<PendienteRevision> grupo = List.copyOf(pendientes);
        Task<List<PendienteRevision>> tarea = new Task<>() {
            @Override
            protected List<PendienteRevision> call() throws Exception {
                List<PendienteRevision> hechos = new ArrayList<>();
                for (PendienteRevision pendiente : grupo) {
                    if (aceptados.containsKey(pendiente)) {
                        servicio.revisar(pendiente.id(), ACEPTAR, aceptados.get(pendiente));
                    } else {
                        servicio.revisar(pendiente.id(), DESCARTAR, null);
                    }
                    hechos.add(pendiente);
                }
                return hechos;
            }
        };
        tarea.setOnSucceeded(evento -> {
            ocupado(false);
            cambios = true;
            resueltos.addAll(tarea.getValue());
            pendientes.removeAll(tarea.getValue());
            actualizar();
            cerrarVentana();
        });
        tarea.setOnFailed(evento -> {
            ocupado(false);
            mostrarError(Avisos.mensaje(tarea.getException()));
        });
        ocupado(true);
        Thread hilo = new Thread(tarea, "anuario-revision");
        hilo.setDaemon(true);
        hilo.start();
    }

    /**
     * Pinta los datos de la fila elegida.
     *
     * @param elegido pendiente seleccionado, o {@code null}
     */
    private void pintar(PendienteRevision elegido) {
        limpiarError();
        if (elegido == null) {
            sugerencias.setText("");
            mantener.setDisable(true);
            return;
        }
        sugerencias.setText(elegido.sugerencias().isEmpty()
                ? I18n.t("revision.sinSugerencias")
                : I18n.t("revision.sugerencias") + ": " + String.join(", ", elegido.sugerencias()));
        mantener.setDisable(false);
    }

    /** Escribe el recuento de datos del campo. */
    private void actualizar() {
        contador.setText(I18n.t("revision.grupo.cuenta", campoLegible(campo), pendientes.size()));
        boolean vacia = pendientes.isEmpty();
        normalizar.setDisable(vacia || progreso.isVisible());
        noNormalizar.setDisable(vacia || progreso.isVisible());
        mantener.setDisable(vacia || progreso.isVisible() || tabla.getSelectionModel().getSelectedItem() == null);
        texto.setDisable(vacia || progreso.isVisible());
    }

    /**
     * Pide confirmación antes de una decisión que borra datos de origen.
     *
     * @param titulo título y cabecera de la alerta
     * @param cuerpo explicación de lo que se pierde
     * @return {@code true} si la persona confirma
     */
    private boolean confirmar(String titulo, String cuerpo) {
        Alert alerta = new Alert(Alert.AlertType.WARNING);
        alerta.initOwner(tabla.getScene().getWindow());
        alerta.setTitle(titulo);
        alerta.setHeaderText(titulo);
        alerta.setContentText(cuerpo);
        ButtonType si = new ButtonType(I18n.t("revision.confirmar.si"), ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType(I18n.t("revision.confirmar.no"), ButtonBar.ButtonData.CANCEL_CLOSE);
        alerta.getButtonTypes().setAll(si, no);
        Dialogos.estilizar(alerta);
        return alerta.showAndWait().filter(elegida -> elegida == si).isPresent();
    }

    /**
     * Bloquea los controles mientras se guarda la decisión.
     *
     * @param ocupado estado deseado
     */
    private void ocupado(boolean ocupado) {
        progreso.setVisible(ocupado);
        progreso.setManaged(ocupado);
        actualizar();
    }

    /** Cierra la ventana para que se abra el siguiente campo. */
    private void cerrarVentana() {
        if (tabla.getScene() != null && tabla.getScene().getWindow() instanceof Stage ventana) {
            ventana.close();
        }
    }

    /**
     * Nombre del campo en el idioma activo.
     *
     * @param valor nombre del contrato
     * @return etiqueta para la interfaz
     */
    private static String campoLegible(String valor) {
        if (valor == null) {
            return "";
        }
        return switch (valor) {
            case "nombre" -> I18n.t("revision.campo.nombre");
            case "casa" -> I18n.t("revision.campo.casa");
            case "rol" -> I18n.t("revision.campo.rol");
            case "anioNacimiento" -> I18n.t("revision.campo.anio");
            case "fechaNacimiento" -> I18n.t("revision.campo.fechaNacimiento");
            case "lugarNacimiento" -> I18n.t("revision.campo.lugarNacimiento");
            case "paisNacimiento" -> I18n.t("revision.campo.paisNacimiento");
            case "especie" -> I18n.t("revision.campo.especie");
            case "genero" -> I18n.t("revision.campo.genero");
            case "linaje" -> I18n.t("revision.campo.linaje");
            case "patronus" -> I18n.t("revision.campo.patronus");
            case "animagus" -> I18n.t("revision.campo.animagus");
            case "alias" -> I18n.t("revision.campo.alias");
            case "varitaMadera" -> I18n.t("revision.campo.madera");
            case "varitaNucleo" -> I18n.t("revision.campo.nucleo");
            case "varitaLongitudCm" -> I18n.t("revision.campo.longitud");
            case "origenId" -> I18n.t("revision.campo.origen");
            default -> valor;
        };
    }

    /**
     * Motivo del pendiente en el idioma activo.
     *
     * @param valor código del motivo
     * @return etiqueta para la interfaz
     */
    private static String motivoLegible(String valor) {
        if (valor == null) {
            return "";
        }
        return switch (valor) {
            case "DESCONOCIDO" -> I18n.t("revision.motivo.desconocido");
            case "AMBIGUO" -> I18n.t("revision.motivo.ambiguo");
            case "FUERA_DE_RANGO" -> I18n.t("revision.motivo.fueraDeRango");
            case "SOBRE_LIMITE" -> I18n.t("revision.motivo.sobreLimite");
            case "FORMATO" -> I18n.t("revision.motivo.formato");
            case "APROXIMADO" -> I18n.t("revision.motivo.aproximado");
            default -> valor;
        };
    }

    /**
     * Texto seguro de un valor que puede venir nulo.
     *
     * @param dato valor del servidor
     * @return texto vacío si no hay valor
     */
    private static String texto(String dato) {
        return dato == null ? "" : dato;
    }

    /**
     * Muestra un error bajo el formulario.
     *
     * @param mensaje texto para el usuario
     */
    private void mostrarError(String mensaje) {
        error.setText(mensaje);
        error.setAccessibleText(mensaje);
        error.setVisible(true);
        error.setManaged(true);
        error.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /** Esconde el aviso de error. */
    private void limpiarError() {
        error.setText("");
        error.setAccessibleText("Error de la revisión");
        error.setVisible(false);
        error.setManaged(false);
    }
}
