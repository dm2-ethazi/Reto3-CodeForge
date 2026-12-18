/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Fila del listado del anuario.
 *
 * <p>Es lo justo para pintar la rejilla: identidad, casa, rol, alias y la
 * referencia del retrato. La ficha completa se pide aparte con el
 * identificador.</p>
 *
 * @param id           identificador estable
 * @param slug         clave legible usada por el XML y el CSV
 * @param nombre       nombre completo
 * @param casa         casa a la que pertenece
 * @param rol          cargo o papel, puede ser nulo
 * @param alias        otras formas de nombrarlo
 * @param retrato      referencia {@code /media/{sha256}}, o {@code null}
 * @param actualizadoEn último cambio registrado
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PersonajeResumen(
        UUID id,
        String slug,
        String nombre,
        Casa casa,
        String rol,
        List<String> alias,
        String retrato,
        Instant actualizadoEn) {

    /**
     * Normaliza la lista de alias.
     *
     * @throws IllegalArgumentException si falta el identificador o el nombre
     */
    public PersonajeResumen {
        if (id == null) {
            throw new IllegalArgumentException("La fila del listado no trae identificador.");
        }
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("La fila del listado no trae nombre.");
        }
        alias = alias == null ? List.of() : List.copyOf(alias);
        casa = casa == null ? Casa.SIN_CASA : casa;
    }

    /**
     * Alias en una sola línea.
     *
     * @return alias separados por comas, o cadena vacía
     */
    public String aliasComoTexto() {
        return String.join(", ", alias);
    }
}
