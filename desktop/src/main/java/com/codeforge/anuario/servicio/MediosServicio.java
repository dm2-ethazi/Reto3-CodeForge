/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.ExcepcionConexion;
import javafx.application.Platform;
import javafx.scene.image.Image;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Descarga y cachea las imágenes de las fichas.
 *
 * <p>El listado y la ficha piden la misma miniatura varias veces: la caché
 * evita repetir la descarga y el conjunto de peticiones en curso evita que dos
 * celdas pidan el mismo binario a la vez. La descarga ocurre en un hilo aparte
 * y el resultado se entrega en el hilo de JavaFX, que es el único que puede
 * tocar la interfaz.</p>
 */
public final class MediosServicio {

    /** Imágenes que se conservan en memoria. */
    private static final int CAPACIDAD = 160;

    /** Cliente con el que se descargan los binarios. */
    private final ApiCliente api;

    /** Caché LRU por referencia y tamaño. */
    private final Map<String, Image> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(CAPACIDAD * 2, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) {
                    return size() > CAPACIDAD;
                }
            });

    /** Referencias que ya se están descargando. */
    private final Set<String> enCurso = ConcurrentHashMap.newKeySet();

    /**
     * Crea el servicio.
     *
     * @param api cliente de la API
     */
    public MediosServicio(ApiCliente api) {
        this.api = api;
    }

    /**
     * Dirección del medio, para reproductores y enlaces.
     *
     * @param referencia referencia {@code /media/{sha256}}
     * @param miniatura  si se quiere la miniatura
     * @return dirección absoluta
     */
    public String url(String referencia, boolean miniatura) {
        return api.media(referencia, miniatura).toString();
    }

    /**
     * Imagen ya descargada, si está en caché.
     *
     * @param referencia referencia del medio
     * @param miniatura  si es la versión reducida
     * @return imagen cacheada o {@code null}
     */
    public Image cacheada(String referencia, boolean miniatura) {
        return cache.get(clave(referencia, miniatura));
    }

    /**
     * Pide una imagen y la entrega en el hilo de JavaFX.
     *
     * <p>Si ya está en caché, la entrega en el acto. Si ya se está descargando,
     * no lanza otra petición: la celda que la pidió primero recibirá la imagen
     * y el resto la encontrará en caché al reciclarse.</p>
     *
     * @param referencia referencia del medio
     * @param miniatura  si se quiere la versión reducida
     * @param alCargar   consumidor que recibe la imagen
     * @param alFallar   consumidor que recibe el fallo, puede ser nulo
     */
    public void pedir(String referencia, boolean miniatura, Consumer<Image> alCargar, Consumer<Throwable> alFallar) {
        if (referencia == null || referencia.isBlank()) {
            return;
        }
        String clave = clave(referencia, miniatura);
        Image lista = cache.get(clave);
        if (lista != null) {
            alCargar.accept(lista);
            return;
        }
        if (!enCurso.add(clave)) {
            return;
        }
        Thread hilo = new Thread(() -> descargar(referencia, miniatura, clave, alCargar, alFallar), "medio-" + clave);
        hilo.setDaemon(true);
        hilo.start();
    }

    /**
     * Descarga la imagen y la publica.
     *
     * @param referencia referencia del medio
     * @param miniatura  si es la versión reducida
     * @param clave      clave de caché
     * @param alCargar   consumidor de éxito
     * @param alFallar   consumidor de fallo
     */
    private void descargar(String referencia, boolean miniatura, String clave,
                           Consumer<Image> alCargar, Consumer<Throwable> alFallar) {
        try {
            byte[] bytes = api.descargar(referencia, miniatura);
            Image imagen = new Image(new ByteArrayInputStream(bytes));
            if (imagen.isError()) {
                throw new IllegalStateException("El servidor devolvió una imagen que no se pudo leer.");
            }
            cache.put(clave, imagen);
            Platform.runLater(() -> alCargar.accept(imagen));
        } catch (ExcepcionConexion | RuntimeException fallo) {
            if (alFallar != null) {
                Platform.runLater(() -> alFallar.accept(fallo));
            }
        } finally {
            enCurso.remove(clave);
        }
    }

    /**
     * Clave de caché de una referencia.
     *
     * @param referencia referencia del medio
     * @param miniatura  si es la versión reducida
     * @return clave única
     */
    private static String clave(String referencia, boolean miniatura) {
        return referencia + (miniatura ? "#mini" : "#completa");
    }
}
