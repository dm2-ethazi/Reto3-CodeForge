package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Informe de una importación de PotterDB.
 *
 * <p>El servidor cuenta qué entró, qué se actualizó y qué se conservó. Cuando
 * la búsqueda devuelve varias coincidencias no importa ninguna: devuelve
 * {@code candidatos} para que el usuario elija una.</p>
 *
 * @param importados    fichas nuevas
 * @param actualizados  fichas existentes reimportadas
 * @param conservados   fichas existentes que se han dejado como estaban
 * @param reutilizados  medios que ya estaban en el almacén
 * @param descartados   registros que no pasaron la validación
 * @param origen        fuente de la importación
 * @param candidatos    coincidencias pendientes de elegir, o {@code null}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportacionResultado(
        int importados,
        int actualizados,
        int conservados,
        int reutilizados,
        int descartados,
        String origen,
        List<Candidato> candidatos) {

    /**
     * Normaliza la lista de candidatos.
     */
    public ImportacionResultado {
        candidatos = candidatos == null ? List.of() : List.copyOf(candidatos);
    }

    /**
     * Indica si hay que elegir una coincidencia.
     *
     * @return {@code true} si el servidor devolvió candidatos
     */
    public boolean hayCandidatos() {
        return !candidatos.isEmpty();
    }

    /**
     * Resumen de una línea con los contadores distintos de cero.
     *
     * @return texto como {@code 2 importados · 1 actualizado}
     */
    public String resumen() {
        StringBuilder texto = new StringBuilder();
        anadir(texto, importados, "importado", "importados");
        anadir(texto, actualizados, "actualizado", "actualizados");
        anadir(texto, conservados, "conservado", "conservados");
        anadir(texto, reutilizados, "medio reutilizado", "medios reutilizados");
        anadir(texto, descartados, "descartado", "descartados");
        return texto.length() == 0 ? "Sin cambios." : texto.toString();
    }

    /**
     * Añade un contador si no es cero.
     *
     * @param texto    acumulador
     * @param total    valor del contador
     * @param singular etiqueta en singular
     * @param plural   etiqueta en plural
     */
    private static void anadir(StringBuilder texto, int total, String singular, String plural) {
        if (total == 0) {
            return;
        }
        if (texto.length() > 0) {
            texto.append(" · ");
        }
        texto.append(total).append(' ').append(total == 1 ? singular : plural);
    }

    /**
     * Coincidencia de PotterDB pendiente de elegir.
     *
     * @param slug   identificador en PotterDB
     * @param nombre nombre de la ficha
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Candidato(String slug, String nombre) {

        /**
         * Texto del listado.
         *
         * @return nombre y slug
         */
        @Override
        public String toString() {
            return nombre + "  ·  " + slug;
        }
    }
}
