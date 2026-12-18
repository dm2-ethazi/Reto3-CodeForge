package com.codeforge.codeforge

import com.codeforge.codeforge.data.cache.AnuCache
import com.codeforge.codeforge.data.cache.AnuCodec
import com.codeforge.codeforge.data.cache.sha256
import com.codeforge.codeforge.data.media.MediaIssue
import com.codeforge.codeforge.data.media.MediaRejected
import com.codeforge.codeforge.data.media.VideoMetadata
import com.codeforge.codeforge.data.model.MuggleLocation
import com.codeforge.codeforge.data.remote.AnuarioApi
import com.codeforge.codeforge.data.remote.CharacterPage
import com.codeforge.codeforge.data.remote.Credentials
import com.codeforge.codeforge.data.remote.createApi
import com.codeforge.codeforge.data.remote.parseApiProblem
import com.codeforge.codeforge.data.repository.CharacterRepository
import com.codeforge.codeforge.data.repository.MediaRepository
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.HttpException

/**
 * Pruebas de integración HTTP con servidor simulado para sesiones, errores, subidas y recuperación desde
 * caché.
 */
class HttpIntegrationTest {
    @get:Rule val temporary = TemporaryFolder()
    private val detail =
        """{"id":"character","nombre":"Fixture","casa":"Ravenclaw","medios":{},"ubicacionMuggle":null}"""

    /** Construye una respuesta JSON con código HTTP configurable para el servidor simulado. */
    private fun json(body: String, status: Int = 200) =
        MockResponse()
            .setResponseCode(status)
            .setHeader("Content-Type", "application/json")
            .setBody(body)

    /** Comprueba que respuestas exitosas incompletas se rechacen antes de convertirse en datos de pantalla. */
    @Test
    fun incompleteSuccessResponsesAreRejectedBeforeTheyReachTheUi() = runTest {
        MockWebServer().use { server ->
            server.start()
            val repository =
                CharacterRepository(createApi(server.url("/api/v1/").toString()) { null })
            for (payload in listOf("{}", """{"id":"other","nombre":"Fixture"}""")) {
                server.enqueue(json(payload))
                try {
                    repository.detail("character")
                    fail("Incomplete detail accepted")
                } catch (_: IllegalArgumentException) {}
            }
            for (entries in listOf("null", "[null]", """[{"id":"character"}]""")) {
                server.enqueue(json("""{"total":1,"pagina":1,"paginas":1,"elementos":$entries}"""))
                try {
                    repository.page(1, 20, null, null)
                    fail("Incomplete list accepted")
                } catch (_: IllegalArgumentException) {}
            }
        }
    }

    /** Verifica el contrato de autenticación tanto para respuestas correctas como para credenciales rechazadas. */
    @Test
    fun loginSuccessAndRejectionUseTheRealContract() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { null }
            server.enqueue(
                json(
                    """
                    {"access_token":"fixture-token",
                    "expires_in":60,
                    "correo":"reader@example.org",
                    "rol":"VISITANTE"}
                    """
                )
            )
            assertEquals("VISITANTE", api.login(Credentials("reader@example.org", "fixture")).rol)
            server.enqueue(
                json("""{"codigo":"NO_AUTENTICADO","mensaje":"Credenciales incorrectas"}""", 401)
            )
            try {
                api.login(Credentials("reader@example.org", "incorrect"))
                fail()
            } catch (error: HttpException) {
                assertEquals(401, error.code())
                assertEquals(
                    "Credenciales incorrectas",
                    parseApiProblem(error.response()?.errorBody()?.string())?.message,
                )
            }
        }
    }

    /** Comprueba que los errores HTTP conserven código, mensaje y referencia de petición del servidor. */
    @Test
    fun expectedHttpErrorsRetainCodeMessageAndRequestId() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { null }
            for (status in listOf(401, 403, 404, 413, 415, 422, 500, 503)) {
                server.enqueue(
                    json(
                        """{"codigo":"ERROR_$status","mensaje":"Mensaje $status","traza_id":"trace-$status"}""",
                        status,
                    )
                )
                try {
                    api.character("character")
                    fail("Expected HTTP $status")
                } catch (error: HttpException) {
                    assertEquals(status, error.code())
                    val problem = parseApiProblem(error.response()?.errorBody()?.string())!!
                    assertEquals("Mensaje $status", problem.message)
                    assertEquals("trace-$status", problem.requestId)
                }
            }
        }
    }

    /**
     * Verifica el envío del autorretrato con campo archivo, token Bearer y los bytes reales transmitidos
     * por streaming.
     */
    @Test
    fun imageMultipartUsesArchivoBearerAndStreamingBody() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { "fixture-token" }
            val repository = MediaRepository(api, { true }, { "image/png" })
            val file = temporary.newFile().apply { writeText("fixture-image-content") }
            val progress = mutableListOf<Int>()
            server.enqueue(json("""{"estado":"ok"}"""))
            server.enqueue(json(detail))
            assertEquals(
                "character",
                repository.uploadImage("character", file) { progress += it }.id,
            )
            val health = server.takeRequest(2, TimeUnit.SECONDS)!!
            assertEquals("/health", health.path)
            assertNull(health.getHeader("Authorization"))
            val upload = server.takeRequest(2, TimeUnit.SECONDS)!!
            assertEquals("/api/v1/characters/character/imagen", upload.path)
            assertEquals("Bearer fixture-token", upload.getHeader("Authorization"))
            val body = upload.body.readUtf8()
            assertTrue(body.contains("name=\"archivo\""))
            assertTrue(body.contains("filename=\"autorretrato.png\""))
            assertTrue(body.contains("Content-Type: image/png"))
            assertTrue(body.contains("fixture-image-content"))
            assertEquals(100, progress.last())
        }
    }

    /** Comprueba que vídeo y ubicación se envíen con las rutas y nombres de campo esperados por el backend. */
    @Test
    fun videoMultipartAndGpsUseBackendNames() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { "fixture-token" }
            val repository =
                MediaRepository(
                    api,
                    { true },
                    inspectVideo = { VideoMetadata("video/mp4", 60_000, 640, 480) },
                )
            val file = temporary.newFile().apply { writeText("fixture-video-content") }
            server.enqueue(json("""{"estado":"ok"}"""))
            server.enqueue(json(detail))
            repository.uploadVideo("character", file) {}
            server.takeRequest()
            val video = server.takeRequest()
            assertEquals("/api/v1/characters/character/video", video.path)
            assertTrue(
                video.body.readUtf8().contains("name=\"archivo\"; filename=\"presentacion.mp4\"")
            )
            server.enqueue(json("""{"estado":"ok"}"""))
            server.enqueue(json(detail))
            repository.saveLocation("character", MuggleLocation(40.0, -3.0, "Lugar"))
            server.takeRequest()
            val location = server.takeRequest()
            assertEquals("PUT", location.method)
            assertEquals("/api/v1/characters/character/ubicacion", location.path)
            assertEquals(
                """{"latitud":40.0,"longitud":-3.0,"nombreLugar":"Lugar"}""",
                location.body.readUtf8(),
            )
        }
    }

    /** Verifica que un lector o un vídeo inválido se rechacen antes de realizar peticiones de red. */
    @Test
    fun readerAndInvalidVideoCannotSendAnyRequest() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { null }
            val file = temporary.newFile().apply { writeText("fixture") }
            try {
                MediaRepository(api, { false }).uploadImage("character", file) {}
                fail()
            } catch (error: MediaRejected) {
                assertEquals(MediaIssue.PERMISSION, error.issue)
            }
            try {
                MediaRepository(
                        api,
                        { true },
                        inspectVideo = { VideoMetadata("video/mp4", 61_000, 640, 480) },
                    )
                    .uploadVideo("character", file) {}
                fail()
            } catch (error: MediaRejected) {
                assertEquals(MediaIssue.VIDEO, error.issue)
            }
            assertEquals(0, server.requestCount)
        }
    }

    /** Comprueba consulta con caché verificada, recuperación de red y rechazo de escrituras sin conexión. */
    @Test
    fun repositoryFallsBackToVerifiedCacheAndRecoversWithoutQueueingWrites() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { null }
            val cache = prepareSnapshot(server, api)
            var disconnected = true
            val unreliable =
                object : AnuarioApi by api {
                    /**
                     * Simula fallos de lectura controlados para comprobar la transición del repositorio a
                     * caché local.
                     */
                    override suspend fun characters(
                        page: Int,
                        size: Int,
                        query: String?,
                        house: String?,
                        role: String?,
                    ): CharacterPage {
                        if (disconnected) throw IOException("Disconnected test transport")
                        return api.characters(page, size, query, house, role)
                    }
                }
            val repository = CharacterRepository(unreliable, cache)
            assertEquals(
                "Álvaro",
                repository.page(1, 20, "Luna", "Ravenclaw").elementos.single().nombre,
            )
            assertTrue(cache.use.value.offline)
            assertEquals("character", repository.detail("character").id)
            assertTrue(repository.page(1, 20, "absent", null).elementos.isEmpty())
            assertEquals(2, server.requestCount)
            disconnected = false
            server.enqueue(
                json(
                    """
                    {"total":1,
                    "pagina":1,
                    "paginas":1,
                    "elementos":[{"id":"character",
                    "nombre":"Updated",
                    "casa":"Ravenclaw"}]}
                    """
                )
            )
            cache.requestNetworkRetry()
            assertEquals("Updated", repository.page(1, 20, null, null).elementos.single().nombre)
            assertFalse(cache.use.value.offline)
            assertEquals(3, server.requestCount)
            try {
                AnuCache(temporary.root, "different-server").read()
                fail()
            } catch (_: IOException) {}
        }
    }

    /** Publica una instantánea de prueba y la descarga en una caché privada verificada. */
    private suspend fun prepareSnapshot(server: MockWebServer, api: AnuarioApi): AnuCache {
        val bytes =
            snapshotFixture(
                """[{"id":"character","nombre":"Álvaro","casa":"Ravenclaw","alias":["Luna"]}]"""
            )
        val snapshot = AnuCodec.decode(bytes)
        server.enqueue(
            json(
                """
                    {"version":1,
                    "generadoEn":"2026-11-30T00:00:00Z",
                    "total":1,
                    "sha256":"${snapshot.metadata.sha256}"}
                    """
            )
        )
        server.enqueue(
            MockResponse().setHeader("ETag", "\"${sha256(bytes)}\"").setBody(Buffer().write(bytes))
        )
        val cache = AnuCache(temporary.root, "fixture-server")
        cache.refresh(api, true)
        return cache
    }
}
