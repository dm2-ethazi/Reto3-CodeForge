/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

/**
 * Petición de importación desde PotterDB.
 *
 * <p>El contrato limita la importación a una ficha concreta o a una búsqueda
 * acotada; nunca se vuelca el catálogo entero. Si se envía un {@code slug}, el
 * servidor ignora la búsqueda y reimporta esa ficha.</p>
 *
 * @param slug          ficha concreta de PotterDB, puede ser nula
 * @param busqueda      texto de búsqueda, puede ser nulo
 * @param casa          casa con la que sembrar los resultados, puede ser nula
 * @param maximo        fichas como máximo, entre 1 y 20
 * @param forzarOrigen  si se sobrescribe lo editado a mano
 */
public record ImportacionSolicitud(String slug, String busqueda, Casa casa, int maximo, boolean forzarOrigen) {

    /** Máximo que admite el servidor. */
    public static final int MAXIMO_PERMITIDO = 20;

    /**
     * Valida el máximo permitido.
     *
     * @throws IllegalArgumentException si el máximo se sale del rango
     */
    public ImportacionSolicitud {
        if (maximo < 1 || maximo > MAXIMO_PERMITIDO) {
            throw new IllegalArgumentException("El máximo debe estar entre 1 y " + MAXIMO_PERMITIDO + ".");
        }
        slug = slug == null || slug.isBlank() ? null : slug.trim();
        busqueda = busqueda == null || busqueda.isBlank() ? null : busqueda.trim();
    }

    /**
     * Búsqueda por texto sin forzar.
     *
     * @param busqueda texto a buscar
     * @param casa     casa de destino, puede ser nula
     * @param maximo   fichas como máximo
     * @return solicitud lista para enviar
     */
    public static ImportacionSolicitud buscando(String busqueda, Casa casa, int maximo) {
        return new ImportacionSolicitud(null, busqueda, casa, maximo, false);
    }

    /**
     * Importación de una ficha concreta.
     *
     * @param slug ficha elegida entre los candidatos
     * @return solicitud lista para enviar
     */
    public static ImportacionSolicitud ficha(String slug) {
        return new ImportacionSolicitud(slug, null, null, 1, false);
    }
}
