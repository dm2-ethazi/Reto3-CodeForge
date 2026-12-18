/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

/**
 * Filtros activos del listado.
 *
 * <p>El tamaño máximo que admite el servidor es 100; el listado usa 20, que es
 * el valor por defecto del contrato. Los campos nulos o en blanco no se envían,
 * de modo que la consulta queda limpia y cacheable.</p>
 *
 * @param q      búsqueda por nombre, alias y descripción
 * @param casa   casa concreta, o {@code null} para todas
 * @param rol    rol exacto, o {@code null} para todos
 * @param orden  criterio de ordenación
 * @param pagina página solicitada, empieza en 1
 * @param tamano fichas por página
 */
public record FiltroPersonajes(String q, Casa casa, String rol, Orden orden, int pagina, int tamano) {

    /** Fichas por página del listado. */
    public static final int TAMANO_POR_DEFECTO = 20;

    /**
     * Normaliza el filtro.
     *
     * @throws IllegalArgumentException si la página o el tamaño no son válidos
     */
    public FiltroPersonajes {
        if (pagina < 1) {
            throw new IllegalArgumentException("La página empieza en 1.");
        }
        if (tamano < 1 || tamano > 100) {
            throw new IllegalArgumentException("El tamaño debe estar entre 1 y 100.");
        }
        q = q == null || q.isBlank() ? null : q.trim();
        rol = rol == null || rol.isBlank() ? null : rol.trim();
        orden = orden == null ? Orden.NOMBRE : orden;
    }

    /**
     * Primer página sin filtros.
     *
     * @return filtro inicial del anuario
     */
    public static FiltroPersonajes inicial() {
        return new FiltroPersonajes(null, null, null, Orden.NOMBRE, 1, TAMANO_POR_DEFECTO);
    }

    /**
     * Copia el filtro en otra página.
     *
     * @param nueva página destino
     * @return filtro equivalente en esa página
     */
    public FiltroPersonajes enPagina(int nueva) {
        return new FiltroPersonajes(q, casa, rol, orden, nueva, tamano);
    }
}
