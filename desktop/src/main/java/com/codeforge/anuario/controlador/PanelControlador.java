package com.codeforge.anuario.controlador;

import com.codeforge.anuario.modelo.Sesion;
import com.codeforge.anuario.navegacion.Navegacion;
import com.codeforge.anuario.servicio.SesionServicio;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Controlador provisional de la pantalla posterior al acceso.
 *
 * <p>En este hito solo demuestra que el token es real: enseña la cuenta, el rol
 * que ha concedido el servidor y la hora de caducidad. El listado del anuario,
 * la ficha y las herramientas llegan en el hito siguiente y sustituyen este
 * panel.</p>
 */
public final class PanelControlador {

    /** Hora local, sin segundos, para la caducidad. */
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final Navegacion navegacion;
    private final SesionServicio sesion;

    @FXML private Label saludo;
    @FXML private Label correo;
    @FXML private Label chipRol;
    @FXML private Label alcance;
    @FXML private Label caduca;

    /**
     * Crea el controlador.
     *
     * @param navegacion cambio de pantallas
     * @param sesion     sesión abierta
     */
    public PanelControlador(Navegacion navegacion, SesionServicio sesion) {
        this.navegacion = navegacion;
        this.sesion = sesion;
    }

    /** Rellena la ficha de sesión con lo que devolvió el servidor. */
    @FXML
    private void initialize() {
        Sesion abierta = sesion.sesion()
                .orElseThrow(() -> new IllegalStateException("El panel se abrió sin sesión."));
        saludo.setText("Hola, " + nombreCorto(abierta.correo()));
        correo.setText(abierta.correo());
        chipRol.setText(abierta.rol().etiqueta());
        alcance.setText(alcance(abierta));
        caduca.setText("La sesión caduca a las "
                + HORA.format(abierta.expiraEn().atZone(ZoneId.systemDefault())) + ".");
    }

    /** Vuelve al acceso y olvida el token. */
    @FXML
    private void cerrarSesion() {
        navegacion.salir();
    }

    /**
     * Nombre que se usa en el saludo.
     *
     * @param correo cuenta completa
     * @return la parte anterior a la arroba
     */
    private static String nombreCorto(String correo) {
        int arroba = correo.indexOf('@');
        return arroba > 0 ? correo.substring(0, arroba) : correo;
    }

    /**
     * Explica qué puede hacer el rol.
     *
     * @param abierta sesión vigente
     * @return frase para la ficha
     */
    private static String alcance(Sesion abierta) {
        return switch (abierta.rol()) {
            case ADMIN -> "Puedes consultar y editar el catálogo, borrar fichas, importar de PotterDB "
                    + "y editar el bloque editorial.";
            case AUROR -> "Puedes consultar el catálogo y editar fichas, ubicaciones y medios. "
                    + "Borrar e importar queda en manos de administración.";
            case VISITANTE -> "Puedes consultar el catálogo. La edición está reservada a aurors "
                    + "y administración.";
        };
    }
}
