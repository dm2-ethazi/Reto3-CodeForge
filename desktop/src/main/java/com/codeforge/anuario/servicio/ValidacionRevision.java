/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Comprobaciones del dato pendiente antes de enviarlo.
 *
 * <p>Usa las mismas reglas y los mismos textos que el servidor, para avisar
 * mientras se escribe en lugar de esperar un rechazo. El servidor sigue siendo
 * el único validador: esto es una comodidad de la ventana.</p>
 */
public final class ValidacionRevision {

    /** Casas admitidas por el modelo. */
    private static final List<String> CASAS =
            List.of("Gryffindor", "Slytherin", "Ravenclaw", "Hufflepuff", "Sin casa");

    /** Roles admitidos por el modelo. */
    private static final List<String> ROLES = List.of("Estudiante", "Profesor", "Personal");

    /** Mensaje si el nombre no vale. */
    private static final String MENSAJE_NOMBRE =
            "El nombre es obligatorio y debe tener entre 2 y 80 caracteres.";

    /** Mensaje si la casa no vale. */
    private static final String MENSAJE_CASA =
            "Casa no válida: usa Gryffindor, Slytherin, Ravenclaw, Hufflepuff o Sin casa.";

    /** Mensaje si el rol no vale. */
    private static final String MENSAJE_ROL = "Rol no válido: usa Estudiante, Profesor o Personal.";

    /** Mensaje si el año no vale. */
    private static final String MENSAJE_ANIO = "El año de nacimiento debe estar entre 1000 y 2026.";

    /** Especies admitidas, en castellano como las guarda el servidor. */
    private static final List<String> ESPECIES = List.of(
            "Humano", "Medio humano", "Medio gigante", "Gigante", "Fantasma",
            "Elfo doméstico", "Duende", "Centauro", "Hombre lobo", "Vampiro",
            "Veela", "Medio veela", "Dementor", "Poltergeist", "Ogro", "Trol",
            "Sirena", "Desconocido");

    /** Países admitidos, los mismos que acepta el servidor. */
    private static final List<String> PAISES = List.of(
            "Reino Unido", "Irlanda", "Estados Unidos", "Francia", "Alemania",
            "Bulgaria", "Rumanía", "Egipto", "Grecia", "Italia", "España",
            "Portugal", "Australia", "Nueva Zelanda", "Canadá", "India", "Japón",
            "China", "Brasil", "México", "Argentina", "Sudáfrica", "Noruega",
            "Suecia", "Suiza", "Austria", "Bélgica", "Países Bajos", "Polonia",
            "Rusia", "Turquía");

    /** Mensaje si la fecha no está en formato ISO. */
    private static final String MENSAJE_FECHA =
            "La fecha de nacimiento debe escribirse como aaaa-mm-dd.";

    /** Mensaje si el país no está en la lista. */
    private static final String MENSAJE_PAIS =
            "País no válido: usa uno de los países admitidos, por ejemplo Reino Unido.";

    /** Mensaje si la longitud de la varita no vale. */
    private static final String MENSAJE_LONGITUD =
            "La longitud de la varita debe estar entre 10 y 40 cm.";

    /**
     * Valor canónico que se enviará, o el mensaje de error.
     *
     * @param valor texto que se manda al servidor
     * @param error mensaje para el usuario, o {@code null} si vale
     */
    public record Resultado(String valor, String error) {

        /**
         * Indica si el valor se puede enviar.
         *
         * @return {@code true} si no hay error
         */
        public boolean valido() {
            return error == null;
        }
    }

    /** Utilidad estática: no se instancia. */
    private ValidacionRevision() {
    }

    /**
     * Valida un texto revisado para un campo pendiente.
     *
     * @param campo nombre del campo en la API ({@code casa}, {@code anioNacimiento}…)
     * @param texto lo escrito por la persona, puede ser nulo
     * @return valor canónico o el mensaje que se muestra en el diálogo
     */
    public static Resultado validar(String campo, String texto) {
        String valor = texto == null ? "" : texto.trim();
        switch (campo == null ? "" : campo) {
            case "nombre":
                return valor.length() < 2 || valor.length() > 80 ? fallo(MENSAJE_NOMBRE) : ok(valor);
            case "casa":
                for (String casa : CASAS) {
                    if (casa.equalsIgnoreCase(valor)) {
                        return ok(casa);
                    }
                }
                return fallo(MENSAJE_CASA);
            case "rol":
                for (String rol : ROLES) {
                    if (rol.equalsIgnoreCase(valor)) {
                        return ok(rol);
                    }
                }
                return fallo(MENSAJE_ROL);
            case "anioNacimiento":
                return validarAnio(valor);
            case "especie":
                for (String especie : ESPECIES) {
                    if (especie.equalsIgnoreCase(valor)) {
                        return ok(especie);
                    }
                }
                return fallo("Especie no válida: usa una de las admitidas, por ejemplo Humano.");
            case "fechaNacimiento":
                if (valor.isEmpty()) {
                    return ok("");
                }
                try {
                    return ok(LocalDate.parse(valor).toString());
                } catch (DateTimeParseException excepcion) {
                    return fallo(MENSAJE_FECHA);
                }
            case "lugarNacimiento":
                return valor.length() > 120
                        ? fallo("El lugar de nacimiento no puede superar los 120 caracteres.")
                        : ok(valor);
            case "paisNacimiento":
                for (String pais : PAISES) {
                    if (pais.equalsIgnoreCase(valor)) {
                        return ok(pais);
                    }
                }
                return fallo(MENSAJE_PAIS);
            case "alias":
                if (valor.isEmpty()) {
                    return fallo("El alias no puede estar vacío.");
                }
                return valor.length() > 60
                        ? fallo("Cada alias puede tener 60 caracteres como máximo.")
                        : ok(valor);
            case "varitaMadera":
                return valor.length() > 40
                        ? fallo("La madera de la varita no puede superar los 40 caracteres.")
                        : ok(valor);
            case "varitaNucleo":
                return valor.length() > 60
                        ? fallo("El núcleo de la varita no puede superar los 60 caracteres.")
                        : ok(valor);
            case "varitaLongitudCm":
                return validarLongitud(valor);
            case "origenId":
                try {
                    UUID.fromString(valor);
                    return ok(valor);
                } catch (IllegalArgumentException excepcion) {
                    return fallo("El identificador de origen debe ser un UUID.");
                }
            default:
                return ok(valor);
        }
    }

    /**
     * Valida y canoniza el año de nacimiento; vacío lo deja sin dato.
     *
     * @param valor texto del campo
     * @return año canónico o el mensaje de error
     */
    private static Resultado validarAnio(String valor) {
        if (valor.isEmpty()) {
            return ok("");
        }
        // PotterDB mezcla fechas y rangos: «1 September 1883» o «Between 1883
        // and 1884». El campo guarda un año, así que se leen las cifras.
        Set<String> anios = new TreeSet<>();
        for (String trozo : valor.split("[^0-9]+")) {
            if (trozo.length() == 4) {
                int numero = Integer.parseInt(trozo);
                if (numero >= 1000 && numero <= 2026) {
                    anios.add(trozo);
                }
            }
        }
        if (anios.size() == 1) {
            return ok(anios.iterator().next());
        }
        if (anios.size() > 1) {
            return fallo("Este campo guarda un solo año. Escribe uno, por ejemplo "
                    + anios.iterator().next()
                    + ", o pulsa «Mantener los elegidos» para guardar la propuesta.");
        }
        return fallo(MENSAJE_ANIO);
    }

    /**
     * Valida y canoniza la longitud de la varita con un decimal.
     *
     * @param valor texto del campo
     * @return longitud canónica o el mensaje de error
     */
    private static Resultado validarLongitud(String valor) {
        try {
            double numero = Double.parseDouble(valor.replace(',', '.'));
            if (numero < 10 || numero > 40) {
                return fallo(MENSAJE_LONGITUD);
            }
            return ok(String.format(Locale.ROOT, "%.1f", numero));
        } catch (NumberFormatException excepcion) {
            return fallo(MENSAJE_LONGITUD);
        }
    }

    /**
     * Resultado válido.
     *
     * @param valor valor canónico
     * @return resultado sin error
     */
    private static Resultado ok(String valor) {
        return new Resultado(valor, null);
    }

    /**
     * Resultado con error.
     *
     * @param error mensaje para el usuario
     * @return resultado sin valor
     */
    private static Resultado fallo(String error) {
        return new Resultado(null, error);
    }
}
