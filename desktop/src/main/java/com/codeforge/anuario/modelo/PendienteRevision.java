/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.UUID;

/**
 * Dato dudoso de una importación pendiente de revisión humana.
 *
 * <p>PotterDB entrega valores que no encajan en el modelo: un alias demasiado
 * largo, un año fuera de rango o una casa desconocida. El servidor guarda la
 * ficha con el valor seguro y deja el original aquí, junto con la propuesta y
 * el motivo, para que una persona decida.</p>
 *
 * @param id              identificador del pendiente
 * @param campo           campo de la ficha al que se refiere
 * @param valorOrigen     valor tal y como llegó de PotterDB
 * @param valorPropuesto  valor que propone el normalizador, puede ser nulo
 * @param motivo          por qué no se pudo normalizar sin dudas
 * @param sugerencias     valores admitidos para el campo
 * @param estado          {@code PENDIENTE}, {@code ACEPTADO} o {@code DESCARTADO}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PendienteRevision(
        UUID id,
        String campo,
        String valorOrigen,
        String valorPropuesto,
        String motivo,
        List<String> sugerencias,
        String estado) {

    /**
     * Normaliza la lista de sugerencias.
     */
    public PendienteRevision {
        sugerencias = sugerencias == null ? List.of() : List.copyOf(sugerencias);
    }
}
