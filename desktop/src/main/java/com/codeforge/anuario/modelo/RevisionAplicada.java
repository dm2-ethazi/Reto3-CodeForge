/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Resultado de resolver un dato pendiente.
 *
 * <p>El servidor devuelve el pendiente ya cerrado y, si se normalizó, la ficha
 * con el valor nuevo.</p>
 *
 * @param revision  pendiente con su estado final
 * @param personaje ficha actualizada, o {@code null} si se descartó
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RevisionAplicada(PendienteRevision revision, Personaje personaje) {
}
