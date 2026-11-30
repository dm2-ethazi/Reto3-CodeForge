package com.codeforge.anuario;

import com.codeforge.anuario.config.AjustesCliente;
import com.codeforge.anuario.config.Preferencias;
import com.codeforge.anuario.navegacion.Navegacion;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.SesionServicio;
import com.codeforge.anuario.utiles.Fuentes;
import com.codeforge.anuario.utiles.I18n;
import javafx.application.Application;
import javafx.stage.Stage;

/**
 * Aplicación JavaFX del Anuario Digital de Hogwarts.
 *
 * <p>Monta una sola vez las piezas que duran toda la sesión —tipografías,
 * cliente HTTP y servicio de sesión— y entrega la ventana a {@link Navegacion},
 * que se encarga de cambiar de pantalla sin recrear la escena.</p>
 *
 * <p>La dirección de la API se toma de {@link AjustesCliente}; por defecto apunta
 * a {@code https://anuario-api.tailcfa8c2.ts.net/api/v1}, la API desplegada del
 * reto. Se puede cambiar con {@code -Danuario.api=http://host:puerto/api/v1}.</p>
 */
public final class AnuarioApp extends Application {

    /** Coordina las pantallas sobre la ventana principal. */
    private Navegacion navegacion;

    /**
     * Prepara lo que no necesita el hilo de interfaz: las tipografías del
     * contrato y los servicios de red.
     */
    @Override
    public void init() {
        Fuentes.cargar();
        I18n.fijar(Preferencias.idioma());
        AjustesCliente ajustes = AjustesCliente.porDefecto();
        if (System.getProperty(AjustesCliente.CLAVE_SISTEMA) == null
                && System.getenv(AjustesCliente.CLAVE_ENTORNO) == null) {
            ajustes = Preferencias.servidor().map(AjustesCliente::conBase).orElse(ajustes);
        }
        ApiCliente api = new ApiCliente(ajustes);
        navegacion = new Navegacion(api, new SesionServicio(api));
    }

    /**
     * Abre la ventana y muestra el acceso.
     *
     * @param escenario ventana que crea JavaFX
     */
    @Override
    public void start(Stage escenario) {
        navegacion.conectar(escenario);
        navegacion.mostrarAcceso();
        escenario.show();
    }
}
