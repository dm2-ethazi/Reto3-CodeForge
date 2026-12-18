/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.ErrorApi;
import com.codeforge.anuario.modelo.SobreAnuario;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.msgpack.jackson.dataformat.MessagePackFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del sobre {@code .anu}.
 *
 * <p>El sobre se compone igual que en el servidor: un mapa MessagePack con cuatro
 * claves y la huella de esos bytes. Así se comprueba que el cliente recalcula la
 * misma huella y rechaza un archivo manipulado.</p>
 */
class CacheServicioTest {

    /** Mapeador MessagePack, con la misma configuración que el servicio. */
    private static final ObjectMapper MENSAJES = new ObjectMapper(new MessagePackFactory())
            .registerModule(new JavaTimeModule())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    /**
     * Comprueba que un sobre correcto se lee y conserva sus fichas.
     *
     * @param carpeta carpeta temporal de la prueba
     * @throws Exception si falla la escritura
     */
    @Test
    void leeUnSobreVerificado(@TempDir Path carpeta) throws Exception {
        Path archivo = carpeta.resolve("anuario.anu");
        Files.write(archivo, sobre("Albus Dumbledore"));

        SobreAnuario leido = new CacheServicio(null).leer(archivo);

        assertEquals(1, leido.version());
        assertEquals(1, leido.total());
        assertEquals("Albus Dumbledore", leido.personajes().get(0).nombre());
        assertEquals(64, CacheServicio.sha256(Files.readAllBytes(archivo)).length());
    }

    /**
     * Comprueba que un sobre manipulado se rechaza.
     *
     * @param carpeta carpeta temporal de la prueba
     * @throws Exception si falla la escritura
     */
    @Test
    void rechazaUnSobreConLaHuellaCambiada(@TempDir Path carpeta) throws Exception {
        Path archivo = carpeta.resolve("anuario.anu");
        byte[] datos = sobre("Albus Dumbledore");
        Map<String, Object> mapa = MENSAJES.readValue(datos, new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() { });
        mapa.put("sha256", "0".repeat(64));
        Files.write(archivo, MENSAJES.writeValueAsBytes(mapa));

        ErrorApi error = assertThrows(ErrorApi.class, () -> new CacheServicio(null).leer(archivo));

        assertEquals("RESPUESTA_INVALIDA", error.codigo());
        assertTrue(error.getMessage().contains("huella"), error.getMessage());
    }

    /**
     * Comprueba que un archivo que no es MessagePack se rechaza con aviso.
     *
     * @param carpeta carpeta temporal de la prueba
     * @throws Exception si falla la escritura
     */
    @Test
    void rechazaUnArchivoQueNoEsUnSobre(@TempDir Path carpeta) throws Exception {
        Path archivo = carpeta.resolve("basura.anu");
        Files.writeString(archivo, "esto no es un sobre");

        ErrorApi error = assertThrows(ErrorApi.class, () -> new CacheServicio(null).leer(archivo));

        assertEquals("RESPUESTA_INVALIDA", error.codigo());
    }

    /**
     * Comprueba que la descarga guarda los bytes y valida la etiqueta.
     *
     * @param carpeta carpeta temporal de la prueba
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void descargaYCompruebaLaEtiqueta(@TempDir Path carpeta) throws Exception {
        byte[] datos = sobre("Minerva McGonagall");
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.binario("/api/v1/cache/anu", "application/octet-stream", datos);
            servidor.cabecera("ETag", "\"" + CacheServicio.sha256(datos) + "\"");
            CacheServicio cache = new CacheServicio(new ApiCliente(servidor.ajustes()));
            Path destino = carpeta.resolve("anuario.anu");

            SobreAnuario sobre = cache.descargar(destino);

            assertEquals("Minerva McGonagall", sobre.personajes().get(0).nombre());
            assertTrue(Files.exists(destino));
            assertEquals(CacheServicio.sha256(datos), CacheServicio.sha256(Files.readAllBytes(destino)));
        }
    }

    /**
     * Comprueba que una etiqueta que no cuadra impide guardar el archivo.
     *
     * @param carpeta carpeta temporal de la prueba
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void noGuardiaSiLaEtiquetaNoCuadra(@TempDir Path carpeta) throws Exception {
        byte[] datos = sobre("Severus Snape");
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.binario("/api/v1/cache/anu", "application/octet-stream", datos);
            servidor.cabecera("ETag", "\"huella-que-no-es\"");
            CacheServicio cache = new CacheServicio(new ApiCliente(servidor.ajustes()));
            Path destino = carpeta.resolve("anuario.anu");

            assertThrows(ErrorApi.class, () -> cache.descargar(destino));
            assertFalse(Files.exists(destino), "no debe quedar un archivo a medias");
        }
    }

    /**
     * Comprueba la huella de unos bytes conocidos.
     */
    @Test
    void laHuellaEsSha256Hexadecimal() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                CacheServicio.sha256(new byte[0]));
    }

    /**
     * Un sobre sin la clave de huella se rechaza con un aviso claro.
     *
     * @throws Exception si falla la serialización
     */
    @Test
    void rechazaUnSobreSinHuella() throws Exception {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("version", 1);
        cuerpo.put("generadoEn", "2026-11-26T10:00:00Z");
        cuerpo.put("total", 0);
        cuerpo.put("personajes", List.of());

        ErrorApi error = assertThrows(ErrorApi.class,
                () -> new CacheServicio(null).interpretar(MENSAJES.writeValueAsBytes(cuerpo)));

        assertTrue(error.getMessage().contains("huella"), error.getMessage());
    }

    /**
     * Un archivo que ya no está se explica sin lanzar la excepción de disco.
     */
    @Test
    void avisaSiElArchivoNoSePuedeLeer() {
        Path perdido = Path.of("target", "no-existe-" + UUID.randomUUID() + ".anu");

        ErrorApi error = assertThrows(ErrorApi.class, () -> new CacheServicio(null).leer(perdido));

        assertEquals("RESPUESTA_INVALIDA", error.codigo());
        assertTrue(error.getMessage().contains("No se pudo leer"), error.getMessage());
    }

    /**
     * Sin ETag también se descarga; la etiqueta es una comprobación extra.
     *
     * @param carpeta carpeta temporal de la prueba
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void descargaAunqueNoVengaEtiqueta(@TempDir Path carpeta) throws Exception {
        byte[] datos = sobre("Luna Lovegood");
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.binario("/api/v1/cache/anu", "application/octet-stream", datos);
            CacheServicio cache = new CacheServicio(new ApiCliente(servidor.ajustes()));
            Path destino = carpeta.resolve("anuario.anu");

            assertEquals(1, cache.descargar(destino).total());
            assertTrue(Files.exists(destino));
        }
    }

    /**
     * Si el destino no se puede escribir, se avisa y no se deja el archivo.
     *
     * @param carpeta carpeta temporal de la prueba
     * @throws Exception si falla el servidor de prueba
     */
    @Test
    void avisaSiNoPuedeEscribirElSobre(@TempDir Path carpeta) throws Exception {
        Path bloqueado = carpeta.resolve("bloqueado");
        Files.writeString(bloqueado, "no soy una carpeta");
        Path destino = bloqueado.resolve("anuario.anu");
        byte[] datos = sobre("Dobby");
        try (SoporteHttp servidor = new SoporteHttp()) {
            servidor.binario("/api/v1/cache/anu", "application/octet-stream", datos);
            servidor.cabecera("ETag", "\"" + CacheServicio.sha256(datos) + "\"");
            CacheServicio cache = new CacheServicio(new ApiCliente(servidor.ajustes()));

            ErrorApi error = assertThrows(ErrorApi.class, () -> cache.descargar(destino));

            assertTrue(error.getMessage().contains("No se pudo escribir"), error.getMessage());
        }
    }

    /**
     * Compone un sobre como lo hace el servidor.
     *
     * @param nombre nombre de la única ficha
     * @return bytes del sobre con su huella
     * @throws IOException si falla la serialización
     */
    private static byte[] sobre(String nombre) throws IOException {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("version", 1);
        cuerpo.put("generadoEn", "2026-11-26T10:00:00Z");
        cuerpo.put("total", 1);
        cuerpo.put("personajes", List.of(Map.of(
                "id", "84d9e815-947c-45be-9670-0bd4aad9748e",
                "slug", "ficha-de-prueba",
                "nombre", nombre,
                "casa", "Gryffindor",
                "alias", List.of())));
        Map<String, Object> completo = new LinkedHashMap<>(cuerpo);
        completo.put("sha256", CacheServicio.sha256(MENSAJES.writeValueAsBytes(cuerpo)));
        return MENSAJES.writeValueAsBytes(completo);
    }
}
