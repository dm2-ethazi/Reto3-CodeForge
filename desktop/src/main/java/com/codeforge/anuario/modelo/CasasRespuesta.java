/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Recuento de fichas por casa que publica {@code GET /casas}.
 *
 * <p>Alimenta los contadores de los filtros. Solo aparecen las casas que tienen
 * fichas, así que la interfaz completa la lista con las del dominio.</p>
 *
 * @param casas recuentos devueltos por el servidor
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CasasRespuesta(List<TotalCasa> casas) {

    /**
     * Normaliza la lista para que nunca sea nula.
     */
    public CasasRespuesta {
        casas = casas == null ? List.of() : List.copyOf(casas);
    }

    /**
     * Fichas de una casa concreta.
     *
     * @param casa casa buscada
     * @return total registrado, o 0 si no aparece
     */
    public int totalDe(Casa casa) {
        return casas.stream()
                .filter(total -> total.casa() == casa)
                .mapToInt(TotalCasa::total)
                .findFirst()
                .orElse(0);
    }

    /**
     * Recuento de una casa.
     *
     * @param casa  casa contada
     * @param total fichas registradas
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TotalCasa(Casa casa, int total) {
    }
}
