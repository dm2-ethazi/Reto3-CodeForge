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

    /** Configuración regional de la interfaz. */
    private static final Locale ESPANOL = Locale.forLanguageTag("es-ES");

    /** Fecha corta: {@code 26 nov 2026}. */
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("d MMM yyyy", ESPANOL);

    /** Fecha y hora: {@code 26 nov 2026 · 12:03}. */
    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", ESPANOL);

    /** Hora suelta: {@code 12:03}. */
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm", ESPANOL);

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
        return cuando == null ? "—" : FECHA.format(cuando.atZone(ZONA));
    }

    /**
     * Fecha con hora.
     *
     * @param cuando instante a formatear, puede ser nulo
     * @return fecha y hora legibles o un guion
     */
    public static String fechaHora(Instant cuando) {
        return cuando == null ? "—" : FECHA_HORA.format(cuando.atZone(ZONA));
    }

    /**
     * Hora del día.
     *
     * @param cuando instante a formatear, puede ser nulo
     * @return hora con minutos o un guion
     */
    public static String hora(Instant cuando) {
        return cuando == null ? "—" : HORA.format(cuando.atZone(ZONA));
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
                : String.format(ESPANOL, "%.1f", centimetros);
        return numero + " cm";
    }

    /**
     * Coordenada con seis decimales y coma.
     *
     * @param grados valor de latitud o longitud
     * @return texto como {@code 40,416800}
     */
    public static String coordenada(double grados) {
        return String.format(ESPANOL, "%.6f", grados);
    }

    /**
     * Recuento de fichas con plural correcto.
     *
     * @param total número de fichas
     * @return texto como {@code 1 ficha} o {@code 6 fichas}
     */
    public static String fichas(int total) {
        return total + (total == 1 ? " ficha" : " fichas");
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
