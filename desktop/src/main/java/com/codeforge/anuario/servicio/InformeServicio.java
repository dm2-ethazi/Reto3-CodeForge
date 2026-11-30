package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.InformeAnuario;
import com.codeforge.anuario.utiles.Formato;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Informe PDF del anuario con JasperReports.
 *
 * <p>La plantilla vive en los recursos y se compila la primera vez que se pide
 * un informe; después se reutiliza. El informe no recorre el catálogo: pinta
 * los recuentos que devuelve {@code /informes/anuario}, así que siempre cabe en
 * una página o dos y no depende de la paginación del listado.</p>
 *
 * <p>Se usan las fuentes Helvetica y Courier que lleva el propio motor para que
 * el PDF salga igual en cualquier equipo, y los colores del contrato en los
 * filetes y en el texto secundario.</p>
 *
 * <p>La identidad de CodeForge entra por el sello: el membrete lleva el sello
 * en tono claro sobre Azul Noche, la página lo repite como marca de agua al
 * 7 % y el pie lo reduce a 13 pt. El membrete y el pie van compuestos sobre su
 * fondo; la marca de agua es la única imagen con canal alfa, porque
 * JasperReports no aplica opacidad a las imágenes.</p>
 */
public final class InformeServicio {

    /** Plantilla del informe dentro de los recursos. */
    private static final String PLANTILLA = "/com/codeforge/anuario/informes/anuario.jrxml";

    /** Sello del membrete, compuesto sobre Azul Noche. */
    private static final String SELLO_NOCHE = "/com/codeforge/anuario/marca/sello-noche.png";

    /** Sello del pie, sobre blanco. */
    private static final String SELLO_MARCA = "/com/codeforge/anuario/marca/sello-marca.png";

    /**
     * Marca de agua de la página: el sello recortado a Azul Noche con alfa.
     *
     * <p>No se reutiliza {@code sello-agua.png}, que es opaco porque la portada
     * le baja la opacidad al pintarlo: en el PDF taparía la página entera.</p>
     */
    private static final String SELLO_AGUA = "/com/codeforge/anuario/marca/sello-agua-informe.png";

    /** Plantilla compilada; se calcula una sola vez. */
    private JasperReport compilada;

    /**
     * Genera el PDF en memoria.
     *
     * @param informe datos agregados del servidor
     * @param origen  dirección de la API, para el pie
     * @return bytes del PDF
     * @throws ErrorApi si la plantilla no se puede compilar o rellenar
     */
    public byte[] pdf(InformeAnuario informe, String origen) throws ErrorApi {
        Map<String, Object> parametros = new LinkedHashMap<>();
        parametros.put("TOTAL", informe.total());
        parametros.put("GENERADO", Formato.fechaHora(informe.generadoEn()));
        parametros.put("RETRATO", informe.conRetrato());
        parametros.put("AUTORRETRATO", informe.conAutorretrato());
        parametros.put("VIDEO", informe.conVideo());
        parametros.put("UBICACION", informe.conUbicacionMuggle());
        parametros.put("VARITA", informe.conVarita());
        parametros.put("MATERIALES", informe.materiales());
        parametros.put("FUENTE", origen == null ? "" : origen);
        List<Map<String, ?>> filas = new ArrayList<>();
        for (InformeAnuario.Fila fila : informe.filas()) {
            Map<String, Object> valores = new LinkedHashMap<>();
            valores.put("apartado", fila.apartado());
            valores.put("detalle", fila.detalle());
            valores.put("total", fila.total());
            filas.add(valores);
        }
        try (InputStream noche = recurso(SELLO_NOCHE);
             InputStream marca = recurso(SELLO_MARCA);
             InputStream agua = recurso(SELLO_AGUA);
             ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            parametros.put("SELLO_NOCHE", noche);
            parametros.put("SELLO_MARCA", marca);
            parametros.put("SELLO_AGUA", agua);
            JasperPrint impreso = JasperFillManager.fillReport(plantilla(), parametros,
                    new JRMapCollectionDataSource(filas));
            JasperExportManager.exportReportToPdfStream(impreso, salida);
            return salida.toByteArray();
        } catch (JRException fallo) {
            throw ErrorApi.respuestaInvalida("No se pudo componer el informe del anuario.", fallo);
        } catch (IOException fallo) {
            throw ErrorApi.respuestaInvalida("No se pudo cerrar el PDF del informe.", fallo);
        }
    }

    /**
     * Genera el informe y lo guarda en disco.
     *
     * @param informe datos agregados del servidor
     * @param origen  dirección de la API
     * @param destino archivo PDF
     * @throws ErrorApi si el informe no se puede componer o escribir
     */
    public void guardar(InformeAnuario informe, String origen, Path destino) throws ErrorApi {
        byte[] datos = pdf(informe, origen);
        try {
            Files.write(destino, datos);
        } catch (IOException fallo) {
            throw ErrorApi.respuestaInvalida("No se pudo escribir " + destino.getFileName() + ".", fallo);
        }
    }

    /**
     * Abre un recurso del informe.
     *
     * @param ruta ruta del recurso en el classpath
     * @return flujo del recurso
     * @throws ErrorApi si el recurso falta
     */
    private static InputStream recurso(String ruta) throws ErrorApi {
        InputStream entrada = InformeServicio.class.getResourceAsStream(ruta);
        if (entrada == null) {
            throw ErrorApi.respuestaInvalida("Falta el sello del informe.", null);
        }
        return entrada;
    }

    /**
     * Compila la plantilla si aún no está lista.
     *
     * @return plantilla compilada
     * @throws ErrorApi si el recurso falta o no compila
     */
    private synchronized JasperReport plantilla() throws ErrorApi {
        if (compilada != null) {
            return compilada;
        }
        try (InputStream entrada = InformeServicio.class.getResourceAsStream(PLANTILLA)) {
            if (entrada == null) {
                throw ErrorApi.respuestaInvalida("Falta la plantilla del informe.", null);
            }
            compilada = JasperCompileManager.compileReport(entrada);
            return compilada;
        } catch (JRException | IOException fallo) {
            throw ErrorApi.respuestaInvalida("La plantilla del informe no compila.", fallo);
        }
    }
}
