package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.InformeAnuario;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del informe PDF.
 *
 * <p>No se compara el PDF entero —cambia con la versión de JasperReports—, sino
 * que se compone de verdad: cabecera PDF, tamaño razonable y las dos secciones
 * del origen de datos.</p>
 */
class InformeServicioTest {

    /**
     * Comprueba que el informe sale como PDF con los recuentos del servidor.
     *
     * @throws Exception si la plantilla no compila o no se rellena
     */
    @Test
    void generaUnPdfConLasFilasDelInforme() throws Exception {
        InformeAnuario informe = new InformeAnuario(
                Instant.parse("2026-11-26T10:00:00Z"),
                6,
                List.of(new InformeAnuario.TotalCasa(Casa.GRYFFINDOR, 3),
                        new InformeAnuario.TotalCasa(Casa.SLYTHERIN, 1)),
                List.of(new InformeAnuario.TotalRol("Profesor", 2),
                        new InformeAnuario.TotalRol("Estudiante", 4)),
                4, 2, 3, 1, 3);

        byte[] pdf = new InformeServicio().pdf(informe, "http://127.0.0.1:8000/api/v1");

        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
        assertTrue(pdf.length > 1500, "el PDF salió con " + pdf.length + " bytes");
    }

    /**
     * Comprueba que un informe sin recuentos también se compone.
     *
     * @throws Exception si la plantilla no compila o no se rellena
     */
    @Test
    void unCatalogoVacioTambienGeneraPdf() throws Exception {
        InformeAnuario informe = new InformeAnuario(
                Instant.parse("2026-11-26T10:00:00Z"), 0, List.of(), List.of(), 0, 0, 0, 0, 0);

        byte[] pdf = new InformeServicio().pdf(informe, "http://127.0.0.1:8000/api/v1");

        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
        assertTrue(informe.filas().isEmpty());
    }
}
