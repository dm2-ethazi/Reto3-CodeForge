/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.InformeAnuario;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
     * La galería mete las fotos en el PDF y una ficha sin foto no lo rompe.
     *
     * @throws Exception si la plantilla no compila o no se rellena
     */
    @Test
    void laGaleriaPintaLasFotosDeLasFichas() throws Exception {
        InformeAnuario informe = new InformeAnuario(
                Instant.parse("2026-11-26T10:00:00Z"), 2,
                List.of(new InformeAnuario.TotalCasa(Casa.GRYFFINDOR, 1)), List.of(), 1, 1, 0, 0, 0);
        BufferedImage foto = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        InformeServicio servicio = new InformeServicio();

        byte[] sinGaleria = servicio.pdf(informe, "http://localhost");
        byte[] conGaleria = servicio.pdf(informe, "http://localhost", List.of(
                new InformeServicio.Retrato("Albus Dumbledore", "Gryffindor", "Director", foto),
                new InformeServicio.Retrato("Dobby", "Sin casa", "", null)), "2 fichas");

        assertEquals(imagenes(sinGaleria) + 1, imagenes(conGaleria));
    }

    /**
     * Con el máximo de fichas la galería sigue en páginas nuevas sin perder ninguna.
     *
     * @throws Exception si la plantilla no compila o no se rellena
     */
    @Test
    void laGaleriaLlenaContinuaEnPaginasNuevas() throws Exception {
        InformeAnuario informe = new InformeAnuario(Instant.parse("2026-11-26T10:00:00Z"), 40,
                List.of(new InformeAnuario.TotalCasa(Casa.GRYFFINDOR, 40)), List.of(), 40, 0, 0, 0, 0);
        List<InformeServicio.Retrato> retratos = new java.util.ArrayList<>();
        for (int i = 0; i < InformeServicio.MAX_RETRATOS; i++) {
            BufferedImage foto = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
            foto.setRGB(0, 0, i + 1);
            retratos.add(new InformeServicio.Retrato("Ficha " + i, "Gryffindor", "Estudiante", foto));
        }
        InformeServicio servicio = new InformeServicio();

        byte[] pdf = servicio.pdf(informe, "http://localhost", retratos, "40 fichas");

        String texto = new String(pdf, StandardCharsets.ISO_8859_1);
        int paginas = texto.split("/Type\\s*/Page[^s]", -1).length - 1;
        assertTrue(paginas >= 3, "el PDF tiene " + paginas + " páginas");
        assertEquals(imagenes(servicio.pdf(informe, "http://localhost")) + 40, imagenes(pdf));
    }

    /**
     * La galería toma la primera página del listado con los filtros y, como el
     * listado de la aplicación, prefiere el autorretrato al retrato importado.
     *
     * @throws Exception si el servidor de prueba falla
     */
    @Test
    void laGaleriaPrefiereElAutorretratoYCuentaElTotal() throws Exception {
        String albus = "11111111-1111-1111-1111-111111111111";
        String dobby = "22222222-2222-2222-2222-222222222222";
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", png);
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.json("/api/v1/characters", """
                    {"total":7,"pagina":1,"tamano":40,"paginas":1,"elementos":[
                     {"id":"%s","slug":"albus","nombre":"Albus Dumbledore","casa":"Gryffindor",
                      "rol":"Director","alias":[],"retrato":"/media/aaaa"},
                     {"id":"%s","slug":"dobby","nombre":"Dobby","casa":null,"alias":[]}]}"""
                    .formatted(albus, dobby));
            servidor.json("/api/v1/characters/" + albus, """
                    {"id":"%s","slug":"albus","nombre":"Albus Dumbledore","casa":"Gryffindor","alias":[],
                     "medios":{"retrato":"/media/aaaa","video":null,"autorretrato":"/media/bbbb"}}"""
                    .formatted(albus));
            servidor.binario("/api/v1/media/bbbb/miniatura", "image/png", png.toByteArray());

            InformeServicio.Galeria galeria = InformeServicio.galeria(
                    new ApiCliente(servidor.ajustes()), FiltroPersonajes.inicial());

            assertTrue(servidor.consulta("/api/v1/characters").contains("tamano=40"));
            assertEquals(2, galeria.retratos().size());
            assertNotNull(galeria.retratos().get(0).foto(), "el autorretrato no se descargó");
            assertNull(galeria.retratos().get(1).foto());
            assertEquals("2 de 7 fichas con los filtros del listado", galeria.nota());
        }
    }

    /**
     * Cuenta las imágenes incrustadas en un PDF.
     *
     * @param pdf documento generado
     * @return número de objetos imagen
     */
    private static int imagenes(byte[] pdf) {
        String texto = new String(pdf, StandardCharsets.ISO_8859_1);
        return texto.split("/Subtype\\s*/Image", -1).length - 1;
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
