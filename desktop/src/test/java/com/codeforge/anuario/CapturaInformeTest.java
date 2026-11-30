package com.codeforge.anuario;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.InformeAnuario;
import com.codeforge.anuario.servicio.InformeServicio;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Captura del informe PDF para revisarlo a ojo.
 *
 * <p>Se compone con el catálogo real de la entrega —nueve fichas, cinco casas y
 * ocho roles— y se escribe en {@code target/capturas/informe.pdf}. La prueba
 * solo se ejecuta con {@code -Danuario.captura=true} para no ensuciar la
 * verificación normal.</p>
 */
@EnabledIfSystemProperty(named = "anuario.captura", matches = "true")
class CapturaInformeTest {

    /**
     * Escribe el informe en la carpeta de capturas.
     *
     * @throws Exception si la plantilla no compila o el archivo no se escribe
     */
    @Test
    void escribeElInformeEnLaCarpetaDeCapturas() throws Exception {
        InformeAnuario informe = new InformeAnuario(
                Instant.parse("2026-11-30T11:21:00Z"),
                9,
                List.of(new InformeAnuario.TotalCasa(Casa.GRYFFINDOR, 3),
                        new InformeAnuario.TotalCasa(Casa.SLYTHERIN, 1),
                        new InformeAnuario.TotalCasa(Casa.RAVENCLAW, 1),
                        new InformeAnuario.TotalCasa(Casa.HUFFLEPUFF, 1),
                        new InformeAnuario.TotalCasa(Casa.SIN_CASA, 3)),
                List.of(new InformeAnuario.TotalRol("Director", 1),
                        new InformeAnuario.TotalRol("Elfo doméstico", 1),
                        new InformeAnuario.TotalRol("Head of British Auror Office (formerly)", 1),
                        new InformeAnuario.TotalRol("Practicante", 1),
                        new InformeAnuario.TotalRol("Estudiante", 1),
                        new InformeAnuario.TotalRol("Profesora de Transformaciones", 1),
                        new InformeAnuario.TotalRol("Magizoólogo", 1),
                        new InformeAnuario.TotalRol("Profesor de Pociones", 1)),
                0, 2, 0, 0, 4);

        byte[] pdf = new InformeServicio().pdf(informe,
                "https://anuario-api.tailcfa8c2.ts.net/api/v1");
        Path destino = Path.of("target", "capturas", "informe.pdf");
        Files.createDirectories(destino.getParent());
        Files.write(destino, pdf);

        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
        assertTrue(Files.size(destino) > 5000,
                "informe.pdf con " + Files.size(destino) + " bytes");
    }
}
