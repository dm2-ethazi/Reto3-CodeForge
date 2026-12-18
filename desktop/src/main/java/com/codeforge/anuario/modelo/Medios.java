/**
 * @author Alain
 */
package com.codeforge.anuario.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Referencias de los medios de una ficha.
 *
 * <p>No son URLs completas: el servidor guarda la huella y publica el binario
 * en {@code /media/{sha256}}. La interfaz resuelve esa ruta contra la base de
 * la API y usa la miniatura para las rejillas.</p>
 *
 * @param retrato      retrato principal
 * @param video        vídeo de presentación
 * @param autorretrato autorretrato dibujado o grabado por el personaje
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Medios(String retrato, String video, String autorretrato) {

    /** Medios vacíos, para fichas sin material. */
    public static final Medios VACIOS = new Medios(null, null, null);

    /**
     * Foto que se enseña de la ficha.
     *
     * <p>La subida a mano manda: quien cambia el retrato espera verlo en la
     * ficha y en el listado aunque la importación haya traído otro.</p>
     *
     * @return referencia {@code /media/{sha256}}, o {@code null} si no hay
     */
    public String foto() {
        return autorretrato == null || autorretrato.isBlank() ? retrato : autorretrato;
    }

    /**
     * Sustituye un valor ausente por {@link #VACIOS}.
     *
     * @param medios medios leídos, puede ser nulo
     * @return medios utilizables
     */
    public static Medios oVacios(Medios medios) {
        return medios == null ? VACIOS : medios;
    }

    /**
     * Indica si hay algún medio asociado.
     *
     * @return {@code true} si al menos una referencia existe
     */
    public boolean hayAlguno() {
        return retrato != null || video != null || autorretrato != null;
    }
}
