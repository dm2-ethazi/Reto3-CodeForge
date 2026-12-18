package com.codeforge.codeforge.data.cache

import com.codeforge.codeforge.data.remote.AnuarioApi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** Estado observable de la consulta local: modo sin conexión, fecha, caducidad y advertencia de actualización. */
data class CacheUse(
    val offline: Boolean = false,
    val generatedAt: String? = null,
    val stale: Boolean = false,
    val warning: String? = null,
)

/**
 * Gestiona la instantánea .anu validada y vinculada a un servidor, con actualización serializada.
 *
 * @param directory Directorio donde se conservan la instantánea y su identidad.
 * @param serverIdentity Identificador del servidor al que debe pertenecer el contenido local.
 */
class AnuCache(private val directory: File, private val serverIdentity: String) {
    val use = MutableStateFlow(CacheUse())
    private val mutex = Mutex()
    private var lastCheck = 0L
    private val retryNetwork = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Solicita que la siguiente decisión de origen permita probar la red aunque se esté consultando la caché. */
    fun requestNetworkRetry() {
        retryNetwork.set(true)
    }

    /**
     * Indica si debe usarse la caché; consume la petición pendiente de reintento de red cuando está sin
     * conexión.
     */
    fun useOffline(): Boolean = use.value.offline && !retryNetwork.getAndSet(false)

    private val file
        get() = File(directory, "anuario.anu")

    private val source
        get() = File(directory, "anuario.source")

    /**
     * Lee y valida en IO la instantánea, su tamaño y su pertenencia al servidor actual.
     *
     * @throws IOException Si no hay caché válida, excede el límite o falla su integridad.
     */
    suspend fun read(): AnuSnapshot =
        withContext(Dispatchers.IO) {
            if (!file.isFile || !source.isFile)
                throw IOException("No hay una caché válida de este servidor")
            val identity = source.readLines()
            if (identity.size != 2 || identity[0] != serverIdentity)
                throw IOException("No hay una caché válida de este servidor")
            if (file.length() > AnuCodec.MAX_BYTES)
                throw IOException("La caché supera el límite de lectura")
            AnuCodec.decode(file.readBytes(), identity[1])
        }

    /** Carga la instantánea verificada y publica el modo sin conexión con su fecha y caducidad. */
    suspend fun offline(): AnuSnapshot =
        read().also { snapshot ->
            use.value = CacheUse(true, snapshot.metadata.generadoEn, snapshot.isStale())
        }

    /** Marca el origen como conectado sin borrar la información de la última instantánea. */
    fun online() {
        use.value = use.value.copy(offline = false)
    }

    /**
     * Consulta el estado remoto y sustituye la instantánea únicamente tras validar la descarga.
     *
     * Evita actualizaciones simultáneas y conserva el archivo anterior si la respuesta falla.
     * @param api Servicio del servidor al que pertenece esta caché.
     * @param force Omite el intervalo mínimo entre comprobaciones; no omite la validación ni el bloqueo.
     */
    suspend fun refresh(api: AnuarioApi, force: Boolean = false) =
        withContext(Dispatchers.IO) {
            if (!mutex.tryLock()) return@withContext
            try {
                if (!force && System.currentTimeMillis() - lastCheck < CACHE_CHECK_INTERVAL_MILLIS)
                    return@withContext
                val status = api.cacheStatus()
                require(status.version == 1) { "Unsupported snapshot version" }
                val previous = runCatching { read() }.getOrNull()
                if (
                    previous?.metadata?.sha256 == status.sha256 &&
                        previous.metadata.version == status.version
                ) {
                    lastCheck = System.currentTimeMillis()
                    markSnapshot(previous)
                    return@withContext
                }
                val etag = if (previous != null) "\"${sha256(file.readBytes())}\"" else null
                val response = api.snapshot(etag)
                if (
                    response.code() == java.net.HttpURLConnection.HTTP_NOT_MODIFIED &&
                        previous != null
                ) {
                    require(previous.metadata.sha256 == status.sha256) {
                        "Contradictory cache status and 304 response"
                    }
                    markSnapshot(previous)
                    return@withContext
                }
                if (!response.isSuccessful) throw retrofit2.HttpException(response)
                val bytes = readSnapshotBody(requireNotNull(response.body()))
                val snapshot = AnuCodec.decode(bytes, response.headers()["ETag"], status.sha256)
                require(snapshot.metadata.version == status.version) {
                    "Snapshot status version mismatch"
                }
                response.headers()["X-Anuario-Sha256"]?.let {
                    require(it == snapshot.metadata.sha256)
                }
                persist(bytes)
                lastCheck = System.currentTimeMillis()
                use.value =
                    CacheUse(generatedAt = snapshot.metadata.generadoEn, stale = snapshot.isStale())
            } finally {
                mutex.unlock()
            }
        }

    /** Publica la fecha y caducidad de una instantánea ya verificada como disponible en línea. */
    private fun markSnapshot(snapshot: AnuSnapshot) {
        use.value = CacheUse(generatedAt = snapshot.metadata.generadoEn, stale = snapshot.isStale())
    }

    /** Consume y cierra el cuerpo HTTP, limitando su tamaño declarado y los bytes realmente leídos. */
    private fun readSnapshotBody(body: okhttp3.ResponseBody): ByteArray =
        body.use {
            require(it.contentLength() <= AnuCodec.MAX_BYTES)
            it.byteStream().use(::readBoundedSnapshot)
        }

    /** Guarda la instantánea y su archivo de identidad con el SHA-256 de los bytes completos. */
    private fun persist(bytes: ByteArray) {
        directory.mkdirs()
        atomicWrite(file, bytes)
        atomicWrite(source, "$serverIdentity\n${sha256(bytes)}".toByteArray(Charsets.UTF_8))
    }

    /**
     * Sincroniza un archivo temporal y lo mueve de forma atómica sobre [target]; elimina el temporal al
     * terminar.
     */
    private fun atomicWrite(target: File, bytes: ByteArray) {
        val temporary = File.createTempFile("anuario-", ".tmp", directory)
        try {
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            Files.move(
                temporary.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            temporary.delete()
        }
    }
}

private const val CACHE_CHECK_INTERVAL_MILLIS = 60_000L

/** Lee el flujo en bloques y rechaza el contenido si supera el tamaño máximo de una instantánea. */
private fun readBoundedSnapshot(input: java.io.InputStream): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var count = input.read(buffer)
    while (count >= 0) {
        if (output.size() + count > AnuCodec.MAX_BYTES)
            throw IOException("La caché supera el límite de lectura")
        output.write(buffer, 0, count)
        count = input.read(buffer)
    }
    return output.toByteArray()
}
