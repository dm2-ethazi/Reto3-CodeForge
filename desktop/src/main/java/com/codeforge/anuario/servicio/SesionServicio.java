/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.Sesion;
import com.codeforge.anuario.modelo.TokenRespuesta;

import java.time.Instant;
import java.util.Optional;

/**
 * Guarda la sesión abierta y decide qué permite el rol.
 *
 * <p>El token no se persiste: al cerrar la aplicación se pierde, que es lo
 * esperable en un equipo compartido. Si el servidor devuelve una vida muy corta
 * o ninguna, se usa un minuto para que la interfaz siga teniendo una referencia
 * sensata.</p>
 */
public final class SesionServicio {

    /** Vida mínima aceptada cuando el servidor no informa de {@code expires_in}. */
    private static final long SEGUNDOS_MINIMOS = 60;

    /** Cliente con el que se autentica. */
    private final ApiCliente api;

    /** Sesión vigente; {@code null} si no hay ninguna. */
    private volatile Sesion actual;

    /**
     * Crea el servicio.
     *
     * @param api cliente de la API
     */
    public SesionServicio(ApiCliente api) {
        this.api = api;
    }

    /**
     * Autentica y deja la sesión guardada.
     *
     * @param correo cuenta del anuario
     * @param clave  contraseña en claro
     * @return sesión recién abierta
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si las credenciales no son válidas
     */
    public Sesion entrar(String correo, String clave) throws ExcepcionConexion, ErrorApi {
        TokenRespuesta respuesta = api.iniciarSesion(correo, clave);
        if (respuesta.token() == null || respuesta.token().isBlank()) {
            throw ErrorApi.respuestaInvalida("El servidor no devolvió un token utilizable.", null);
        }
        long segundos = respuesta.segundos() > 0 ? respuesta.segundos() : SEGUNDOS_MINIMOS;
        String cuenta = respuesta.correo() == null || respuesta.correo().isBlank() ? correo : respuesta.correo();
        Sesion sesion = new Sesion(respuesta.token(), cuenta, respuesta.rol(), Instant.now().plusSeconds(segundos));
        api.usarToken(sesion.token());
        actual = sesion;
        return sesion;
    }

    /**
     * Sesión vigente, si la hay.
     *
     * @return la sesión abierta o vacío
     */
    public Optional<Sesion> sesion() {
        return Optional.ofNullable(actual);
    }

    /**
     * Indica si hay sesión y no ha caducado.
     *
     * @return {@code true} si se puede seguir usando el token
     */
    public boolean vigente() {
        Sesion sesion = actual;
        return sesion != null && !sesion.caducada();
    }

    /** Cierra la sesión y olvida el token. */
    public void salir() {
        api.olvidarToken();
        actual = null;
    }
}
