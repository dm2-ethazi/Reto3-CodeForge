/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Lugar favorito del personaje en el mundo muggle.
 *
 * <p>Las coordenadas llegan redondeadas a seis decimales, que es la precisión
 * que guarda el SGBD. La interfaz las muestra con coma decimal española.</p>
 *
 * @param latitud     grados de latitud
 * @param longitud    grados de longitud
 * @param nombreLugar nombre del sitio
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UbicacionMuggle(double latitud, double longitud, String nombreLugar) {
}
