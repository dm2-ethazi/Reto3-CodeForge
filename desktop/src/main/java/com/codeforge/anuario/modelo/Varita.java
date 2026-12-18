/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Varita del personaje.
 *
 * <p>Los tres campos son opcionales: el servidor descarta la varita entera si
 * no tiene ningún dato útil, así que aquí basta con saber leerla y describirla
 * sin inventar textos vacíos.</p>
 *
 * @param madera     madera de la varita
 * @param nucleo     núcleo mágico
 * @param longitudCm longitud en centímetros
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Varita(String madera, String nucleo, Double longitudCm) {

    /**
     * Indica si hay algo que mostrar.
     *
     * @return {@code true} si al menos un campo tiene texto o medida
     */
    public boolean utilizada() {
        return (madera != null && !madera.isBlank())
                || (nucleo != null && !nucleo.isBlank())
                || longitudCm != null;
    }

    /**
     * Descripción de una línea.
     *
     * @return partes disponibles separadas por puntos medios
     */
    public String descripcion() {
        StringBuilder texto = new StringBuilder();
        if (madera != null && !madera.isBlank()) {
            texto.append(capitalizar(madera));
        }
        if (nucleo != null && !nucleo.isBlank()) {
            separar(texto).append("núcleo de ").append(nucleo);
        }
        if (longitudCm != null) {
            separar(texto).append(com.codeforge.anuario.utiles.Formato.centimetros(longitudCm));
        }
        return texto.toString();
    }

    /**
     * Añade el separador si ya había contenido.
     *
     * @param texto acumulador
     * @return el mismo acumulador
     */
    private static StringBuilder separar(StringBuilder texto) {
        return texto.length() == 0 ? texto : texto.append(" · ");
    }

    /**
     * Pone en mayúscula la primera letra.
     *
     * @param texto texto original
     * @return texto capitalizado
     */
    private static String capitalizar(String texto) {
        return texto.isEmpty() ? texto : Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }
}
