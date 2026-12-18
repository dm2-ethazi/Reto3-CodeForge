/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Un campo concreto que el servidor rechazó.
 *
 * <p>Forma parte del sobre de error {@code {campo, motivo}} y sirve para señalar
 * en el formulario qué dato hay que corregir.</p>
 *
 * @param campo  nombre del campo en el contrato
 * @param motivo explicación legible del rechazo
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DetalleError(String campo, String motivo) {
}
