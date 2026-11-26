package com.codeforge.anuario.navegacion;

import com.codeforge.anuario.controlador.LoginControlador;
import com.codeforge.anuario.controlador.PanelControlador;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.SesionServicio;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.net.URL;

/**
 * Cambia la pantalla que se ve en la ventana.
 *
 * <p>Se mantiene una sola {@link Scene} y se sustituye su raíz: así la ventana
 * no parpadea ni pierde el tamaño al entrar o salir, y la hoja de estilo se
 * carga una única vez. Los controladores se construyen a mano y se entregan al
 * cargador, lo que evita depender de constructores vacíos y de estado
 * estático.</p>
 */
public final class Navegacion {

    /** Raíz de los recursos de vista. */
    private static final String VISTAS = "/com/codeforge/anuario/vista/";

    /** Hoja de estilo del contrato de diseño. */
    private static final String ESTILOS = "/com/codeforge/anuario/estilos/anuario.css";

    /** Tamaño inicial de la ventana. */
    private static final double ANCHO = 1120;
    private static final double ALTO = 740;

    /** Cliente de la API, compartido por los controladores. */
    private final ApiCliente api;

    /** Sesión vigente. */
    private final SesionServicio sesion;

    /** Ventana principal. */
    private Stage escenario;

    /** Escena única que se reutiliza. */
    private Scene escena;

    /**
     * Crea el navegador.
     *
     * @param api    cliente de la API
     * @param sesion servicio de sesión
     */
    public Navegacion(ApiCliente api, SesionServicio sesion) {
        this.api = api;
        this.sesion = sesion;
    }

    /**
     * Enlaza la ventana principal.
     *
     * @param escenario ventana que crea JavaFX
     */
    public void conectar(Stage escenario) {
        this.escenario = escenario;
        escenario.setTitle("Anuario Digital de Hogwarts");
        escenario.setMinWidth(1000);
        escenario.setMinHeight(680);
        escenario.setOnCloseRequest(evento -> sesion.salir());
    }

    /** Muestra la pantalla de acceso. */
    public void mostrarAcceso() {
        montar("login.fxml", new LoginControlador(this, sesion, api));
    }

    /** Muestra el panel posterior al acceso. */
    public void mostrarPanel() {
        montar("panel.fxml", new PanelControlador(this, sesion));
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
     * @param controlador  controlador ya construido para esa vista
     */
    private void montar(String archivo, Object controlador) {
        if (escenario == null) {
            throw new IllegalStateException("La navegación se usó antes de conectar la ventana.");
        }
        FXMLLoader cargador = new FXMLLoader(recurso(VISTAS + archivo));
        cargador.setControllerFactory(tipo -> controlador);
        try {
            Parent raiz = cargador.load();
            if (escena == null) {
                escena = new Scene(raiz, ANCHO, ALTO);
                escena.getStylesheets().add(recurso(ESTILOS).toExternalForm());
                escenario.setScene(escena);
            } else {
                escena.setRoot(raiz);
            }
        } catch (IOException fallo) {
            throw new IllegalStateException("No se pudo cargar la vista " + archivo, fallo);
        }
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
