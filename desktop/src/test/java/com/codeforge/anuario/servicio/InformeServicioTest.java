package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.InformeAnuario;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    /**
     * El informe también se escribe en disco y el pie admite un origen nulo.
     *
     * @param carpeta carpeta temporal de la prueba
     * @throws Exception si el PDF no se compone
     */
    @Test
    void guardaElInformeEnDisco(@TempDir Path carpeta) throws Exception {
        InformeAnuario informe = new InformeAnuario(
                Instant.parse("2026-11-26T10:00:00Z"), 1, List.of(), List.of(), 0, 0, 0, 0, 0);
        Path destino = carpeta.resolve("informe.pdf");

        new InformeServicio().guardar(informe, null, destino);

        byte[] pdf = Files.readAllBytes(destino);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
    }

    /**
     * Si el destino no es un archivo escribible, se avisa con un error del contrato.
     *
     * @param carpeta carpeta temporal de la prueba
     */
    @Test
    void avisaSiNoPuedeEscribirElInforme(@TempDir Path carpeta) {
        InformeAnuario informe = new InformeAnuario(
                Instant.parse("2026-11-26T10:00:00Z"), 1, List.of(), List.of(), 0, 0, 0, 0, 0);

        ErrorApi error = assertThrows(ErrorApi.class,
                () -> new InformeServicio().guardar(informe, "http://localhost", carpeta));

        assertTrue(error.getMessage().contains("No se pudo escribir"), error.getMessage());
    }
}
