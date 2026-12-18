/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.codeforge.anuario.utiles.I18n;

/**
 * Criterios de ordenación que acepta {@code GET /characters}.
 *
 * <p>El parámetro {@code orden} es una lista cerrada: el servidor rechaza
 * cualquier otro valor con {@code VALIDACION}. Aquí se guarda el texto exacto
 * del contrato junto a la etiqueta que ve el usuario.</p>
 */
public enum Orden {

    /** Alfabético ascendente. */
    NOMBRE("nombre", "orden.nombre"),

    /** Alfabético descendente. */
    NOMBRE_DESCENDENTE("-nombre", "orden.nombreDesc"),

    /** Agrupado por casa, ascendente. */
    CASA("casa", "orden.casa"),

    /** Agrupado por casa, descendente. */
    CASA_DESCENDENTE("-casa", "orden.casaDesc"),

    /** Última modificación, de más antigua a más reciente. */
    ACTUALIZADO("actualizado", "orden.antiguo"),

    /** Última modificación, de más reciente a más antigua. */
    RECIENTE("reciente", "orden.reciente");

    private final String parametro;
    private final String etiqueta;

    Orden(String parametro, String etiqueta) {
        this.parametro = parametro;
        this.etiqueta = etiqueta;
    }

    /**
     * Valor que se envía en la consulta.
     *
     * @return texto del contrato
     */
    public String parametro() {
        return parametro;
    }

    /**
     * Texto del desplegable.
     *
     * @return etiqueta en el idioma activo
     */
    public String etiqueta() {
        return I18n.t(etiqueta);
    }

    /**
     * Representación en el desplegable.
     *
     * @return etiqueta legible en el idioma activo
     */
    @Override
    public String toString() {
        return etiqueta();
    }
}
