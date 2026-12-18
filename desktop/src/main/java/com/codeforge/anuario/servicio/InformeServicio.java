/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.ExcepcionConexion;
import com.codeforge.anuario.modelo.FiltroPersonajes;
import com.codeforge.anuario.modelo.InformeAnuario;
import com.codeforge.anuario.modelo.PaginaPersonajes;
import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.PersonajeResumen;
import com.codeforge.anuario.utiles.Formato;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;

import javax.imageio.ImageIO;
import java.awt.Image;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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

    /** Galería de retratos del final del informe. */
    private static final String PLANTILLA_RETRATOS = "/com/codeforge/anuario/informes/retratos.jrxml";

    /** Fichas que entran como mucho en la galería: dos páginas de cuatro por cinco. */
    public static final int MAX_RETRATOS = 40;

    private static final System.Logger REGISTRO = System.getLogger(InformeServicio.class.getName());

    /** Plantillas compiladas; cada una se compila una sola vez. */
    private final Map<String, JasperReport> compiladas = new HashMap<>();

    /**
     * Genera el PDF en memoria.
     *
     * @param informe datos agregados del servidor
     * @param origen  dirección de la API, para el pie
     * @return bytes del PDF
     * @throws ErrorApi si la plantilla no se puede compilar o rellenar
     */
    public byte[] pdf(InformeAnuario informe, String origen) throws ErrorApi {
        return pdf(informe, origen, List.of(), "");
    }

    /**
     * Genera el PDF en memoria con la galería de retratos al final.
     *
     * @param informe  datos agregados del servidor
     * @param origen   dirección de la API, para el pie
     * @param retratos fichas con su foto; si está vacía no hay galería
     * @param nota     texto bajo el título de la galería
     * @return bytes del PDF
     * @throws ErrorApi si la plantilla no se puede compilar o rellenar
     */
    public byte[] pdf(InformeAnuario informe, String origen, List<Retrato> retratos, String nota)
            throws ErrorApi {
        Map<String, Object> parametros = new LinkedHashMap<>();
        List<Map<String, ?>> celdas = new ArrayList<>();
        for (Retrato retrato : retratos) {
            Map<String, Object> celda = new LinkedHashMap<>();
            celda.put("nombre", retrato.nombre());
            celda.put("casa", retrato.casa());
            celda.put("rol", retrato.rol());
            celda.put("foto", retrato.foto());
            celdas.add(celda);
        }
        parametros.put("PLANTILLA_RETRATOS", compilar(PLANTILLA_RETRATOS));
        parametros.put("RETRATOS", new JRMapCollectionDataSource(celdas));
        parametros.put("RETRATOS_TOTAL", celdas.size());
        parametros.put("RETRATOS_NOTA", nota == null ? "" : nota);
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
            JasperPrint impreso = JasperFillManager.fillReport(compilar(PLANTILLA), parametros,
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
        guardar(informe, origen, new Galeria(List.of(), 0), destino);
    }

    /**
     * Genera el informe con la galería de retratos y lo guarda en disco.
     *
     * @param informe datos agregados del servidor
     * @param origen  dirección de la API
     * @param galeria fichas con foto para el final del informe
     * @param destino archivo PDF
     * @throws ErrorApi si el informe no se puede componer o escribir
     */
    public void guardar(InformeAnuario informe, String origen, Galeria galeria, Path destino)
            throws ErrorApi {
        byte[] datos = pdf(informe, origen, galeria.retratos(), galeria.nota());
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
     * Compila una plantilla si aún no está lista.
     *
     * @param ruta ruta del JRXML en el classpath
     * @return plantilla compilada
     * @throws ErrorApi si el recurso falta o no compila
     */
    private synchronized JasperReport compilar(String ruta) throws ErrorApi {
        JasperReport lista = compiladas.get(ruta);
        if (lista != null) {
            return lista;
        }
        try (InputStream entrada = InformeServicio.class.getResourceAsStream(ruta)) {
            if (entrada == null) {
                throw ErrorApi.respuestaInvalida("Falta la plantilla del informe.", null);
            }
            lista = JasperCompileManager.compileReport(entrada);
            compiladas.put(ruta, lista);
            return lista;
        } catch (JRException | IOException fallo) {
            throw ErrorApi.respuestaInvalida("La plantilla del informe no compila.", fallo);
        }
    }

    /**
     * Ficha de la galería del informe.
     *
     * @param nombre nombre del personaje
     * @param casa   casa ya escrita para leer
     * @param rol    rol, puede estar vacío
     * @param foto   foto decodificada, o {@code null} si no tiene o no se pudo leer
     */
    public record Retrato(String nombre, String casa, String rol, Image foto) {
    }

    /**
     * Reúne las fichas de la galería: la primera página del listado con los
     * filtros activos y la foto de cada una, en miniatura.
     *
     * <p>La foto sigue la misma regla que el listado de la aplicación: el
     * autorretrato subido a mano gana al retrato importado. Una foto que no se
     * puede descargar o leer (por ejemplo, WebP, que Java no decodifica) deja la
     * celda con «Sin foto» en lugar de tumbar el informe.</p>
     *
     * @param api    cliente de la API con la sesión abierta
     * @param filtro filtros del listado
     * @return fichas de la galería, como mucho {@link #MAX_RETRATOS}, y el total
     * @throws ExcepcionConexion si el servidor no responde
     * @throws ErrorApi          si el listado no se puede leer
     */
    public static Galeria galeria(ApiCliente api, FiltroPersonajes filtro) throws ExcepcionConexion, ErrorApi {
        // shortcut: solo la primera página (hasta 40 fichas); el informe no recorre el catálogo entero.
        PaginaPersonajes pagina = api.listar(new FiltroPersonajes(
                filtro.q(), filtro.casa(), filtro.rol(), filtro.orden(), 1, MAX_RETRATOS));
        Map<UUID, Personaje> detalles;
        try (DetalleListadoServicio detalle = new DetalleListadoServicio(api)) {
            detalles = detalle.cargar(pagina.elementos());
        }
        List<Retrato> retratos = new ArrayList<>();
        for (PersonajeResumen fila : pagina.elementos()) {
            Personaje completa = detalles.get(fila.id());
            String propia = completa == null ? null : completa.medios().foto();
            String referencia = propia == null || propia.isBlank() ? fila.retrato() : propia;
            retratos.add(new Retrato(fila.nombre(), fila.casa().etiqueta(),
                    fila.rol() == null ? "" : fila.rol(), foto(api, referencia)));
        }
        return new Galeria(retratos, pagina.total());
    }

    /**
     * Fichas de la galería y cuántas hay en total con esos filtros.
     *
     * @param retratos fichas que entran en el informe
     * @param total    fichas que cumplen los filtros
     */
    public record Galeria(List<Retrato> retratos, int total) {

        /** @return texto bajo el título de la galería */
        public String nota() {
            return retratos.size() < total
                    ? retratos.size() + " de " + total + " fichas con los filtros del listado"
                    : total + " fichas con los filtros del listado";
        }
    }

    /**
     * Descarga y decodifica la miniatura de una ficha.
     *
     * @param api        cliente de la API
     * @param referencia referencia {@code /media/{sha256}}, puede ser nula
     * @return imagen, o {@code null} si no hay o no se puede leer
     */
    private static Image foto(ApiCliente api, String referencia) {
        if (referencia == null || referencia.isBlank()) {
            return null;
        }
        try {
            return ImageIO.read(new ByteArrayInputStream(api.descargar(referencia, true)));
        } catch (ExcepcionConexion | ErrorApi | IOException fallo) {
            REGISTRO.log(System.Logger.Level.WARNING, "No se pudo leer la foto " + referencia, fallo);
            return null;
        }
    }
}
