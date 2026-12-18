/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Página del listado del anuario.
 *
 * <p>Los nombres de los campos son los del contrato: {@code pagina} es la
 * página devuelta, {@code paginas} el total y {@code elementos} las filas.</p>
 *
 * @param total     fichas que cumplen el filtro
 * @param pagina    página devuelta
 * @param tamano    fichas por página
 * @param paginas   número total de páginas
 * @param elementos filas de esta página
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PaginaPersonajes(int total, int pagina, int tamano, int paginas, List<PersonajeResumen> elementos) {

    /**
     * Normaliza la lista de filas.
     */
    public PaginaPersonajes {
        elementos = elementos == null ? List.of() : List.copyOf(elementos);
    }

    /**
     * Indica si hay una página anterior.
     *
     * @return {@code true} si {@code pagina} es mayor que 1
     */
    public boolean hayAnterior() {
        return pagina > 1;
    }

    /**
     * Indica si hay una página siguiente.
     *
     * @return {@code true} si quedan páginas por delante
     */
    public boolean haySiguiente() {
        return pagina < paginas;
    }
}
