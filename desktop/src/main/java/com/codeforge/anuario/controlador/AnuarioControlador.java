package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.Idioma;
import com.codeforge.anuario.utiles.I18n;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.CasasRespuesta;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.InformeAnuario;
import com.codeforge.anuario.modelo.Orden;
import com.codeforge.anuario.modelo.PaginaPersonajes;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.PersonajeResumen;
import com.codeforge.anuario.modelo.Sesion;
import com.codeforge.anuario.navegacion.Dialogos;
import com.codeforge.anuario.navegacion.Navegacion;
import com.codeforge.anuario.modelo.EstadoConexion;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.CacheServicio;
import com.codeforge.anuario.servicio.DetalleListadoServicio;
import com.codeforge.anuario.servicio.EditorialServicio;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.servicio.InformeServicio;
import com.codeforge.anuario.servicio.MediosServicio;
import com.codeforge.anuario.servicio.SesionServicio;
import com.codeforge.anuario.utiles.Formato;
import com.codeforge.anuario.utiles.Iconos;
import com.codeforge.anuario.utiles.Recortes;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.AccessibleAttribute;
import javafx.scene.AccessibleRole;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Controlador del anuario: filtros, listado paginado y ficha.
 *
 * <p>Todo lo que habla con la red se lanza en un {@link Task} para no congelar
 * la interfaz. Cada carga lleva un número de marca: si llega la respuesta de
 * una búsqueda que ya se ha sustituido por otra, se descarta. Así se evita que
 * una respuesta lenta pise el resultado de una búsqueda más reciente.</p>
 */
public final class AnuarioControlador implements AutoCloseable {

    private static final System.Logger REGISTRO = System.getLogger(AnuarioControlador.class.getName());

    /** Espera tras la última tecla antes de buscar. */
    private static final Duration ESPERA_BUSQUEDA = Duration.millis(320);

    private final Navegacion navegacion;
    private final SesionServicio sesion;
    private final ApiCliente api;
    private final MediosServicio medios;
    private final FichaControlador ficha;

    /** Escrituras: alta, parche, ubicación, medios, importación y CSV. */
    private final FichaServicio escrituras;

    /** Completa las columnas que el resumen del listado no trae. */
    private final DetalleListadoServicio detalles;

    /** Detalles de la página visible, por identificador. */
    private Map<UUID, Personaje> detallePagina = Map.of();

    /** Marca de la última hidratación de la página. */
    private int marcaDetalle;

    /** Rol elegido en el lateral, o {@code null} para todos. */
    private String rolElegido;

    /** Pistas de los botones cuando el rol no alcanza; se crean con la vista. */
    private Tooltip pistaEscribir;
    private Tooltip pistaAdmin;
    private Tooltip pistaFila;

    /** Filas visibles del listado. */
    private final ObservableList<PersonajeResumen> filas = FXCollections.observableArrayList();

    /** Roles vistos, para sugerirlos en el desplegable. */
    private final ObservableList<String> roles = FXCollections.observableArrayList();

    /** Un solo filtro de casa activo a la vez. */
    private final ToggleGroup grupoCasas = new ToggleGroup();

    /** Temporizador de la búsqueda. */
    private final PauseTransition espera = new PauseTransition(ESPERA_BUSQUEDA);

    /** Último filtro aplicado. */
    private FiltroPersonajes filtro = FiltroPersonajes.inicial();

    /** Marca de la última petición de listado. */
    private int marcaListado;

    /** Marca de la última petición de ficha. */
    private int marcaFicha;

    /** Evita que los cambios programáticos del desplegable disparen búsquedas. */
    private boolean ajustando;

    /** Sesión abierta, para decidir qué acciones se ofrecen. */
    private Sesion sesionActual;

    /** Ficha que hay que dejar seleccionada al repintar el listado. */
    private UUID seleccionarTrasCargar;

    /** Mensaje de éxito que sobrevive a la recarga del listado. */
    private String avisoPendiente;

    /** Escena donde están registrados los atajos, para retirarlos al salir. */
    private Scene escena;

    /** Atajos de teclado activos de esta pantalla. */
    private final List<KeyCombination> atajos = new ArrayList<>();

    /** Atajo de Esc mientras la foto está abierta, o {@code null}. */
    private KeyCombination atajoFoto;

    @FXML private BorderPane raiz;
    @FXML private StackPane visor;
    @FXML private ImageView fotoGrande;
    @FXML private Label fotoPie;
    @FXML private Button cerrarVisor;
    @FXML private VBox panelFicha;
    @FXML private Label cuenta;
    @FXML private Label chipRol;
    @FXML private TextField busqueda;
    @FXML private ComboBox<Orden> orden;
    @FXML private VBox casas;
    @FXML private VBox rolesFiltro;
    @FXML private TableView<PersonajeResumen> tabla;
    @FXML private TableColumn<PersonajeResumen, PersonajeResumen> colPersonaje;
    @FXML private TableColumn<PersonajeResumen, Casa> colCasa;
    @FXML private TableColumn<PersonajeResumen, String> colRol;
    @FXML private TableColumn<PersonajeResumen, PersonajeResumen> colLugar;
    @FXML private TableColumn<PersonajeResumen, PersonajeResumen> colMedios;
    @FXML private Label totalChip;
    @FXML private Label recuento;
    @FXML private Label pagina;
    @FXML private Button anterior;
    @FXML private Button siguiente;
    @FXML private Label estado;
    @FXML private ProgressIndicator progreso;
    @FXML private Label origen;
    @FXML private Label conexion;
    @FXML private Button botonNueva;
    @FXML private Button botonEditar;
    @FXML private Button botonUbicacion;
    @FXML private Button botonFoto;
    @FXML private Button botonVideo;
    @FXML private Button botonCerrarFicha;
    @FXML private Button botonBorrar;
    @FXML private Button botonEditorial;
    @FXML private Button botonInforme;
    @FXML private Button botonCache;
    @FXML private Button botonImportar;
    @FXML private Button botonExportar;
    @FXML private Button idiomaEs;
    @FXML private Button idiomaEu;
    @FXML private Button idiomaEn;

    /**
     * Crea el controlador.
     *
     * @param navegacion cambio de pantallas
     * @param sesion     sesión abierta
     * @param api        cliente de la API
     * @param medios     descarga de retratos
     * @param ficha      controlador de la ficha incluida en el FXML
     */
    public AnuarioControlador(Navegacion navegacion, SesionServicio sesion, ApiCliente api,
                              MediosServicio medios, FichaControlador ficha) {
        this.navegacion = navegacion;
        this.sesion = sesion;
        this.api = api;
        this.medios = medios;
        this.ficha = ficha;
        this.escrituras = new FichaServicio(api);
        this.detalles = new DetalleListadoServicio(api);
    }

    /** Prepara la tabla, los filtros y la primera carga. */
    @FXML
    private void initialize() {
        Sesion abierta = sesion.sesion()
                .orElseThrow(() -> new IllegalStateException("El anuario se abrió sin sesión."));
        cuenta.setText(abierta.correo());
        chipRol.setText(abierta.rol().etiqueta());
        sesionActual = abierta;
        pistaEscribir = new Tooltip(I18n.t("tooltip.escribir"));
        pistaAdmin = new Tooltip(I18n.t("tooltip.admin"));
        pistaFila = new Tooltip(I18n.t("tooltip.fila"));
        marcarConexion(EstadoConexion.CONECTADA);
        marcarIdioma();
        ficha.setAmpliar(this::mostrarFoto);
        visor.widthProperty().addListener((observable, viejo, nuevo) -> ajustarFoto());
        visor.heightProperty().addListener((observable, viejo, nuevo) -> ajustarFoto());

        tabla.setItems(filas);
        tabla.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        tabla.setFixedCellSize(50);
        tabla.setPlaceholder(new Label("No hay fichas con estos filtros."));
        estado.setAccessibleRole(AccessibleRole.TEXT);
        prepararTeclado();
        colPersonaje.setCellValueFactory(fila -> new ReadOnlyObjectWrapper<>(fila.getValue()));
        colPersonaje.setCellFactory(columna -> new CeldaPersonaje(medios, this::detalleDe));
        colCasa.setCellValueFactory(fila -> new ReadOnlyObjectWrapper<>(fila.getValue().casa()));
        colCasa.setCellFactory(columna -> new CeldaCasa());
        colRol.setCellValueFactory(fila -> new ReadOnlyStringWrapper(Formato.oGuion(fila.getValue().rol())));
        colRol.setCellFactory(columna -> new CeldaRol());
        colLugar.setCellValueFactory(fila -> new ReadOnlyObjectWrapper<>(fila.getValue()));
        colLugar.setCellFactory(columna -> new CeldaLugar(this::detalleDe));
        colMedios.setCellValueFactory(fila -> new ReadOnlyObjectWrapper<>(fila.getValue()));
        colMedios.setCellFactory(columna -> new CeldaMedios(this::detalleDe));
        for (TableColumn<PersonajeResumen, ?> columna
                : List.of(colPersonaje, colCasa, colRol, colLugar, colMedios)) {
            columna.setSortable(false);
        }

        orden.getItems().setAll(Orden.values());
        orden.setValue(Orden.NOMBRE);
        orden.valueProperty().addListener((observable, viejo, nuevo) -> {
            if (!ajustando && nuevo != null) {
                aplicarFiltros();
            }
        });

        pintarRoles(List.of());

        espera.setOnFinished(evento -> aplicarFiltros());
        busqueda.textProperty().addListener((observable, viejo, nuevo) -> espera.playFromStart());

        tabla.getSelectionModel().selectedItemProperty().addListener((observable, viejo, nuevo) -> {
            abrirFicha(nuevo);
            actualizarAcciones();
        });
        actualizarAcciones();

        cargarCasas();
        cargarPagina(1);
    }

    // --- Foto del retrato ----------------------------------------------------

    /**
     * Enseña el retrato a pantalla completa sobre la ventana.
     *
     * @param foto retrato con el nombre y la casa del personaje
     */
    void mostrarFoto(FichaControlador.Foto foto) {
        if (foto == null || foto.imagen() == null) {
            return;
        }
        fotoGrande.setImage(foto.imagen());
        fotoPie.setText(foto.casa() == null || foto.casa().isBlank()
                ? foto.nombre() : foto.nombre() + " · " + foto.casa());
        ajustarFoto();
        visor.setVisible(true);
        visor.setManaged(true);
        visor.setOpacity(0);
        FadeTransition fundido = new FadeTransition(Duration.millis(120), visor);
        fundido.setToValue(1);
        fundido.play();
        if (escena != null && atajoFoto == null) {
            atajoFoto = new KeyCodeCombination(KeyCode.ESCAPE);
            escena.getAccelerators().put(atajoFoto, this::cerrarFoto);
        }
        cerrarVisor.requestFocus();
    }

    /** Cierra la foto y devuelve el foco al retrato. */
    @FXML
    private void cerrarFoto() {
        if (!visor.isVisible()) {
            return;
        }
        FadeTransition fundido = new FadeTransition(Duration.millis(120), visor);
        fundido.setToValue(0);
        fundido.setOnFinished(evento -> {
            visor.setVisible(false);
            visor.setManaged(false);
            fotoGrande.setImage(null);
        });
        fundido.play();
        if (escena != null && atajoFoto != null) {
            escena.getAccelerators().remove(atajoFoto);
            atajoFoto = null;
        }
        ficha.enfocarRetrato();
    }

    /** Encaja la foto en el 80 % de la ventana sin recortarla. */
    private void ajustarFoto() {
        if (!visor.isVisible()) {
            return;
        }
        double ancho = visor.getWidth() > 0 ? visor.getWidth() : raiz.getWidth();
        double alto = visor.getHeight() > 0 ? visor.getHeight() : raiz.getHeight();
        fotoGrande.setFitWidth(Math.max(160, ancho * 0.8));
        fotoGrande.setFitHeight(Math.max(160, alto * 0.78));
    }

    // --- Accesibilidad ------------------------------------------------------

    /**
     * Instala los atajos del contrato y la navegación por teclado.
     *
     * <p>Ctrl+B lleva el foco a la búsqueda, Ctrl+N abre el alta y F5 recarga
     * el listado. Los atajos viven en la escena, que se reutiliza entre
     * pantallas: al cerrar esta vista se retiran para no duplicarlos.</p>
     */
    private void prepararTeclado() {
        raiz.sceneProperty().addListener((observable, vieja, nueva) -> {
            if (nueva != null) {
                instalarAtajos(nueva);
            }
        });
        if (raiz.getScene() != null) {
            instalarAtajos(raiz.getScene());
        }
        tabla.setOnKeyPressed(evento -> {
            if (evento.getCode() == KeyCode.ENTER && !sinSeleccion()) {
                if (puedeEscribir()) {
                    editarFicha();
                } else {
                    abrirFicha(tabla.getSelectionModel().getSelectedItem());
                }
            }
        });
    }

    /**
     * Registra los atajos en la escena de la pantalla.
     *
     * @param nueva escena que acaba de montar la vista
     */
    private void instalarAtajos(Scene nueva) {
        if (escena == nueva) {
            return;
        }
        retirarAtajos();
        escena = nueva;
        atajos.add(new KeyCodeCombination(KeyCode.B, KeyCombination.CONTROL_DOWN));
        atajos.add(new KeyCodeCombination(KeyCode.N, KeyCombination.CONTROL_DOWN));
        atajos.add(new KeyCodeCombination(KeyCode.F5));
        atajos.add(new KeyCodeCombination(KeyCode.F1));
        nueva.getAccelerators().put(atajos.get(0), () -> {
            busqueda.requestFocus();
            busqueda.selectAll();
        });
        nueva.getAccelerators().put(atajos.get(1), this::nuevaFicha);
        nueva.getAccelerators().put(atajos.get(2), this::actualizar);
        nueva.getAccelerators().put(atajos.get(3), this::abrirAyuda);
    }

    /** Quita los atajos de la escena antes de cambiar de pantalla. */
    private void retirarAtajos() {
        if (escena != null) {
            if (atajoFoto != null) {
                escena.getAccelerators().remove(atajoFoto);
                atajoFoto = null;
            }
            atajos.forEach(atajo -> escena.getAccelerators().remove(atajo));
        }
        atajos.clear();
        escena = null;
    }

    // --- Acciones -----------------------------------------------------------

    /** Busca con los filtros actuales y vuelve a la primera página. */
    @FXML
    private void aplicarFiltros() {
        espera.stop();
        filtro = new FiltroPersonajes(busqueda.getText(), casaSeleccionada(), textoRol(),
                orden.getValue(), 1, filtro.tamano());
        cargarPagina(1);
    }

    /** Vuelve a la página anterior. */
    @FXML
    private void paginaAnterior() {
        if (filtro.pagina() > 1) {
            cargarPagina(filtro.pagina() - 1);
        }
    }

    /** Avanza a la página siguiente. */
    @FXML
    private void paginaSiguiente() {
        cargarPagina(filtro.pagina() + 1);
    }

    /** Recarga la página actual y los recuentos. */
    @FXML
    private void actualizar() {
        cargarCasas();
        cargarPagina(filtro.pagina());
    }

    /** Deja los filtros como al entrar. */
    @FXML
    private void limpiarFiltros() {
        ajustando = true;
        busqueda.clear();
        rolElegido = null;
        orden.setValue(Orden.NOMBRE);
        ajustando = false;
        pintarRoles(List.of());
        grupoCasas.getToggles().stream()
                .filter(ToggleButton.class::isInstance)
                .map(ToggleButton.class::cast)
                .filter(boton -> boton.getUserData() == null)
                .findFirst()
                .ifPresent(boton -> boton.setSelected(true));
        aplicarFiltros();
    }

    /** Cierra la sesión y vuelve al acceso. */
    @FXML
    private void cerrarSesion() {
        navegacion.salir();
    }

    // --- Escrituras ---------------------------------------------------------

    /** Abre el formulario de alta. */
    @FXML
    private void nuevaFicha() {
        if (!puedeEscribir()) {
            return;
        }
        EditorFichaControlador editor = new EditorFichaControlador(escrituras, null);
        Dialogos.abrir("editor_ficha.fxml", editor, "Nueva ficha", 720, 740, ventana());
        if (editor.resultado() != null) {
            Personaje creada = editor.resultado();
            avisar(I18n.t("aviso.fichaCreada", creada.nombre()));
            seleccionarTrasCargar = creada.id();
            refrescar();
        }
    }

    /** Edita la ficha elegida con el mismo formulario del alta. */
    @FXML
    private void editarFicha() {
        if (!puedeEscribir() || sinSeleccion()) {
            return;
        }
        cargarParaEditar(personaje -> {
            EditorFichaControlador editor = new EditorFichaControlador(escrituras, personaje);
            Dialogos.abrir("editor_ficha.fxml", editor, "Editar ficha", 720, 740, ventana());
            Personaje guardada = editor.resultado();
            if (guardada != null) {
                ficha.mostrar(guardada);
                avisar(I18n.t("aviso.fichaGuardada", guardada.nombre()));
                seleccionarTrasCargar = guardada.id();
                refrescar();
            }
        });
    }

    /** Cambia el lugar muggle de la ficha elegida. */
    @FXML
    private void editarUbicacion() {
        if (!puedeEscribir() || sinSeleccion()) {
            return;
        }
        cargarParaEditar(personaje -> {
            UbicacionControlador dialogo = new UbicacionControlador(escrituras, personaje);
            Dialogos.abrir("ubicacion.fxml", dialogo, "Ubicación de " + personaje.nombre(), 480, 330, ventana());
            if (dialogo.resultado() != null) {
                ficha.mostrar(dialogo.resultado());
                avisar(I18n.t("aviso.ubicacionGuardada"));
                seleccionarTrasCargar = personaje.id();
                refrescar();
            }
        });
    }

    /** Sube el autorretrato de la ficha elegida. */
    @FXML
    private void subirFoto() {
        abrirMedios("foto");
    }

    /** Abre el vídeo de presentación de la ficha elegida. */
    @FXML
    private void abrirVideo() {
        abrirMedios("video");
    }

    /**
     * Sube el autorretrato o el vídeo de la ficha elegida.
     *
     * @param foco sección que recibe el foco al abrir el diálogo
     */
    private void abrirMedios(String foco) {
        if (!puedeEscribir() || sinSeleccion()) {
            return;
        }
        cargarParaEditar(personaje -> {
            MediosControlador dialogo = new MediosControlador(escrituras, medios, personaje, foco);
            Dialogos.abrir("medios.fxml", dialogo, "Medios de " + personaje.nombre(), 680, 470, ventana());
            if (dialogo.huboCambios()) {
                ficha.mostrar(dialogo.resultado());
                avisar(I18n.t("aviso.mediosActualizados"));
                seleccionarTrasCargar = personaje.id();
                refrescar();
            }
        });
    }

    /** Limpia la selección y vuelve al estado vacío de la ficha. */
    @FXML
    private void cerrarFicha() {
        tabla.getSelectionModel().clearSelection();
        ficha.limpiar();
        actualizarAcciones();
    }

    /**
     * Enseña u oculta el panel del expediente.
     *
     * @param abierto {@code true} para mostrar la ficha abierta
     */
    private void mostrarPanelFicha(boolean abierto) {
        panelFicha.setVisible(abierto);
        panelFicha.setManaged(abierto);
    }

    /** Abre los ajustes del servidor. */
    @FXML
    private void abrirAjustes() {
        AjustesControlador ajustes = new AjustesControlador(api, sesion);
        Dialogos.abrir("ajustes.fxml", ajustes, I18n.t("ajustes.titulo"), 560, 620, ventana());
        if (ajustes.huboCambio()) {
            avisar(I18n.t("aviso.direccionGuardada"));
        }
    }

    /** Cambia la interfaz al castellano. */
    @FXML
    private void idiomaCastellano() {
        navegacion.cambiarIdioma(Idioma.ES);
    }

    /** Cambia la interfaz al euskera. */
    @FXML
    private void idiomaEuskera() {
        navegacion.cambiarIdioma(Idioma.EU);
    }

    /** Cambia la interfaz al inglés. */
    @FXML
    private void idiomaIngles() {
        navegacion.cambiarIdioma(Idioma.EN);
    }

    /** Marca en la barra el idioma activo. */
    private void marcarIdioma() {
        PseudoClass activo = PseudoClass.getPseudoClass("activo");
        Map<Idioma, Button> botones = new LinkedHashMap<>();
        botones.put(Idioma.ES, idiomaEs);
        botones.put(Idioma.EU, idiomaEu);
        botones.put(Idioma.EN, idiomaEn);
        botones.forEach((idioma, boton) -> {
            if (boton != null) {
                boton.pseudoClassStateChanged(activo, idioma == I18n.idioma());
            }
        });
    }

    /**
     * Filtro vigente, para reconstruir la pantalla al cambiar de idioma.
     *
     * @return último filtro aplicado
     */
    public FiltroPersonajes filtroActual() {
        return filtro;
    }

    /**
     * Reaplica en la pantalla nueva el filtro que había antes de cambiar de idioma.
     *
     * @param anterior filtro vigente en la vista anterior
     */
    public void restaurarFiltros(FiltroPersonajes anterior) {
        if (anterior == null) {
            return;
        }
        busqueda.setText(anterior.q() == null ? "" : anterior.q());
        rolElegido = anterior.rol();
        if (anterior.orden() != null) {
            orden.setValue(anterior.orden());
        }
        filtro = anterior;
        cargarCasas();
        cargarPagina(anterior.pagina());
    }

    /** Abre la ayuda de teclado y accesibilidad. */
    @FXML
    private void abrirAyuda() {
        Dialogos.abrir("ayuda.fxml", new AyudaControlador(), I18n.t("barra.ayuda"), 560, 520, ventana());
    }

    /** Borra la ficha elegida, después de confirmarlo. */
    @FXML
    private void borrarFicha() {
        PersonajeResumen fila = tabla.getSelectionModel().getSelectedItem();
        if (!esAdmin() || fila == null) {
            return;
        }
        Alert alerta = new Alert(Alert.AlertType.CONFIRMATION);
        alerta.setTitle(I18n.t("borrado.titulo"));
        alerta.setHeaderText(I18n.t("borrado.pregunta", fila.nombre()));
        alerta.setContentText(I18n.t("borrado.nota"));
        ButtonType borrar = new ButtonType(I18n.t("borrado.accion"), ButtonBar.ButtonData.OK_DONE);
        alerta.getButtonTypes().setAll(ButtonType.CANCEL, borrar);
        estilizar(alerta);
        Button cancelar = (Button) alerta.getDialogPane().lookupButton(ButtonType.CANCEL);
        if (cancelar != null) {
            cancelar.setText(I18n.t("comun.cancelar"));
        }
        if (alerta.showAndWait().orElse(ButtonType.CANCEL) != borrar) {
            return;
        }
        Task<Void> tarea = new Task<>() {
            @Override
            protected Void call() throws Exception {
                escrituras.eliminar(fila.id());
                return null;
            }
        };
        tarea.setOnSucceeded(evento -> {
            ficha.limpiar();
            avisar(I18n.t("aviso.fichaBorrada", fila.nombre()));
            refrescar();
        });
        tarea.setOnFailed(evento -> mostrarFallo(tarea.getException()));
        lanzar(tarea, "borrar-ficha");
    }

    /** Abre el editor del bloque editorial que vive en BaseX. */
    @FXML
    private void abrirEditorial() {
        if (!esAdmin() || sinSeleccion()) {
            return;
        }
        cargarParaEditar(personaje -> {
            EditorialControlador dialogo = new EditorialControlador(new EditorialServicio(api), personaje);
            Dialogos.abrir("editorial.fxml", dialogo, "Editorial de " + personaje.nombre(), 720, 640, ventana());
            if (dialogo.resultado() != null) {
                ficha.mostrar(dialogo.resultado());
                avisar(I18n.t("aviso.editorialGuardado"));
                seleccionarTrasCargar = personaje.id();
                refrescar();
            }
        });
    }

    /** Genera el informe PDF con los recuentos del servidor. */
    @FXML
    private void generarInforme() {
        InformeControlador dialogo = new InformeControlador(api, escrituras, filtro);
        Dialogos.abrir("informe.fxml", dialogo, "Informes del anuario", 640, 660, ventana());
    }

    /** Abre la caché {@code .anu} con su estado y la copia local. */
    @FXML
    private void abrirCache() {
        CacheControlador dialogo = new CacheControlador(new CacheServicio(api), api.origen());
        Dialogos.abrir("cache.fxml", dialogo, "Caché del anuario", 680, 600, ventana());
    }

    /** Abre la importación de PotterDB con sus candidatos. */
    @FXML
    private void importarDesdePotterdb() {
        if (!esAdmin()) {
            return;
        }
        ImportarControlador dialogo = new ImportarControlador(escrituras);
        Dialogos.abrir("importar.fxml", dialogo, "Importar de PotterDB", 640, 560, ventana());
        if (dialogo.huboCambios()) {
            avisar(I18n.t("aviso.importacionTerminada"));
            alertar(Alert.AlertType.INFORMATION, I18n.t("aviso.importacionTitulo"), dialogo.resumen());
            refrescar();
        }
    }

    /** Guarda el listado filtrado en un CSV. */
    @FXML
    private void exportarCsv() {
        if (!puedeEscribir()) {
            return;
        }
        FileChooser selector = new FileChooser();
        selector.setTitle("Guardar el catálogo en CSV");
        selector.setInitialFileName("anuario.csv");
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("Archivo CSV", "*.csv"));
        File destino = selector.showSaveDialog(ventana());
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
        tarea.setOnFailed(evento -> {
            progreso.setVisible(false);
            mostrarFallo(tarea.getException());
        });
        progreso.setVisible(true);
        tarea.setOnSucceeded(evento -> {
            progreso.setVisible(false);
            avisar(I18n.t("aviso.catalogoExportado", destino.getName()));
        });
        lanzar(tarea, "exportar-csv");
    }

    // --- Apoyo de las escrituras ---------------------------------------------

    /**
     * Ejecuta una acción con la ficha completa de la fila elegida.
     *
     * <p>El listado solo trae el resumen; el formulario necesita la ficha
     * entera —varita, ubicación y medios—, así que se pide al servidor.</p>
     *
     * @param accion qué hacer con la ficha descargada
     */
    private void cargarParaEditar(Consumer<Personaje> accion) {
        PersonajeResumen fila = tabla.getSelectionModel().getSelectedItem();
        if (fila == null) {
            return;
        }
        Task<Personaje> tarea = new Task<>() {
            @Override
            protected Personaje call() throws Exception {
                return api.personaje(fila.id());
            }
        };
        tarea.setOnSucceeded(evento -> accion.accept(tarea.getValue()));
        tarea.setOnFailed(evento -> mostrarFallo(tarea.getException()));
        lanzar(tarea, "ficha-edicion");
    }

    /** Recarga los recuentos y la página actual. */
    private void refrescar() {
        detalles.limpiar();
        cargarCasas();
        cargarPagina(filtro.pagina());
    }

    /**
     * Deja un mensaje de éxito en el pie, que sobrevive a la recarga.
     *
     * @param texto mensaje para el usuario
     */
    private void avisar(String texto) {
        avisoPendiente = texto;
        anunciar(texto);
        estado.getStyleClass().remove("pie__estado--mal");
    }

    /**
     * Escribe el pie y lo anuncia como región en vivo.
     *
     * @param texto mensaje para el usuario
     */
    private void anunciar(String texto) {
        String limpio = texto == null || texto.isBlank() ? "Estado del anuario" : texto;
        estado.setText(texto == null ? "" : texto);
        estado.setAccessibleText(limpio);
        estado.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /** Activa los botones según el rol y la selección. */
    private void actualizarAcciones() {
        if (sesionActual == null) {
            return;
        }
        boolean escribir = sesionActual.puedeEscribir();
        boolean admin = sesionActual.esAdmin();
        boolean hayFila = tabla.getSelectionModel().getSelectedItem() != null;
        botonNueva.setDisable(!escribir);
        botonEditar.setDisable(!escribir || !hayFila);
        botonUbicacion.setDisable(!escribir || !hayFila);
        botonFoto.setDisable(!escribir || !hayFila);
        botonVideo.setDisable(!escribir || !hayFila);
        botonCerrarFicha.setDisable(!hayFila);
        botonBorrar.setDisable(!admin || !hayFila);
        botonEditorial.setDisable(!admin || !hayFila);
        botonImportar.setDisable(!admin);
        botonImportar.setVisible(admin);
        botonImportar.setManaged(admin);
        botonCache.setVisible(admin);
        botonCache.setManaged(admin);
        botonExportar.setDisable(!escribir);
        botonNueva.setTooltip(escribir ? null : pistaEscribir);
        botonEditar.setTooltip(!escribir ? pistaEscribir : (hayFila ? null : pistaFila));
        botonUbicacion.setTooltip(!escribir ? pistaEscribir : (hayFila ? null : pistaFila));
        botonFoto.setTooltip(!escribir ? pistaEscribir : (hayFila ? null : pistaFila));
        botonVideo.setTooltip(!escribir ? pistaEscribir : (hayFila ? null : pistaFila));
        botonBorrar.setTooltip(!admin ? pistaAdmin : (hayFila ? null : pistaFila));
        botonEditorial.setTooltip(!admin ? pistaAdmin : (hayFila ? null : pistaFila));
        botonExportar.setTooltip(escribir ? null : pistaEscribir);
    }

    /**
     * Indica si el rol puede crear y editar.
     *
     * @return {@code true} para auror y administración
     */
    private boolean puedeEscribir() {
        return sesionActual != null && sesionActual.puedeEscribir();
    }

    /**
     * Indica si el rol puede borrar e importar.
     *
     * @return {@code true} solo para administración
     */
    private boolean esAdmin() {
        return sesionActual != null && sesionActual.esAdmin();
    }

    /**
     * Indica si no hay fila elegida.
     *
     * @return {@code true} si la tabla está sin selección
     */
    private boolean sinSeleccion() {
        return tabla.getSelectionModel().getSelectedItem() == null;
    }

    /**
     * Ventana de la vista, para abrir diálogos modales.
     *
     * @return ventana principal, o {@code null} si aún no está montada
     */
    private Window ventana() {
        return tabla.getScene() == null ? null : tabla.getScene().getWindow();
    }

    /**
     * Aplica la hoja de estilo a un diálogo del sistema.
     *
     * @param alerta diálogo que se va a mostrar
     */
    private void estilizar(Alert alerta) {
        var hoja = AnuarioControlador.class.getResource("/com/codeforge/anuario/estilos/anuario.css");
        if (hoja != null) {
            alerta.getDialogPane().getStylesheets().add(hoja.toExternalForm());
        }
        alerta.getDialogPane().getStyleClass().add("dialogo");
    }

    // --- Carga --------------------------------------------------------------

    /** Pide los recuentos por casa y pinta los filtros. */
    private void cargarCasas() {
        Task<CasasRespuesta> tarea = new Task<>() {
            @Override
            protected CasasRespuesta call() throws Exception {
                return api.casas();
            }
        };
        tarea.setOnSucceeded(evento -> pintarCasas(tarea.getValue()));
        tarea.setOnFailed(evento -> REGISTRO.log(System.Logger.Level.WARNING,
                "No se pudieron leer los recuentos por casa", tarea.getException()));
        lanzar(tarea, "casas");
    }

    /**
     * Pide una página del listado.
     *
     * @param numero página solicitada
     */
    private void cargarPagina(int numero) {
        FiltroPersonajes pedido = filtro.enPagina(Math.max(1, numero));
        int marca = ++marcaListado;
        marcarCargando(true);
        Task<PaginaPersonajes> tarea = new Task<>() {
            @Override
            protected PaginaPersonajes call() throws Exception {
                return api.listar(pedido);
            }
        };
        tarea.setOnSucceeded(evento -> {
            if (marca != marcaListado) {
                return;
            }
            marcarCargando(false);
            aplicarPagina(pedido, tarea.getValue());
        });
        tarea.setOnFailed(evento -> {
            if (marca != marcaListado) {
                return;
            }
            marcarCargando(false);
            mostrarFallo(tarea.getException());
        });
        lanzar(tarea, "listado");
    }

    /**
     * Pinta la página recibida.
     *
     * @param pedido filtro que se pidió
     * @param datos  página devuelta
     */
    private void aplicarPagina(FiltroPersonajes pedido, PaginaPersonajes datos) {
        filtro = pedido;
        filas.setAll(datos.elementos());
        detallePagina = Map.of();
        totalChip.setText(String.valueOf(datos.total()));
        recuento.setText(recuentoPagina(datos));
        pagina.setText(datos.pagina() + " / " + Math.max(1, datos.paginas()));
        anterior.setDisable(!datos.hayAnterior());
        siguiente.setDisable(!datos.haySiguiente());
        anunciar(avisoPendiente == null ? "" : avisoPendiente);
        avisoPendiente = null;
        estado.getStyleClass().remove("pie__estado--mal");
        sugerirRoles(datos.elementos());
        pintarRoles(datos.elementos());
        hidratar(datos.elementos());
        if (filas.isEmpty()) {
            ficha.limpiar();
        } else {
            int indice = -1;
            if (seleccionarTrasCargar != null) {
                for (int posicion = 0; posicion < filas.size(); posicion++) {
                    if (filas.get(posicion).id().equals(seleccionarTrasCargar)) {
                        indice = posicion;
                        break;
                    }
                }
            }
            seleccionarTrasCargar = null;
            if (indice >= 0) {
                tabla.getSelectionModel().select(indice);
            } else if (tabla.getSelectionModel().getSelectedIndex() < 0) {
                tabla.getSelectionModel().selectFirst();
            }
        }
    }

    /**
     * Abre la ficha de la fila elegida.
     *
     * @param resumen fila seleccionada, puede ser nula
     */
    private void abrirFicha(PersonajeResumen resumen) {
        if (resumen == null) {
            mostrarPanelFicha(false);
            ficha.limpiar();
            return;
        }
        mostrarPanelFicha(true);
        int marca = ++marcaFicha;
        ficha.mostrarCargando(resumen.nombre());
        Task<Personaje> tarea = new Task<>() {
            @Override
            protected Personaje call() throws Exception {
                return api.personaje(resumen.id());
            }
        };
        tarea.setOnSucceeded(evento -> {
            if (marca == marcaFicha) {
                ficha.mostrar(tarea.getValue());
            }
        });
        tarea.setOnFailed(evento -> {
            if (marca == marcaFicha) {
                ficha.mostrarError(mensaje(tarea.getException()));
            }
        });
        lanzar(tarea, "ficha");
    }

    // --- Pintura auxiliar ----------------------------------------------------

    /**
     * Añade a las sugerencias los roles de la página.
     *
     * @param elementos filas recibidas
     */
    private void sugerirRoles(List<PersonajeResumen> elementos) {
        List<String> vistos = elementos.stream()
                .map(PersonajeResumen::rol)
                .filter(rol -> rol != null && !rol.isBlank())
                .distinct()
                .sorted()
                .collect(Collectors.toList());
        List<String> nuevos = vistos.stream().filter(visto -> !roles.contains(visto)).toList();
        if (!nuevos.isEmpty()) {
            roles.addAll(nuevos);
            FXCollections.sort(roles);
        }
    }

    /**
     * Pinta los botones de casa con sus recuentos.
     *
     * @param respuesta recuentos del servidor
     */
    private void pintarCasas(CasasRespuesta respuesta) {
        casas.getChildren().clear();
        grupoCasas.getToggles().clear();
        int total = respuesta.casas().stream().mapToInt(CasasRespuesta.TotalCasa::total).sum();
        casas.getChildren().add(botonCasa(null, I18n.t("lateral.todas"), total));
        for (Casa casa : Casa.values()) {
            casas.getChildren().add(botonCasa(casa, casa.etiqueta(), respuesta.totalDe(casa)));
        }
    }

    /**
     * Crea un filtro de casa.
     *
     * @param casa  casa, o {@code null} para todas
     * @param texto etiqueta
     * @param total fichas de esa casa
     * @return botón listo para el filtro
     */
    private ToggleButton botonCasa(Casa casa, String texto, int total) {
        ToggleButton boton = new ToggleButton();
        boton.getStyleClass().add("filtro");
        boton.setUserData(casa);
        boton.setToggleGroup(grupoCasas);
        boton.setAccessibleRole(AccessibleRole.TOGGLE_BUTTON);
        boton.setAccessibleText(texto + ", " + total + " fichas");
        boton.setAccessibleHelp("Filtra el listado por esta casa; el nombre va escrito en el botón.");
        boton.setSelected(casa == filtro.casa());
        boton.setMaxWidth(Double.MAX_VALUE);
        boton.setAlignment(Pos.CENTER_LEFT);

        Circle punto = new Circle(4.5, colorCasa(casa));
        punto.getStyleClass().add("punto");
        Label nombre = new Label(texto);
        nombre.getStyleClass().add("filtro__nombre");
        Region hueco = new Region();
        HBox.setHgrow(hueco, javafx.scene.layout.Priority.ALWAYS);
        Label cuenta = new Label(String.valueOf(total));
        cuenta.getStyleClass().add("filtro__n");
        HBox contenido = new HBox(10, punto, nombre, hueco, cuenta);
        contenido.setAlignment(Pos.CENTER_LEFT);
        boton.setGraphic(contenido);
        boton.setOnAction(evento -> {
            if (!boton.isSelected()) {
                boton.setSelected(true);
                return;
            }
            aplicarFiltros();
        });
        return boton;
    }

    /**
     * Color de la casa para los puntos de los filtros.
     *
     * @param casa casa, o {@code null} para todas
     * @return color de la paleta
     */
    private static Color colorCasa(Casa casa) {
        if (casa == null) {
            return Color.web("#B8874A");
        }
        return switch (casa) {
            case GRYFFINDOR -> Color.web("#7A2E33");
            case SLYTHERIN -> Color.web("#2E5247");
            case RAVENCLAW -> Color.web("#2C3E63");
            case HUFFLEPUFF -> Color.web("#C9A227");
            default -> Color.web("#3B4046");
        };
    }

    /**
     * Pinta los roles del lateral como selección única.
     *
     * @param elementos filas de la página, para descubrir roles nuevos
     */
    private void pintarRoles(List<PersonajeResumen> elementos) {
        if (!elementos.isEmpty()) {
            sugerirRoles(elementos);
        }
        rolesFiltro.getChildren().clear();
        rolesFiltro.getChildren().add(marcaRol(I18n.t("lateral.todos"), null));
        for (String nombre : roles) {
            rolesFiltro.getChildren().add(marcaRol(nombre, nombre));
        }
    }

    /**
     * Crea una marca de rol que se comporta como selección única.
     *
     * @param texto etiqueta visible
     * @param valor rol que filtra, o {@code null} para todos
     * @return casilla lista para el lateral
     */
    private CheckBox marcaRol(String texto, String valor) {
        CheckBox marca = new CheckBox(texto);
        marca.getStyleClass().add("check-rol");
        marca.setSelected(Objects.equals(rolElegido, valor));
        marca.setAccessibleText("Filtrar por rol " + texto);
        marca.setAccessibleHelp("Un solo rol a la vez; vuelve a pulsar para dejar todos.");
        marca.setOnAction(evento -> {
            if (!marca.isSelected()) {
                marca.setSelected(true);
                return;
            }
            rolElegido = valor;
            for (var nodo : rolesFiltro.getChildren()) {
                if (nodo instanceof CheckBox otra && otra != marca) {
                    otra.setSelected(false);
                }
            }
            aplicarFiltros();
        });
        return marca;
    }

    /**
     * Texto del pie del listado.
     *
     * @param datos página recibida
     * @return recuento y hora del último cambio
     */
    private static String recuentoPagina(PaginaPersonajes datos) {
        String base = I18n.t("listado.recuento", datos.elementos().size(), datos.total());
        return datos.elementos().stream()
                .map(PersonajeResumen::actualizadoEn)
                .filter(Objects::nonNull)
                .max(java.util.Comparator.naturalOrder())
                .map(instante -> I18n.t("listado.actualizado", base, Formato.hora(instante)))
                .orElse(base);
    }

    /**
     * Completa la página con el detalle de cada fila.
     *
     * @param elementos filas visibles
     */
    private void hidratar(List<PersonajeResumen> elementos) {
        if (elementos.isEmpty()) {
            return;
        }
        int marca = ++marcaDetalle;
        Task<Map<UUID, Personaje>> tarea = new Task<>() {
            @Override
            protected Map<UUID, Personaje> call() {
                return detalles.cargar(elementos);
            }
        };
        tarea.setOnSucceeded(evento -> {
            if (marca == marcaDetalle) {
                detallePagina = tarea.getValue();
                tabla.refresh();
            }
        });
        tarea.setOnFailed(evento -> REGISTRO.log(System.Logger.Level.WARNING,
                "No se pudo completar el detalle del listado", tarea.getException()));
        lanzar(tarea, "detalle-listado");
    }

    /**
     * Detalle ya descargado de una fila.
     *
     * @param fila fila del listado
     * @return ficha completa, o {@code null} si aún no está
     */
    private Personaje detalleDe(PersonajeResumen fila) {
        return detallePagina.get(fila.id());
    }

    /**
     * Casa del filtro activo.
     *
     * @return casa seleccionada, o {@code null} para todas
     */
    private Casa casaSeleccionada() {
        return grupoCasas.getSelectedToggle() == null
                ? null
                : (Casa) grupoCasas.getSelectedToggle().getUserData();
    }

    /**
     * Texto del rol escrito o elegido.
     *
     * @return rol sin espacios sobrantes, o {@code null}
     */
    private String textoRol() {
        return rolElegido;
    }

    /**
     * Pinta el semáforo del pie y su texto: el punto y la frase cambian juntos.
     *
     * @param estado estado que se quiere mostrar
     */
    private void marcarConexion(EstadoConexion estado) {
        conexion.getStyleClass().removeIf(clase -> clase.startsWith("conexion--"));
        conexion.getStyleClass().add(estado.clase());
        conexion.setAccessibleText(estado.texto());
        origen.setText(estado.texto() + " · " + api.origen());
    }

    /**
     * Activa o desactiva el estado de carga.
     *
     * @param cargando estado deseado
     */
    private void marcarCargando(boolean cargando) {
        marcarConexion(cargando ? EstadoConexion.CONECTANDO : EstadoConexion.CONECTADA);
        progreso.setVisible(cargando);
        anunciar(cargando ? "Cargando el anuario…" : "");
        if (cargando) {
            estado.getStyleClass().remove("pie__estado--mal");
        }
    }

    /**
     * Muestra el motivo de un fallo en el pie.
     *
     * @param causa excepción recibida
     */
    private void mostrarFallo(Throwable causa) {
        // Si el servidor contestó, la conexión está bien: el fallo es del dato.
        marcarConexion(causa instanceof ExcepcionConexion
                ? EstadoConexion.SIN_CONEXION
                : EstadoConexion.CONECTADA);
        if (!estado.getStyleClass().contains("pie__estado--mal")) {
            estado.getStyleClass().add("pie__estado--mal");
        }
        String texto = mensaje(causa);
        anunciar(texto);
        ficha.limpiar();
        alertar(Alert.AlertType.ERROR, I18n.t("error.titulo"), texto);
    }

    /**
     * Enseña un aviso en una ventana, además del pie.
     *
     * @param tipo   información o error
     * @param titulo cabecera de la ventana
     * @param texto  detalle del aviso
     */
    private void alertar(Alert.AlertType tipo, String titulo, String texto) {
        Alert alerta = new Alert(tipo);
        alerta.setTitle(titulo);
        alerta.setHeaderText(titulo);
        alerta.setContentText(texto == null || texto.isBlank() ? titulo : texto);
        alerta.getDialogPane().setMinWidth(520);
        estilizar(alerta);
        alerta.showAndWait();
    }

    /**
     * Traduce un fallo a texto para el pie.
     *
     * @param causa excepción recibida
     * @return mensaje legible
     */
    private String mensaje(Throwable causa) {
        avisoPendiente = null;
        if (causa instanceof ErrorApi error) {
            String traza = error.trazaId() == null ? "" : " · traza " + error.trazaId();
            return error.getMessage() + " (" + error.codigo() + ")" + traza;
        }
        if (causa instanceof ExcepcionConexion) {
            return "Sin conexión con " + api.origen() + ". Comprueba que la API esté en marcha.";
        }
        REGISTRO.log(System.Logger.Level.ERROR, "Fallo inesperado en el anuario", causa);
        return "Algo falló al cargar el anuario. Vuelve a intentarlo.";
    }

    /**
     * Arranca una tarea en un hilo daemon.
     *
     * @param tarea tarea a ejecutar
     * @param nombre nombre del hilo
     */
    private static void lanzar(Task<?> tarea, String nombre) {
        Thread hilo = new Thread(tarea, "anuario-" + nombre);
        hilo.setDaemon(true);
        hilo.start();
    }

    /** Para el vídeo y retira los atajos al salir de la pantalla. */
    @Override
    public void close() {
        retirarAtajos();
        detalles.close();
        ficha.close();
    }

    /**
     * Celda del personaje: medallón con retrato, nombre y alias.
     *
     * <p>El medallón pinta la miniatura cuando hay foto y deja las iniciales de
     * respaldo cuando no la hay o falla la descarga. La referencia
     * se guarda por celda porque JavaFX recicla las filas al desplazar: una
     * imagen que llega tarde solo se pinta si sigue siendo la de esta fila.</p>
     */
    private static final class CeldaPersonaje extends TableCell<PersonajeResumen, PersonajeResumen> {

        /** Lado del medallón, en píxeles. */
        private static final double LADO = 34;

        private final MediosServicio medios;
        private final Function<PersonajeResumen, Personaje> detalle;
        private final HBox caja = new HBox(12);
        private final StackPane medallon = new StackPane();
        private final ImageView foto = new ImageView();
        private final Label iniciales = new Label();
        private final Label nombre = new Label();
        private final Label alias = new Label();

        /** Retrato de la fila pintada, para descartar imágenes que llegan tarde. */
        private String referencia;

        /**
         * Monta la celda.
         *
         * @param medios  descarga y caché de retratos
         * @param detalle ficha completa de la fila, para la foto subida
         */
        private CeldaPersonaje(MediosServicio medios, Function<PersonajeResumen, Personaje> detalle) {
            this.medios = medios;
            this.detalle = detalle;
            medallon.getStyleClass().add("medallon");
            iniciales.getStyleClass().add("medallon__iniciales");
            foto.setFitWidth(LADO);
            foto.setFitHeight(LADO);
            foto.setSmooth(true);
            foto.setVisible(false);
            foto.setMouseTransparent(true);
            Rectangle recorte = new Rectangle(LADO, LADO);
            recorte.setArcWidth(8);
            recorte.setArcHeight(8);
            foto.setClip(recorte);
            medallon.getChildren().addAll(foto, iniciales);
            nombre.getStyleClass().add("celda__nombre");
            alias.getStyleClass().add("celda__alias");
            VBox textos = new VBox(1, nombre, alias);
            textos.setAlignment(Pos.CENTER_LEFT);
            caja.setAlignment(Pos.CENTER_LEFT);
            caja.getChildren().addAll(medallon, textos);
        }

        @Override
        protected void updateItem(PersonajeResumen fila, boolean vacia) {
            super.updateItem(fila, vacia);
            referencia = vacia || fila == null ? null : fotoDe(fila);
            foto.setImage(null);
            foto.setVisible(false);
            iniciales.setVisible(true);
            if (vacia || fila == null) {
                setGraphic(null);
                return;
            }
            nombre.setText(fila.nombre());
            setAccessibleText(fila.nombre());
            String textoAlias = fila.aliasComoTexto();
            alias.setText(textoAlias.isBlank() ? "—" : textoAlias);
            iniciales.setText(Formato.iniciales(fila.nombre()));
            medallon.getStyleClass().removeIf(estilo -> estilo.startsWith("casa--"));
            medallon.getStyleClass().add("casa--" + fila.casa().clave());
            pedirRetrato();
            setGraphic(caja);
        }

        /**
         * Foto que enseña el medallón.
         *
         * <p>El resumen no trae el autorretrato, así que manda la ficha
         * completa: lo subido a mano gana al retrato de la importación. Hasta
         * que el detalle llega se tira del retrato del resumen.</p>
         *
         * @param fila fila pintada
         * @return referencia {@code /media/{sha256}}, o {@code null}
         */
        private String fotoDe(PersonajeResumen fila) {
            Personaje completa = detalle.apply(fila);
            String propia = completa == null ? null : completa.medios().foto();
            return propia == null || propia.isBlank() ? fila.retrato() : propia;
        }

        /** Pinta la miniatura en caché o la pide al servidor. */
        private void pedirRetrato() {
            if (referencia == null || referencia.isBlank()) {
                return;
            }
            Image cache = medios.cacheada(referencia, true);
            if (cache != null) {
                pintar(cache);
                return;
            }
            String pedida = referencia;
            medios.pedir(pedida, true, imagen -> {
                if (pedida.equals(referencia)) {
                    pintar(imagen);
                }
            }, null);
        }

        /**
         * Coloca el retrato recortado en cuadrado.
         *
         * @param imagen miniatura recibida
         */
        private void pintar(Image imagen) {
            foto.setViewport(Recortes.centrado(imagen.getWidth(), imagen.getHeight()));
            foto.setImage(imagen);
            foto.setVisible(true);
            iniciales.setVisible(false);
        }
    }

    /**
     * Celda del rol, con el texto completo en un globo si no cabe.
     */
    private static final class CeldaRol extends TableCell<PersonajeResumen, String> {

        @Override
        protected void updateItem(String texto, boolean vacia) {
            super.updateItem(texto, vacia);
            if (vacia || texto == null || "—".equals(texto)) {
                setText(null);
                setTooltip(null);
                return;
            }
            setText(texto);
            setTooltip(new Tooltip(texto));
        }
    }

    /**
     * Celda de la casa, con el acento de color de cada una.
     */
    private static final class CeldaCasa extends TableCell<PersonajeResumen, Casa> {

        private final HBox caja = new HBox(8);
        private final Circle punto = new Circle(4);
        private final Label nombre = new Label();

        /** Monta la celda con su punto de color. */
        private CeldaCasa() {
            caja.getStyleClass().add("celda__casa");
            caja.setAlignment(Pos.CENTER_LEFT);
            caja.getChildren().addAll(punto, nombre);
        }

        @Override
        protected void updateItem(Casa casa, boolean vacia) {
            super.updateItem(casa, vacia);
            if (vacia || casa == null) {
                setGraphic(null);
                return;
            }
            nombre.setText(casa.etiqueta());
            punto.setFill(colorCasa(casa));
            setAccessibleText("Casa " + casa.etiqueta());
            setGraphic(caja);
        }
    }

    /** Celda del lugar muggle, completada con el detalle de la fila. */
    private static final class CeldaLugar extends TableCell<PersonajeResumen, PersonajeResumen> {

        private final Function<PersonajeResumen, Personaje> detalle;

        /**
         * Monta la celda.
         *
         * @param detalle detalle disponible de cada fila
         */
        private CeldaLugar(Function<PersonajeResumen, Personaje> detalle) {
            this.detalle = detalle;
        }

        @Override
        protected void updateItem(PersonajeResumen fila, boolean vacia) {
            super.updateItem(fila, vacia);
            if (vacia || fila == null) {
                setText(null);
                return;
            }
            Personaje completa = detalle.apply(fila);
            if (completa == null) {
                setText("·");
                setAccessibleText("Lugar pendiente de cargar");
                return;
            }
            String lugar = completa.ubicacionMuggle() == null
                    ? "—"
                    : completa.ubicacionMuggle().nombreLugar();
            setText(lugar);
            setAccessibleText("Lugar muggle: " + lugar);
            setTooltip("—".equals(lugar) ? null : new Tooltip(lugar));
        }
    }

    /** Celda de medios: retrato y vídeo, completados con el detalle. */
    private static final class CeldaMedios extends TableCell<PersonajeResumen, PersonajeResumen> {

        private final Function<PersonajeResumen, Personaje> detalle;
        private final HBox caja = new HBox(10);

        /**
         * Monta la celda.
         *
         * @param detalle detalle disponible de cada fila
         */
        private CeldaMedios(Function<PersonajeResumen, Personaje> detalle) {
            this.detalle = detalle;
            caja.getStyleClass().add("medios-celda");
            caja.setAlignment(Pos.CENTER_LEFT);
        }

        @Override
        protected void updateItem(PersonajeResumen fila, boolean vacia) {
            super.updateItem(fila, vacia);
            caja.getChildren().clear();
            if (vacia || fila == null) {
                setGraphic(null);
                return;
            }
            Personaje completa = detalle.apply(fila);
            if (completa == null) {
                caja.getChildren().add(Iconos.icono("imagen", 16, false));
                caja.setOpacity(0.35);
                setAccessibleText("Medios pendientes de cargar");
                setGraphic(caja);
                return;
            }
            caja.setOpacity(1);
            boolean hay = false;
            if (completa.medios().retrato() != null || completa.medios().autorretrato() != null) {
                caja.getChildren().add(Iconos.icono("imagen", 16, false));
                hay = true;
            }
            if (completa.medios().video() != null) {
                caja.getChildren().add(Iconos.icono("play", 16, false));
                hay = true;
            }
            if (!hay) {
                Label guion = new Label("—");
                caja.getChildren().add(guion);
            }
            setAccessibleText(hay ? "Tiene medios" : "Sin medios");
            setGraphic(caja);
        }
    }
}
