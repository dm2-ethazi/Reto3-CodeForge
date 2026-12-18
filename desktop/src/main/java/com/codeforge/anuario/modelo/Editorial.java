/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.List;

/**
 * Contenido editorial de la ficha.
 *
 * <p>Vive en BaseX, no en PostgreSQL: por eso puede faltar aunque el personaje
 * exista, y por eso sus listas se leen como párrafos y no como columnas. El
 * servidor devuelve listas vacías cuando el documento aún no se ha redactado.</p>
 *
 * @param biografia        párrafos de biografía
 * @param citas            citas textuales
 * @param curiosidades     datos sueltos
 * @param etiquetas        palabras clave editoriales
 * @param revisionUsuario  quién revisó el texto por última vez
 * @param revisionFecha    cuándo se revisó
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Editorial(
        List<String> biografia,
        List<String> citas,
        List<String> curiosidades,
        List<String> etiquetas,
        String revisionUsuario,
        Instant revisionFecha) {

    /**
     * Normaliza las listas para que nunca sean nulas.
     */
    public Editorial {
        biografia = biografia == null ? List.of() : List.copyOf(biografia);
        citas = citas == null ? List.of() : List.copyOf(citas);
        curiosidades = curiosidades == null ? List.of() : List.copyOf(curiosidades);
        etiquetas = etiquetas == null ? List.of() : List.copyOf(etiquetas);
    }

    /**
     * Indica si hay texto que enseñar.
     *
     * @return {@code true} si alguna lista tiene contenido
     */
    public boolean hayContenido() {
        return !biografia.isEmpty() || !citas.isEmpty() || !curiosidades.isEmpty() || !etiquetas.isEmpty();
    }
}
