/**
 * @author Alain
 */
package com.codeforge.anuario.navegacion;

import com.codeforge.anuario.config.Preferencias;
import com.codeforge.anuario.controlador.AnuarioControlador;
import com.codeforge.anuario.controlador.FichaControlador;
import com.codeforge.anuario.controlador.LoginControlador;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.Idioma;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.MediosServicio;
import com.codeforge.anuario.servicio.SesionServicio;
import com.codeforge.anuario.utiles.I18n;
import com.codeforge.anuario.utiles.Tipografia;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.net.URL;
import java.util.function.Function;

/**
 * Cambia la pantalla que se ve en la ventana.
 *
 * <p>Se mantiene una sola {@link Scene} y se sustituye su raíz: así la ventana
 * no parpadea y la hoja de estilo se carga una única vez. Los controladores se
 * construyen a mano y se entregan al cargador, lo que permite inyectar
 * dependencias sin estado estático y deja que el FXML anidado —la ficha dentro
 * del anuario— reciba su propio controlador.</p>
 *
 * <p>Antes de montar una vista se cierra la anterior si sabe hacerlo: el
 * reproductor de vídeo tiene que pararse al salir de la ficha.</p>
 */
public final class Navegacion {

    private static final System.Logger REGISTRO = System.getLogger(Navegacion.class.getName());

    /** Raíz de los recursos de vista. */
    private static final String VISTAS = "/com/codeforge/anuario/vista/";

    /** Hoja de estilo del contrato de diseño. */
    private static final String ESTILOS = "/com/codeforge/anuario/estilos/anuario.css";

    /** Tamaño del acceso: portada y formulario en una sola ventana. */
    private static final double ANCHO_ACCESO = 900;
    private static final double ALTO_ACCESO = 620;

    /** Tamaño del anuario: listado y ficha a la vez. */
    private static final double ANCHO_ANUARIO = 1280;
    private static final double ALTO_ANUARIO = 800;

    /** Cliente de la API, compartido por los controladores. */
    private final ApiCliente api;

    /** Sesión vigente. */
    private final SesionServicio sesion;

    /** Descarga y caché de retratos. */
    private final MediosServicio medios;

    /** Ventana principal. */
    private Stage escenario;

    /** Escena única que se reutiliza. */
    private Scene escena;

    /** Vista montada, para poder cerrarla antes de cambiarla. */
    private Object vistaActual;

    /**
     * Crea el navegador.
     *
     * @param api    cliente de la API
     * @param sesion servicio de sesión
     */
    public Navegacion(ApiCliente api, SesionServicio sesion) {
        this.api = api;
        this.sesion = sesion;
        this.medios = new MediosServicio(api);
    }

    /**
     * Enlaza la ventana principal.
     *
     * @param escenario ventana que crea JavaFX
     */
    public void conectar(Stage escenario) {
        this.escenario = escenario;
        escenario.setTitle(I18n.t("app.titulo"));
        escenario.setOnCloseRequest(evento -> sesion.salir());
    }

    /** Muestra la pantalla de acceso. */
    public void mostrarAcceso() {
        LoginControlador login = new LoginControlador(this, sesion, api);
        montar("login.fxml", tipo -> login, login, ANCHO_ACCESO, ALTO_ACCESO);
    }

    /**
     * Muestra el anuario con el listado y la ficha.
     *
     * @return controlador recién montado
     */
    public AnuarioControlador mostrarAnuario() {
        FichaControlador ficha = new FichaControlador(medios);
        AnuarioControlador anuario = new AnuarioControlador(this, sesion, api, medios, ficha);
        montar("anuario.fxml", tipo -> tipo == FichaControlador.class ? ficha : anuario,
                anuario, ANCHO_ANUARIO, ALTO_ANUARIO);
        return anuario;
    }

    /**
     * Cambia el idioma de la interfaz y vuelve a montar la pantalla.
     *
     * <p>El idioma queda guardado para la próxima apertura. La pantalla se
     * reconstruye en el idioma nuevo: la sesión se conserva y el anuario
     * devuelve la búsqueda y los filtros que había.</p>
     *
     * @param nuevo idioma elegido
     */
    public void cambiarIdioma(Idioma nuevo) {
        if (nuevo == null || nuevo == I18n.idioma()) {
            return;
        }
        Preferencias.guardarIdioma(nuevo);
        I18n.fijar(nuevo);
        if (escenario != null) {
            escenario.setTitle(I18n.t("app.titulo"));
        }
        if (vistaActual instanceof AnuarioControlador anuario) {
            FiltroPersonajes filtro = anuario.filtroActual();
            AnuarioControlador nuevoAnuario = mostrarAnuario();
            nuevoAnuario.restaurarFiltros(filtro);
        } else {
            mostrarAcceso();
        }
    }

    /** Cierra la sesión y vuelve al acceso. */
    public void salir() {
        sesion.salir();
        mostrarAcceso();
    }

    /**
     * Carga una vista y la coloca como raíz.
     *
     * @param archivo      nombre del FXML dentro de {@code vista}
     * @param fabrica      resuelve el controlador que pide el cargador
     * @param controlador  vista montada, para poder cerrarla después
     * @param ancho        ancho de ventana de esta pantalla
     * @param alto         alto de ventana de esta pantalla
     */
    private void montar(String archivo, Function<Class<?>, Object> fabrica, Object controlador,
                        double ancho, double alto) {
        if (escenario == null) {
            throw new IllegalStateException("La navegación se usó antes de conectar la ventana.");
        }
        cerrarVista();
        FXMLLoader cargador = new FXMLLoader(recurso(VISTAS + archivo));
        cargador.setControllerFactory(fabrica::apply);
        cargador.setResources(I18n.bundle());
        try {
            Parent raiz = cargador.load();
            Tipografia.aplicar(raiz);
            if (escena == null) {
                escena = new Scene(raiz, ancho, alto);
                escena.getStylesheets().add(recurso(ESTILOS).toExternalForm());
                escenario.setScene(escena);
            } else {
                escena.setRoot(raiz);
            }
            vistaActual = controlador;
            escenario.setMinWidth(Math.min(1040, ancho));
            escenario.setMinHeight(Math.min(700, alto));
            if (!escenario.isMaximized()) {
                escenario.setWidth(ancho);
                escenario.setHeight(alto);
            }
            encajar(ancho, alto);
        } catch (IOException fallo) {
            throw new IllegalStateException("No se pudo cargar la vista " + archivo, fallo);
        }
    }

    /**
     * Encaja la escena en su tamaño de diseño y, ya con la ventana montada,
     * fija el mínimo contando el marco.
     *
     * <p>El alto y el ancho de una {@link Stage} incluyen los bordes y la barra
     * de título, no solo el contenido. Si el mínimo se quedaba en el tamaño de
     * diseño, la escena real era unas decenas de píxeles más pequeña y los
     * textos largos —los avisos y las notas, que van con salto de línea— se
     * recortaban con puntos suspensivos. El marco solo se puede medir con la
     * ventana ya mostrada, de ahí el {@link Platform#runLater(Runnable)}.</p>
     *
     * @param ancho ancho de escena que pide la vista
     * @param alto  alto de escena que pide la vista
     */
    private void encajar(double ancho, double alto) {
        Platform.runLater(() -> {
            if (escenario.getScene() == null || escena.getWidth() <= 0 || escena.getHeight() <= 0) {
                return;
            }
            double marcoAncho = Math.max(0, escenario.getWidth() - escena.getWidth());
            double marcoAlto = Math.max(0, escenario.getHeight() - escena.getHeight());
            escenario.setMinWidth(Math.min(1040, ancho) + marcoAncho);
            escenario.setMinHeight(Math.min(700, alto) + marcoAlto);
            if (escenario.isMaximized()) {
                return;
            }
            if (escena.getWidth() + 0.5 < ancho || escena.getHeight() + 0.5 < alto) {
                escenario.setWidth(ancho + marcoAncho);
                escenario.setHeight(alto + marcoAlto);
            }
        });
    }

    /** Cierra la vista anterior si libera recursos. */
    private void cerrarVista() {
        if (vistaActual instanceof AutoCloseable cerrable) {
            try {
                cerrable.close();
            } catch (Exception fallo) {
                REGISTRO.log(System.Logger.Level.WARNING, "La vista anterior no se cerró limpiamente", fallo);
            }
        }
        vistaActual = null;
    }

    /**
     * Localiza un recurso obligatorio.
     *
     * @param ruta ruta absoluta dentro del JAR
     * @return URL del recurso
     */
    private static URL recurso(String ruta) {
        URL url = Navegacion.class.getResource(ruta);
        if (url == null) {
            throw new IllegalStateException("Falta el recurso " + ruta);
        }
        return url;
    }
}
