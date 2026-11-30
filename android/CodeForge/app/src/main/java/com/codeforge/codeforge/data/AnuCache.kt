package com.codeforge.codeforge.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

data class CacheUse(val offline: Boolean = false, val generatedAt: String? = null, val stale: Boolean = false, val warning: String? = null)

class AnuCache(private val directory: File, private val serverIdentity: String) {
    val use = MutableStateFlow(CacheUse())
    private val mutex = Mutex()
    private var lastCheck = 0L
    private val retryNetwork = java.util.concurrent.atomic.AtomicBoolean(false)
    fun requestNetworkRetry() { retryNetwork.set(true) }
    fun useOffline(): Boolean = use.value.offline && !retryNetwork.getAndSet(false)
    private val file get() = File(directory, "anuario.anu")
    private val source get() = File(directory, "anuario.source")

    suspend fun read(): AnuSnapshot = withContext(Dispatchers.IO) {
        if (!file.isFile || !source.isFile) throw IOException("No hay una caché válida de este servidor")
        val identity = source.readLines()
        if (identity.size != 2 || identity[0] != serverIdentity) throw IOException("No hay una caché válida de este servidor")
        if (file.length() > AnuCodec.MAX_BYTES) throw IOException("La caché supera el límite de lectura")
        AnuCodec.decode(file.readBytes(), identity[1])
    }

    suspend fun offline(): AnuSnapshot = read().also { snapshot ->
        use.value = CacheUse(true, snapshot.metadata.generadoEn, snapshot.isStale())
    }

    fun online() { use.value = use.value.copy(offline = false) }

    suspend fun refresh(api: AnuarioApi, force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!mutex.tryLock()) return@withContext
        try {
            if (!force && System.currentTimeMillis() - lastCheck < 60_000) return@withContext
            val status = api.cacheStatus()
            val previous = runCatching { read() }.getOrNull()
            if (previous?.metadata?.sha256 == status.sha256 && previous.metadata.version == status.version) {
                lastCheck = System.currentTimeMillis()
                use.value = CacheUse(generatedAt = previous.metadata.generadoEn, stale = previous.isStale())
                return@withContext
            }
            val etag = if (previous != null) "\"${sha256(file.readBytes())}\"" else null
            val response = api.snapshot(etag)
            if (response.code() == 304 && previous != null) {
                use.value = CacheUse(generatedAt = previous.metadata.generadoEn, stale = previous.isStale())
                return@withContext
            }
            if (!response.isSuccessful) throw retrofit2.HttpException(response)
            val bytes = requireNotNull(response.body()).use { body ->
                require(body.contentLength() <= AnuCodec.MAX_BYTES)
                body.byteStream().use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var count = input.read(buffer)
                    while (count >= 0) {
                        if (output.size() + count > AnuCodec.MAX_BYTES) throw IOException("La caché supera el límite de lectura")
                        output.write(buffer, 0, count)
                        count = input.read(buffer)
                    }
                    output.toByteArray()
                }
            }
            val snapshot = AnuCodec.decode(bytes, response.headers()["ETag"], status.sha256)
            response.headers()["X-Anuario-Sha256"]?.let { require(it == snapshot.metadata.sha256) }
            directory.mkdirs()
            val temporary = File.createTempFile("anuario-", ".tmp", directory)
            try {
                FileOutputStream(temporary).use { output -> output.write(bytes); output.fd.sync() }
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                val metadata = File.createTempFile("anuario-source-", ".tmp", directory)
                try {
                    FileOutputStream(metadata).use { output ->
                        output.write("$serverIdentity\n${sha256(bytes)}".toByteArray(Charsets.UTF_8)); output.fd.sync()
                    }
                    Files.move(metadata.toPath(), source.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } finally { metadata.delete() }
            } finally { temporary.delete() }
            lastCheck = System.currentTimeMillis()
            use.value = CacheUse(generatedAt = snapshot.metadata.generadoEn, stale = snapshot.isStale())
        } finally { mutex.unlock() }
    }
}
