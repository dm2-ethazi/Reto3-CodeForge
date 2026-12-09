package com.codeforge.codeforge

import androidx.paging.PagingSource
import com.codeforge.codeforge.data.model.mediaUrl
import com.codeforge.codeforge.data.remote.Credentials
import com.codeforge.codeforge.data.remote.createApi
import com.codeforge.codeforge.data.remote.isLocalApi
import com.codeforge.codeforge.data.remote.normalizeApiUrl
import com.codeforge.codeforge.data.remote.thumbnailUrl
import com.codeforge.codeforge.data.repository.CharacterPagingSource
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

/** Pruebas del contrato HTTP de acceso, paginación, referencias multimedia y detección de servidores locales. */
class ApiContractTest {
    private lateinit var server: MockWebServer

    /** Inicia un servidor HTTP simulado y crea un cliente con token controlado para cada prueba. */
    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    /** Cierra el servidor simulado y libera sus recursos tras cada prueba. */
    @After
    fun tearDown() {
        server.shutdown()
    }

    /**
     * Verifica normalización de URLs y rechazo de credenciales, consultas y fragmentos en la dirección del
     * servidor.
     */
    @Test
    fun `server addresses are normalized and unsafe URL components rejected`() {
        assertEquals("http://10.0.2.2:8000/api/v1/", normalizeApiUrl(" http://10.0.2.2:8000 "))
        assertEquals(
            "https://example.org/prefix/api/v1/",
            normalizeApiUrl("https://example.org/prefix/api/v1"),
        )
        assertEquals("https://example.org/api/v1/", normalizeApiUrl("https://example.org/api/v1/"))
        listOf(
                "",
                "not a url",
                "ftp://example.org",
                "https://user:pass@example.org",
                "https://example.org?q=1",
                "https://example.org#token",
            )
            .forEach { assertNull(it, normalizeApiUrl(it)) }
    }

    /** Comprueba la ruta y los campos del login y que una sesión anterior no añada Authorization a la petición. */
    @Test
    fun `login follows real API contract and does not send a previous token`() = runTest {
        server.enqueue(
            json(
                """{"access_token":"jwt-test","expires_in":3600,"correo":"reader@example.org","rol":"AUROR"}"""
            )
        )
        val result =
            createApi(server.url("/api/v1/").toString()) { "old-token" }
                .login(Credentials("reader@example.org", "secret"))
        assertEquals("jwt-test", result.accessToken)
        assertEquals(3600L, result.expiresIn)
        val request = server.takeRequest()
        assertEquals("/api/v1/auth/token", request.path)
        assertEquals("POST", request.method)
        assertNull(request.getHeader("Authorization"))
        assertEquals(
            """{"correo":"reader@example.org","clave":"secret"}""",
            request.body.readUtf8(),
        )
    }

    /** Comprueba páginas de tamaño fijo, filtros codificados y fin de paginación según la respuesta remota. */
    @Test
    fun `paging uses page and fixed size with encoded filters and stops at the last page`() =
        runTest {
            val api = createApi(server.url("/api/v1/").toString()) { "jwt-test" }
            val source = CharacterPagingSource(api, "Luna & alias", "Ravenclaw")
            server.enqueue(json(page(1, 2, "one")))
            val first =
                source.load(PagingSource.LoadParams.Refresh(null, 60, false))
                    as PagingSource.LoadResult.Page
            assertNull(first.prevKey)
            assertEquals(2, first.nextKey)
            assertEquals("one", first.data.single().id)
            val request = server.takeRequest()
            assertEquals("1", request.requestUrl?.queryParameter("page"))
            assertEquals("20", request.requestUrl?.queryParameter("tamano"))
            assertEquals("Luna & alias", request.requestUrl?.queryParameter("q"))
            assertEquals("Ravenclaw", request.requestUrl?.queryParameter("casa"))
            assertEquals("Bearer jwt-test", request.getHeader("Authorization"))
            server.enqueue(json(page(2, 2, "two")))
            val last =
                source.load(PagingSource.LoadParams.Append(2, 20, false))
                    as PagingSource.LoadResult.Page
            assertEquals(1, last.prevKey)
            assertNull(last.nextKey)
            assertEquals("2", server.takeRequest().requestUrl?.queryParameter("page"))
        }

    /** Verifica que un fallo al añadir una página permita repetirla sin saltar resultados. */
    @Test
    fun `failed append can retry the same page without skipping results`() = runTest {
        val source =
            CharacterPagingSource(createApi(server.url("/api/v1/").toString()) { null }, null, null)
        server.enqueue(MockResponse().setResponseCode(503))
        val failed =
            source.load(PagingSource.LoadParams.Append(2, 20, false))
                as PagingSource.LoadResult.Error
        assertEquals(503, (failed.throwable as HttpException).code())
        assertNull(server.takeRequest().getHeader("Authorization"))
        server.enqueue(json(page(2, 2, "recovered")))
        val recovered =
            source.load(PagingSource.LoadParams.Append(2, 20, false))
                as PagingSource.LoadResult.Page
        assertEquals("recovered", recovered.data.single().id)
        assertEquals("2", server.takeRequest().requestUrl?.queryParameter("page"))
    }

    /** Comprueba que una página vacía cierre la paginación aunque el total remoto anuncie páginas adicionales. */
    @Test
    fun `an empty page terminates pagination even if server reports more pages`() = runTest {
        server.enqueue(json("""{"total":10,"pagina":1,"paginas":5,"elementos":[]}"""))
        val source =
            CharacterPagingSource(createApi(server.url("/api/v1/").toString()) { null }, "", null)
        val result =
            source.load(PagingSource.LoadParams.Refresh(null, 20, false))
                as PagingSource.LoadResult.Page
        assertNull(result.nextKey)
        assertNull(server.takeRequest().requestUrl?.queryParameter("q"))
    }

    /**
     * Verifica que las miniaturas usen el servidor configurado y las referencias ausentes o inválidas no
     * generen URLs.
     */
    @Test
    fun `thumbnail URLs stay on configured API and missing portraits use a placeholder`() {
        val hash = "a".repeat(64)
        assertEquals(
            "https://example.org/api/v1/media/$hash/miniatura",
            thumbnailUrl("https://example.org/api/v1/", "/media/$hash"),
        )
        assertEquals(
            "https://example.org/api/v1/media/$hash",
            mediaUrl("https://example.org/api/v1/", "/media/$hash"),
        )
        assertEquals(
            "https://example.org/api/v1/media/$hash/miniatura",
            thumbnailUrl("https://example.org/api/v1/", hash),
        )
        assertNull(thumbnailUrl("https://example.org/", null))
        assertNull(thumbnailUrl("https://example.org/", "https://untrusted.example/portrait.jpg"))
        assertNull(mediaUrl("https://example.org/api/v1/", "https://untrusted.example/$hash"))
    }

    /**
     * Distingue direcciones privadas, nombres locales y hosts públicos o de loopback para decidir el
     * permiso de LAN.
     */
    @Test
    fun `local network permission is needed for LAN servers but not public or loopback servers`() {
        listOf(
                "http://10.0.2.2:8000/",
                "http://192.168.1.9/",
                "http://172.16.0.1/",
                "http://server.local/",
                "http://[fd00::1]/",
            )
            .forEach { assertTrue(it, isLocalApi(it)) }
        listOf(
                "https://example.org/",
                "http://127.0.0.1/",
                "http://localhost/",
                "http://172.32.0.1/",
            )
            .forEach { assertFalse(it, isLocalApi(it)) }
    }

    /** Prepara una respuesta HTTP JSON para el servidor simulado. */
    private fun json(body: String) =
        MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    /** Construye una respuesta paginada mínima con número de página, total de páginas e id controlados. */
    private fun page(page: Int, pages: Int, id: String) =
        """
                    {"total":40,
                    "pagina":$page,
                    "paginas":$pages,
                    "elementos":[{"id":"$id",
                    "nombre":"Luna",
                    "casa":"Ravenclaw",
                    "rol":null,
                    "retrato":null}]}
                    """
}
