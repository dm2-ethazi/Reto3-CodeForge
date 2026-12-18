/**
 * @author Alain
 */
package com.codeforge.anuario;

import com.codeforge.anuario.config.AjustesCliente;
import com.codeforge.anuario.modelo.Casa;
import com.codeforge.anuario.modelo.DatosFicha;
import com.codeforge.anuario.modelo.DocumentoXml;
import com.codeforge.anuario.modelo.Editorial;
import com.codeforge.anuario.modelo.EstadoCache;
import com.codeforge.anuario.modelo.InformeAnuario;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.SobreAnuario;
import com.codeforge.anuario.servicio.ApiCliente;
import com.codeforge.anuario.servicio.CacheServicio;
import com.codeforge.anuario.servicio.EditorialServicio;
import com.codeforge.anuario.servicio.FichaServicio;
import com.codeforge.anuario.servicio.InformeServicio;
import com.codeforge.anuario.servicio.SesionServicio;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/** Comprobación temporal del hito 4 contra la API viva. */
class ComprobacionHito4Test {

    @Test
    @EnabledIfSystemProperty(named = "anuario.real", matches = "true")
    void cicloCompleto() throws Exception {
        ApiCliente api = new ApiCliente(new AjustesCliente(URI.create("http://127.0.0.1:8000/api/v1"),
                Duration.ofSeconds(5), Duration.ofSeconds(30)));
        new SesionServicio(api).entrar("admin@anuario.local", "Admin12345");

        InformeAnuario informe = api.informe();
        System.out.println("REAL informe total=" + informe.total()
                + " casas=" + informe.porCasa().size() + " roles=" + informe.porRol().size()
                + " varitas=" + informe.conVarita());
        byte[] pdf = new InformeServicio().pdf(informe, api.origen());
        Path destinoPdf = Path.of("target", "informe-prueba.pdf");
        Files.write(destinoPdf, pdf);
        System.out.println("REAL pdf bytes=" + pdf.length + " cabecera="
                + new String(pdf, 0, 5, StandardCharsets.US_ASCII));

        CacheServicio cache = new CacheServicio(api);
        EstadoCache estado = cache.estado();
        System.out.println("REAL estado cache v=" + estado.version() + " total=" + estado.total()
                + " huella=" + estado.huellaCorta());
        Path destinoAnu = Path.of("target", "anuario.anu");
        SobreAnuario sobre = cache.descargar(destinoAnu);
        System.out.println("REAL sobre total=" + sobre.total() + " personajes=" + sobre.personajes().size()
                + " bytes=" + Files.size(destinoAnu));
        SobreAnuario releido = cache.leer(destinoAnu);
        System.out.println("REAL releido total=" + releido.total() + " primero=" + releido.personajes().get(0).nombre());

        DocumentoXml documento = api.documentoXml("albus-dumbledore");
        System.out.println("REAL xml etag=" + documento.etag() + " tieneEditorial="
                + documento.xml().contains("<editorial>"));

        FichaServicio fichas = new FichaServicio(api);
        Personaje creado = fichas.crear(new DatosFicha("Prueba Editorial " + System.currentTimeMillis() % 100000,
                null, Casa.SIN_CASA, "Prueba", List.of(), null, null, null, null));
        try {
            EditorialServicio editorial = new EditorialServicio(api);
            Personaje guardado = editorial.guardar(creado, new Editorial(
                    List.of("Primer párrafo de prueba.", "Segundo párrafo."),
                    List.of("Una cita de prueba."),
                    List.of("Curiosidad."),
                    List.of("prueba", "temporal"),
                    null, null));
            System.out.println("REAL editorial biografia=" + guardado.editorial().biografia().size()
                    + " etiquetas=" + guardado.editorial().etiquetas()
                    + " revision=" + guardado.editorial().revisionUsuario());
        } finally {
            fichas.eliminar(creado.id());
        }
    }
}
