package com.codeforge.codeforge

import com.codeforge.codeforge.data.remote.createApi
import com.codeforge.codeforge.data.session.AccountRole
import com.codeforge.codeforge.data.session.validCredentials
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException

/** Pruebas de permisos por rol, límites de credenciales e invalidación de sesión según la respuesta HTTP. */
class SessionPolicyTest {
    /** Comprueba que los roles desconocidos o ausentes reciban exclusivamente permisos de lectura. */
    @Test
    fun rolesFailClosed() {
        listOf(null, "VISITANTE", "LECTOR", "unknown", "").forEach {
            assertFalse(AccountRole.fromApi(it).canEdit)
        }
        listOf("ADMIN", "AUROR", "EDITOR").forEach { assertTrue(AccountRole.fromApi(it).canEdit) }
    }

    /** Verifica formato de correo y límites de longitud de las credenciales aceptadas por el cliente. */
    @Test
    fun credentialsHaveContractLimits() {
        assertTrue(validCredentials(" reader@example.org ", "a"))
        assertFalse(validCredentials("reader", "valid"))
        assertFalse(validCredentials("reader@example.org", " "))
        assertFalse(validCredentials("reader@example.org", "a".repeat(129)))
    }

    /** Comprueba que HTTP 401 invalide la sesión y HTTP 403 conserve el token de la cuenta autenticada. */
    @Test
    fun unauthorizedClearsSessionButForbiddenDoesNot() = runTest {
        MockWebServer().use { server ->
            server.start()
            var cleared = 0
            val api = createApi(server.url("/api/v1/").toString(), { cleared++ }) { "fixture" }
            server.enqueue(MockResponse().setResponseCode(403))
            try {
                api.characters(1, 20)
            } catch (_: HttpException) {}
            assertEquals(0, cleared)
            server.enqueue(MockResponse().setResponseCode(401))
            try {
                api.characters(1, 20)
            } catch (_: HttpException) {}
            assertEquals(1, cleared)
        }
    }
}
