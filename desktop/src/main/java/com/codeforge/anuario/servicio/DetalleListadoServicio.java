/**
 * @author Alain
 */
package com.codeforge.anuario.servicio;

import com.codeforge.anuario.modelo.Personaje;
import com.codeforge.anuario.modelo.PersonajeResumen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Completa las filas del listado con la ficha completa.
 *
 * <p>El resumen de {@code /characters} no trae el lugar muggle ni los medios,
 * pero la tabla de la maqueta los muestra. Este servicio pide el detalle de las
 * filas de una página con un pool acotado —seis peticiones a la vez— y guarda
 * el resultado en una caché por identificador. Un fallo aislado no rompe la
 * página: esa fila se queda sin detalle y la tabla muestra un guion.</p>
 */
public final class DetalleListadoServicio implements AutoCloseable {

    /** Peticiones simultáneas contra la API. */
    private static final int HILOS = 6;

    /** Forma de pedir una ficha por identificador. */
    private final Function<UUID, Personaje> buscador;

    /** Detalles ya descargados. */
    private final Map<UUID, Personaje> cache = new ConcurrentHashMap<>();

    /** Marca de la última limpieza, para no reponer detalles ya viejos. */
    private volatile int generacion;

    /** Pool de peticiones, con hilos daemon. */
    private final ExecutorService pool = Executors.newFixedThreadPool(HILOS, tarea -> {
        Thread hilo = new Thread(tarea, "anuario-detalle-listado");
        hilo.setDaemon(true);
        return hilo;
    });

    /**
     * Crea el servicio.
     *
     * @param api cliente de la API
     */
    public DetalleListadoServicio(ApiCliente api) {
        this(id -> {
            try {
                return api.personaje(id);
            } catch (Exception fallo) {
                throw new java.util.concurrent.CompletionException(fallo);
            }
        });
    }

    /**
     * Crea el servicio con un buscador propio, para pruebas.
     *
     * @param buscador función que devuelve la ficha de un identificador
     */
    DetalleListadoServicio(Function<UUID, Personaje> buscador) {
        this.buscador = buscador;
    }

    /**
     * Devuelve el detalle ya descargado.
     *
     * @param id identificador de la ficha
     * @return ficha completa, o vacío si aún no está
     */
    public Optional<Personaje> cacheado(UUID id) {
        return Optional.ofNullable(cache.get(id));
    }

    /**
     * Pide el detalle de todas las filas que falten.
     *
     * <p>Es bloqueante: se llama desde un hilo de fondo, nunca desde el de
     * interfaz. Devuelve lo que se haya podido leer.</p>
     *
     * @param filas filas visibles de la página
     * @return detalles disponibles por identificador
     */
    public Map<UUID, Personaje> cargar(List<PersonajeResumen> filas) {
        int marca = generacion;
        Map<UUID, Future<Personaje>> pendientes = new HashMap<>();
        for (PersonajeResumen fila : filas) {
            if (!cache.containsKey(fila.id())) {
                pendientes.put(fila.id(), pool.submit(() -> buscador.apply(fila.id())));
            }
        }
        for (Map.Entry<UUID, Future<Personaje>> entrada : pendientes.entrySet()) {
            try {
                Personaje detalle = entrada.getValue().get(8, TimeUnit.SECONDS);
                if (detalle != null && marca == generacion) {
                    cache.put(entrada.getKey(), detalle);
                }
            } catch (InterruptedException fallo) {
                Thread.currentThread().interrupt();
                entrada.getValue().cancel(true);
            } catch (ExecutionException | java.util.concurrent.TimeoutException fallo) {
                entrada.getValue().cancel(true);
            }
        }
        Map<UUID, Personaje> pagina = new HashMap<>();
        for (PersonajeResumen fila : filas) {
            Personaje detalle = cache.get(fila.id());
            if (detalle != null) {
                pagina.put(fila.id(), detalle);
            }
        }
        return pagina;
    }

    /**
     * Olvida los detalles descargados.
     *
     * <p>Se llama al recargar la página tras crear, editar o subir un medio:
     * la caché guarda la ficha entera y, sin vaciarla, el listado seguiría
     * enseñando el retrato y el lugar de antes.</p>
     */
    public void limpiar() {
        generacion++;
        cache.clear();
    }

    /** Vacía la caché y para el pool. */
    @Override
    public void close() {
        pool.shutdownNow();
        cache.clear();
    }
}
