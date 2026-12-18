/**
 * @author Alain
 */
package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.Sesion;
import com.codeforge.anuario.navegacion.Dialogos;
import com.codeforge.anuario.navegacion.Navegacion;
import com.codeforge.anuario.modelo.EstadoConexion;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.SesionServicio;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.AccessibleAttribute;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

/**
 * Controlador de la pantalla de acceso.
 *
 * <p>Dos campos de texto comparten el mismo valor: uno oculta la contraseña y
 * otro la muestra. El botón del ojo alterna cuál está visible, conserva el
 * cursor al final y anuncia el cambio a los lectores de pantalla. La petición
 * se lanza en un hilo aparte para que la ventana siga respondiendo mientras el
 * servidor contesta.</p>
 */
public final class LoginControlador {

    private static final System.Logger REGISTRO = System.getLogger(LoginControlador.class.getName());

    /** Estado del ojo, reflejado en la hoja de estilo. */
    private static final PseudoClass REVELADA = PseudoClass.getPseudoClass("revelada");

    private final Navegacion navegacion;
    private final SesionServicio sesion;
    private final ApiCliente api;

    @FXML private TextField correo;
    @FXML private PasswordField clave;
    @FXML private TextField claveVisible;
    @FXML private Button ojo;
    @FXML private SVGPath glifoOjo;
    @FXML private SVGPath glifoOjoTachado;
    @FXML private HBox cajaAviso;
    @FXML private Label aviso;
    @FXML private Label avisoMeta;
    @FXML private Button botonEntrar;
    @FXML private ProgressIndicator progreso;
    @FXML private Label servidor;
    @FXML private Label conexion;

    /** Parpadeo del punto mientras la API sigue sin probarse. */
    private FadeTransition parpadeo;

    /** Evita lanzar dos peticiones seguidas con la misma pulsación. */
    private boolean entrando;

    /** Indica si la contraseña se está mostrando. */
    private boolean revelada;

    /**
     * Crea el controlador.
     *
     * @param navegacion cambio de pantallas
     * @param sesion     servicio que abre la sesión
     * @param api        cliente de la API, para mostrar su dirección en los avisos
     */
    public LoginControlador(Navegacion navegacion, SesionServicio sesion, ApiCliente api) {
        this.navegacion = navegacion;
        this.sesion = sesion;
        this.api = api;
    }

    /** Prepara el formulario cuando el FXML ya está inyectado. */
    @FXML
    private void initialize() {
        clave.textProperty().bindBidirectional(claveVisible.textProperty());
        correo.setOnAction(evento -> entrar());
        clave.setOnAction(evento -> entrar());
        claveVisible.setOnAction(evento -> entrar());
        ocultarAviso();
        parpadeo = new FadeTransition(Duration.millis(900), conexion);
        parpadeo.setFromValue(1);
        parpadeo.setToValue(0.28);
        parpadeo.setAutoReverse(true);
        parpadeo.setCycleCount(Animation.INDEFINITE);
        marcarConexion(EstadoConexion.SIN_COMPROBAR);
        Platform.runLater(() -> {
            if (correo.getScene() != null) {
                correo.getScene().getAccelerators().put(
                        new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.F1),
                        this::abrirAyuda);
            }
        });
        Platform.runLater(correo::requestFocus);
    }

    /** Abre los ajustes del servidor. */
    @FXML
    private void abrirAjustes() {
        AjustesControlador ajustes = new AjustesControlador(api, sesion);
        Dialogos.abrir("ajustes.fxml", ajustes, "Ajustes", 560, 620, ventana());
    }

    /** Abre la ayuda de teclado y accesibilidad. */
    @FXML
    private void abrirAyuda() {
        Dialogos.abrir("ayuda.fxml", new AyudaControlador(), "Ayuda", 560, 520, ventana());
    }

    /**
     * Muestra u oculta la contraseña.
     *
     * <p>Los dos campos están enlazados, así que basta con alternar su
     * visibilidad y los dos glifos del ojo.</p>
     */
    @FXML
    private void alternarClave() {
        revelada = !revelada;
        clave.setVisible(!revelada);
        clave.setManaged(!revelada);
        claveVisible.setVisible(revelada);
        claveVisible.setManaged(revelada);
        glifoOjo.setVisible(!revelada);
        glifoOjo.setManaged(!revelada);
        glifoOjoTachado.setVisible(revelada);
        glifoOjoTachado.setManaged(revelada);
        ojo.pseudoClassStateChanged(REVELADA, revelada);
        ojo.setAccessibleText(revelada ? "Ocultar la contraseña" : "Mostrar la contraseña");
        if (revelada) {
            claveVisible.requestFocus();
            claveVisible.positionCaret(claveVisible.getText().length());
        } else {
            clave.requestFocus();
            clave.positionCaret(clave.getText().length());
        }
    }

    /**
     * Valida el formulario y pide el token.
     *
     * <p>Las credenciales viajan una sola vez, en el cuerpo de la petición, y
     * no se registran en ningún sitio.</p>
     */
    @FXML
    private void entrar() {
        if (entrando) {
            return;
        }
        String cuenta = correo.getText() == null ? "" : correo.getText().trim();
        String secreto = clave.getText() == null ? "" : clave.getText();
        if (cuenta.isEmpty()) {
            mostrarAviso("Escribe tu correo.", "Es la cuenta que te entregó el equipo del anuario.", false);
            correo.requestFocus();
            return;
        }
        if (secreto.isEmpty()) {
            mostrarAviso("Escribe tu contraseña.", null, false);
            (revelada ? claveVisible : clave).requestFocus();
            return;
        }

        ocultarAviso();
        marcarOcupado(true);

        Task<Sesion> tarea = new Task<>() {
            @Override
            protected Sesion call() throws Exception {
                return sesion.entrar(cuenta, secreto);
            }
        };
        tarea.setOnSucceeded(evento -> {
            marcarOcupado(false);
            clave.clear();
            navegacion.mostrarAnuario();
        });
        tarea.setOnFailed(evento -> {
            marcarOcupado(false);
            informar(tarea.getException());
        });
        Thread hilo = new Thread(tarea, "acceso-anuario");
        hilo.setDaemon(true);
        hilo.start();
    }

    /**
     * Traduce el fallo a un aviso comprensible.
     *
     * @param causa excepción con la que terminó la tarea
     */
    private void informar(Throwable causa) {
        if (causa instanceof ErrorApi error) {
            marcarConexion(EstadoConexion.CONECTADA);
            boolean credenciales = "NO_AUTENTICADO".equals(error.codigo());
            mostrarAviso(credenciales ? "Usuario o contraseña incorrectos." : error.getMessage(),
                    credenciales ? "Revisa la cuenta y la contraseña: distinguen mayúsculas." : meta(error),
                    credenciales);
            if (credenciales) {
                clave.requestFocus();
                clave.selectAll();
            }
            return;
        }
        if (causa instanceof ExcepcionConexion) {
            marcarConexion(EstadoConexion.SIN_CONEXION);
            mostrarAviso("No se pudo conectar con el servidor.",
                    "Comprueba que la API esté en marcha en " + api.origen() + ".", true);
            return;
        }
        REGISTRO.log(System.Logger.Level.ERROR, "Fallo inesperado al abrir sesión", causa);
        mostrarAviso("Algo falló al entrar.",
                "Vuelve a intentarlo; si se repite, avisa con la hora exacta.", true);
    }

    /**
     * Compone la línea técnica del aviso.
     *
     * @param error error devuelto por la API
     * @return código, traza y campos rechazados, si los hay
     */
    private static String meta(ErrorApi error) {
        StringBuilder texto = new StringBuilder(error.codigo());
        if (error.trazaId() != null && !error.trazaId().isBlank()) {
            texto.append(" · traza ").append(error.trazaId());
        }
        if (!error.pista().isBlank()) {
            texto.append(" · ").append(error.pista());
        }
        return texto.toString();
    }

    /**
     * Pinta el aviso bajo el formulario.
     *
     * @param titulo  mensaje principal
     * @param detalle línea técnica o consejo, puede ser nula
     * @param grave   si el aviso va en rojo: fallo de conexión o de credenciales
     */
    private void mostrarAviso(String titulo, String detalle, boolean grave) {
        aviso.setText(titulo);
        boolean hayDetalle = detalle != null && !detalle.isBlank();
        avisoMeta.setText(hayDetalle ? detalle : "");
        avisoMeta.setVisible(hayDetalle);
        avisoMeta.setManaged(hayDetalle);
        cajaAviso.setVisible(true);
        cajaAviso.setManaged(true);
        cajaAviso.pseudoClassStateChanged(PseudoClass.getPseudoClass("grave"), grave);
        cajaAviso.setAccessibleText(titulo + (hayDetalle ? ". " + detalle : ""));
        cajaAviso.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /** Esconde el aviso hasta el siguiente fallo. */
    private void ocultarAviso() {
        cajaAviso.setVisible(false);
        cajaAviso.setManaged(false);
    }

    /**
     * Bloquea el formulario mientras se espera al servidor.
     *
     * @param ocupado estado que se quiere mostrar
     */
    private void marcarOcupado(boolean ocupado) {
        entrando = ocupado;
        correo.setDisable(ocupado);
        clave.setDisable(ocupado);
        claveVisible.setDisable(ocupado);
        ojo.setDisable(ocupado);
        botonEntrar.setDisable(ocupado);
        botonEntrar.setText(ocupado ? "Entrando…" : "Entrar");
        botonEntrar.setAccessibleText(ocupado ? "Entrando en el anuario" : "Entrar en el anuario");
        progreso.setVisible(ocupado);
        if (ocupado) {
            marcarConexion(EstadoConexion.CONECTANDO);
        }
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
        servidor.setText(estado.texto() + " · " + api.origen());
        if (parpadeo == null) {
            return;
        }
        if (estado == EstadoConexion.SIN_COMPROBAR) {
            conexion.getStyleClass().add("conexion--pendiente");
            parpadeo.play();
        } else {
            parpadeo.stop();
            conexion.setOpacity(1);
        }
    }

    /**
     * Ventana del acceso, para abrir los modales.
     *
     * @return ventana principal, o {@code null} si aún no está montada
     */
    private javafx.stage.Window ventana() {
        return correo.getScene() == null ? null : correo.getScene().getWindow();
    }
}
