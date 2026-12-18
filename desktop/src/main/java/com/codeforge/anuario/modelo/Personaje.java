/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Ficha completa del anuario.
 *
 * <p>Es la unidad que comparten SQL, XML, CSV y el binario del contrato. La
 * lectura es pública; escribirla exige rol de auror o administración, algo que
 * decide siempre el servidor.</p>
 *
 * @param id              identificador estable
 * @param slug            clave legible
 * @param nombre          nombre completo
 * @param casa            casa del personaje
 * @param rol             cargo o papel
 * @param alias           otras formas de nombrarlo
 * @param varita          varita, puede faltar
 * @param ubicacionMuggle lugar favorito, puede faltar
 * @param especie         especie, si el origen la trae
 * @param genero          género en su forma canónica
 * @param linaje          linaje en su forma canónica
 * @param patronus        forma del patronus
 * @param animagus        forma de animago
 * @param fechaNacimiento fecha completa, si el origen la trae
 * @param lugarNacimiento lugar de nacimiento normalizado
 * @param paisNacimiento  país de nacimiento en su forma canónica
 * @param medios          referencias de retrato, vídeo y autorretrato
 * @param creadoEn        alta en el catálogo
 * @param actualizadoEn   último cambio
 * @param editorial       bloque editorial de BaseX, puede faltar
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Personaje(
        UUID id,
        String slug,
        String nombre,
        Casa casa,
        String rol,
        List<String> alias,
        Varita varita,
        UbicacionMuggle ubicacionMuggle,
        String especie,
        String genero,
        String linaje,
        String patronus,
        String animagus,
        LocalDate fechaNacimiento,
        String lugarNacimiento,
        String paisNacimiento,
        Medios medios,
        Instant creadoEn,
        Instant actualizadoEn,
        Editorial editorial) {

    /**
     * Normaliza lo que puede venir ausente.
     *
     * @throws IllegalArgumentException si falta el nombre
     */
    public Personaje {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("La ficha no trae nombre.");
        }
        alias = alias == null ? List.of() : List.copyOf(alias);
        casa = casa == null ? Casa.SIN_CASA : casa;
        medios = Medios.oVacios(medios);
    }

    /**
     * Indica si la ficha tiene bloque editorial con texto.
     *
     * @return {@code true} si hay biografía, citas, curiosidades o etiquetas
     */
    public boolean tieneEditorial() {
        return editorial != null && editorial.hayContenido();
    }
}
