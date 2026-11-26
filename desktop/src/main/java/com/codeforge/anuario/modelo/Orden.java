package com.codeforge.anuario.modelo;

/**
 * Criterios de ordenación que acepta {@code GET /characters}.
 *
 * <p>El parámetro {@code orden} es una lista cerrada: el servidor rechaza
 * cualquier otro valor con {@code VALIDACION}. Aquí se guarda el texto exacto
 * del contrato junto a la etiqueta que ve el usuario.</p>
 */
public enum Orden {

    /** Alfabético ascendente. */
    NOMBRE("nombre", "Nombre · A–Z"),

    /** Alfabético descendente. */
    NOMBRE_DESCENDENTE("-nombre", "Nombre · Z–A"),

    /** Agrupado por casa, ascendente. */
    CASA("casa", "Casa · A–Z"),

    /** Agrupado por casa, descendente. */
    CASA_DESCENDENTE("-casa", "Casa · Z–A"),

    /** Última modificación, de más antigua a más reciente. */
    ACTUALIZADO("actualizado", "Actualizado · antiguo primero"),

    /** Última modificación, de más reciente a más antigua. */
    RECIENTE("reciente", "Actualizado · reciente primero");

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
     * @return etiqueta en castellano
     */
    public String etiqueta() {
        return etiqueta;
    }

    /**
     * Representación en el desplegable.
     *
     * @return etiqueta legible
     */
    @Override
    public String toString() {
        return etiqueta;
    }
}
