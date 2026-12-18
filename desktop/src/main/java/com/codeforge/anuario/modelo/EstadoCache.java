/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

/**
 * Estado del sobre {@code .anu} que publica el servidor.
 *
 * <p>La huella es la del contenido: si el cliente guarda el sobre y vuelve a
 * consultar el estado, comparar {@code sha256} dice si merece la pena
 * descargarlo otra vez.</p>
 *
 * @param version    versión del formato del sobre
 * @param generadoEn cuándo se generó
 * @param total      fichas incluidas
 * @param sha256     huella del contenido
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EstadoCache(int version, Instant generadoEn, int total, String sha256) {

    /**
     * Huella abreviada para la interfaz.
     *
     * @return primeros doce caracteres, o un guion
     */
    public String huellaCorta() {
        return sha256 == null || sha256.length() < 12 ? "—" : sha256.substring(0, 12) + "…";
    }
}
