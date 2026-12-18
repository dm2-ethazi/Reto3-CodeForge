package com.codeforge.codeforge

import com.codeforge.codeforge.data.cache.AnuCache
import com.codeforge.codeforge.data.cache.AnuCodec
import com.codeforge.codeforge.data.cache.sha256
import com.codeforge.codeforge.data.remote.createApi
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.Base64
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Pruebas de compatibilidad MessagePack, integridad .anu y conservación de la última caché válida. */
class CacheCodecTest {
    @get:Rule val temporary = TemporaryFolder()
    // Reference produced with Python msgpack.packb(use_bin_type=True), independently of the Java
    // codec.
    private val fixture =
        Base64.getDecoder()
            .decode(
                "had2ZXJzaW9uAapnZW5lcmFkb0VuuTIwMjYtMTEtMzBUMDA6MDA6MDArMDA6MDCldG90YWwAqnBlcnNv" +
                    "bmFqZXOQpnNoYTI1NtlANWJkY2U1ZDJjMzcwZjEzNjdjY2Y0ODQwMDBkNGVlOTFkOTA0ZTM5MjJlNDJh" +
                    "MTQ3NzA4OWY5MTZiOTIwODZhMg=="
            )

    /** Comprueba la compatibilidad con el formato producido en Python y con el ETag del archivo completo. */
    @Test
    fun pythonEnvelopeAndFullFileEtagAreCompatible() {
        val snapshot = AnuCodec.decode(fixture, "\"${sha256(fixture)}\"")
        assertEquals(1, snapshot.metadata.version)
        assertEquals(0, snapshot.metadata.total)
        assertTrue(snapshot.characters.isEmpty())
        assertTrue(snapshot.isStale(Instant.parse("2026-12-02T00:00:00Z")))
        assertFalse(snapshot.isStale(Instant.parse("2026-11-30T12:00:00Z")))
    }

    /** Verifica que las sumas incorrectas y los archivos truncados se rechacen como caché corrupta. */
    @Test
    fun invalidChecksumsAndTruncatedFilesAreRejected() {
        listOf(fixture.copyOf(12), fixture + byteArrayOf(0), byteArrayOf()).forEach {
            assertThrows(IOException::class.java) { AnuCodec.decode(it) }
        }
        assertThrows(IOException::class.java) { AnuCodec.decode(fixture, "invalid-etag") }
        assertThrows(IOException::class.java) {
            AnuCodec.decode(fixture, expectedHash = "0".repeat(64))
        }
    }

    /** Comprueba que una descarga corrupta no sobrescriba la instantánea previamente verificada. */
    @Test
    fun corruptDownloadDoesNotReplaceVerifiedFile() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { null }
            val cache = AnuCache(temporary.root, "fixture-server")
            val original = AnuCodec.decode(fixture)
            /**
             * Construye los metadatos HTTP de estado con el hash solicitado para controlar la descarga
             * simulada.
             */
            fun metadata(hash: String) =
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"version":1,"generadoEn":"2026-11-30T00:00:00Z","total":0,"sha256":"$hash"}"""
                    )
            server.enqueue(metadata(original.metadata.sha256))
            server.enqueue(
                MockResponse()
                    .setHeader("ETag", "\"${sha256(fixture)}\"")
                    .setBody(Buffer().write(fixture))
            )
            cache.refresh(api, true)
            assertEquals(original.metadata.sha256, cache.read().metadata.sha256)
            server.enqueue(metadata("0".repeat(64)))
            server.enqueue(MockResponse().setBody("broken"))
            try {
                cache.refresh(api, true)
                fail("Corrupt download accepted")
            } catch (_: IOException) {}
            assertArrayEquals(fixture, File(temporary.root, "anuario.anu").readBytes())
            assertEquals(original.metadata.sha256, cache.read().metadata.sha256)
            assertTrue(temporary.root.listFiles().orEmpty().none { it.extension == "tmp" })
        }
    }

    /** Valida una instantánea real cuando se proporciona mediante la configuración opcional de la prueba. */
    @Test
    fun snapshotFromConfiguredServerCanBeDecodedWhenProvided() {
        val path = System.getenv("ANU_VERIFY_FILE")
        assumeTrue("Optional real API snapshot", path != null)
        val snapshot = AnuCodec.decode(File(requireNotNull(path)).readBytes())
        assertEquals(snapshot.characters.size, snapshot.metadata.total)
        assertTrue(snapshot.characters.isNotEmpty())
    }
}
