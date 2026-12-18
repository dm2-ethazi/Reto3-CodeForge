/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.List;

/**
 * Sobre {@code .anu}: el catálogo completo en MessagePack.
 *
 * <p>No es un formato propio. Son cinco claves —{@code version},
 * {@code generadoEn}, {@code total}, {@code personajes} y {@code sha256}— en un
 * mapa MessagePack estándar, de modo que cualquier herramienta puede leerlo. El
 * cliente lo usa para consultar el anuario sin conexión y comprueba la huella
 * antes de fiarse de lo leído.</p>
 *
 * @param version    versión del formato
 * @param generadoEn cuándo se generó
 * @param total      fichas incluidas
 * @param personajes resúmenes del catálogo
 * @param sha256     huella del contenido, sin contar este campo
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SobreAnuario(
        int version,
        Instant generadoEn,
        int total,
        List<PersonajeResumen> personajes,
        String sha256) {

    /**
     * Normaliza la lista de personajes.
     */
    public SobreAnuario {
        personajes = personajes == null ? List.of() : List.copyOf(personajes);
    }

    /**
     * Indica si la huella declarada es la calculada sobre el archivo.
     *
     * @param calculada huella SHA-256 del archivo leído
     * @return {@code true} si coinciden
     */
    public boolean huellaCoincide(String calculada) {
        return sha256 != null && sha256.equalsIgnoreCase(calculada);
    }

    /**
     * Nombre del archivo con el que se guarda.
     *
     * @return {@code anuario.anu}
     */
    public static String nombreArchivo() {
        return "anuario.anu";
    }
}
