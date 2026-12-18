/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Sesión abierta contra la API.
 *
 * <p>El token vive solo en memoria: no se escribe en disco ni en el registro.
 * La caducidad se calcula con el {@code expires_in} que devuelve el servidor
 * —treinta minutos en la configuración del reto— para poder avisar antes de que
 * una escritura falle con {@code NO_AUTENTICADO}.</p>
 *
 * @param token    credencial Bearer que se adjunta a las peticiones privadas
 * @param correo   cuenta con la que se ha entrado
 * @param rol      permisos que concede el servidor
 * @param expiraEn instante en que el token deja de valer
 */
public record Sesion(String token, String correo, Rol rol, Instant expiraEn) {

    /**
     * Comprueba los datos imprescindibles de una sesión.
     *
     * @throws IllegalArgumentException si falta el token o el rol
     */
    public Sesion {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("La sesión necesita un token.");
        }
        Objects.requireNonNull(rol, "La sesión necesita un rol.");
        Objects.requireNonNull(expiraEn, "La sesión necesita una caducidad.");
    }

    /**
     * Indica si el token ya no sirve.
     *
     * @return {@code true} cuando la hora de caducidad ha llegado
     */
    public boolean caducada() {
        return !Instant.now().isBefore(expiraEn);
    }

    /**
     * Indica si el rol puede crear y editar fichas.
     *
     * @return {@code true} para auror y administración
     */
    public boolean puedeEscribir() {
        return rol == Rol.AUROR || rol == Rol.ADMIN;
    }

    /**
     * Indica si el rol puede borrar, importar y editar el editorial.
     *
     * @return {@code true} solo para administración
     */
    public boolean esAdmin() {
        return rol == Rol.ADMIN;
    }

    /**
     * Tiempo que le queda al token.
     *
     * @return duración restante, nunca negativa
     */
    public Duration vigenciaRestante() {
        Duration restante = Duration.between(Instant.now(), expiraEn);
        return restante.isNegative() ? Duration.ZERO : restante;
    }
}
