package com.codeforge.codeforge.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

data class CacheUse(
    val offline: Boolean = false,
    val generatedAt: String? = null,
    val stale: Boolean = false,
    val warning: String? = null,
)

class AnuCache(private val directory: File, private val serverIdentity: String) {
    val use = MutableStateFlow(CacheUse())
    private val mutex = Mutex()
    private var lastCheck = 0L
    private val retryNetwork = java.util.concurrent.atomic.AtomicBoolean(false)

    fun requestNetworkRetry() {
        retryNetwork.set(true)
    }

    fun useOffline(): Boolean = use.value.offline && !retryNetwork.getAndSet(false)

    private val file
        get() = File(directory, "anuario.anu")

    private val source
        get() = File(directory, "anuario.source")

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

    suspend fun offline(): AnuSnapshot =
        read().also { snapshot ->
            use.value = CacheUse(true, snapshot.metadata.generadoEn, snapshot.isStale())
        }

    fun online() {
        use.value = use.value.copy(offline = false)
    }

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

    private fun markSnapshot(snapshot: AnuSnapshot) {
        use.value = CacheUse(generatedAt = snapshot.metadata.generadoEn, stale = snapshot.isStale())
    }

    private fun readSnapshotBody(body: okhttp3.ResponseBody): ByteArray =
        body.use {
            require(it.contentLength() <= AnuCodec.MAX_BYTES)
            it.byteStream().use(::readBoundedSnapshot)
        }

    private fun persist(bytes: ByteArray) {
        directory.mkdirs()
        atomicWrite(file, bytes)
        atomicWrite(source, "$serverIdentity\n${sha256(bytes)}".toByteArray(Charsets.UTF_8))
    }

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
