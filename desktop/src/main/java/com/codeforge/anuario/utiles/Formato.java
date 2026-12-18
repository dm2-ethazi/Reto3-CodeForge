/**
 * @author Alain
 */
package com.codeforge.anuario.utiles;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Formatos de presentación en castellano.
 *
 * <p>Concentra las decisiones que, repetidas en cada controlador, acaban
 * dando fechas y medidas distintas en cada pantalla: mes abreviado en
 * minúscula, coma decimal, guion para lo que falta y plurales correctos.</p>
 */
public final class Formato {

    /**
     * Configuración regional del idioma activo.
     *
     * <p>Antes era fija en castellano; ahora sigue al idioma de la interfaz,
     * así que las fechas cambian de {@code 26 nov 2026} a {@code 26 Nov 2026}
     * al pasar al inglés.</p>
     *
     * @return locale con el que se formatean fechas y números
     */
    private static Locale locale() {
        return I18n.idioma().locale();
    }

    /** Fecha corta del idioma activo. */
    private static DateTimeFormatter fecha() {
        return DateTimeFormatter.ofPattern("d MMM yyyy", locale());
    }

    /** Fecha y hora del idioma activo. */
    private static DateTimeFormatter fechaHora() {
        return DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", locale());
    }

    /** Hora del idioma activo. */
    private static DateTimeFormatter hora() {
        return DateTimeFormatter.ofPattern("HH:mm", locale());
    }

    /** Zona del equipo, que es la que espera quien usa la aplicación. */
    private static final ZoneId ZONA = ZoneId.systemDefault();

    /** Utilidad estática: no se instancia. */
    private Formato() {
    }

    /**
     * Fecha corta.
     *
     * @param cuando instante a formatear, puede ser nulo
     * @return fecha legible o un guion
     */
    public static String fecha(Instant cuando) {
        return cuando == null ? "—" : fecha().format(cuando.atZone(ZONA));
    }

    /**
     * Fecha con hora.
     *
     * @param cuando instante a formatear, puede ser nulo
     * @return fecha y hora legibles o un guion
     */
    public static String fechaHora(Instant cuando) {
        return cuando == null ? "—" : fechaHora().format(cuando.atZone(ZONA));
    }

    /**
     * Hora del día.
     *
     * @param cuando instante a formatear, puede ser nulo
     * @return hora con minutos o un guion
     */
    public static String hora(Instant cuando) {
        return cuando == null ? "—" : hora().format(cuando.atZone(ZONA));
    }

    /**
     * Longitud de una varita.
     *
     * @param centimetros medida en centímetros, puede ser nula
     * @return texto como {@code 38 cm} o {@code 38,5 cm}
     */
    public static String centimetros(Double centimetros) {
        if (centimetros == null) {
            return "—";
        }
        String numero = centimetros == Math.rint(centimetros)
                ? String.valueOf(centimetros.intValue())
                : String.format(locale(), "%.1f", centimetros);
        return numero + " cm";
    }

    /**
     * Coordenada con seis decimales y coma.
     *
     * @param grados valor de latitud o longitud
     * @return texto como {@code 40,416800}
     */
    public static String coordenada(double grados) {
        return String.format(locale(), "%.6f", grados);
    }

    /**
     * Recuento de fichas con plural correcto.
     *
     * @param total número de fichas
     * @return texto como {@code 1 ficha} o {@code 6 fichas}
     */
    public static String fichas(int total) {
        return I18n.t(total == 1 ? "formato.ficha" : "formato.fichas", total);
    }

    /**
     * Iniciales de un nombre, para el retrato de respaldo.
     *
     * @param nombre nombre completo
     * @return hasta dos iniciales en mayúscula
     */
    public static String iniciales(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            return "?";
        }
        String[] partes = nombre.trim().split("\\s+");
        StringBuilder iniciales = new StringBuilder();
        for (String parte : partes) {
            if (iniciales.length() == 2) {
                break;
            }
            iniciales.append(Character.toUpperCase(parte.charAt(0)));
        }
        return iniciales.toString();
    }

    /**
     * Sustituye un texto vacío por un guion.
     *
     * @param texto texto original, puede ser nulo
     * @return el texto o {@code —}
     */
    public static String oGuion(String texto) {
        return texto == null || texto.isBlank() ? "—" : texto;
    }
}
