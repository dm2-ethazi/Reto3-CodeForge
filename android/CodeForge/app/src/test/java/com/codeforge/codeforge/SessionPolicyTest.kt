package com.codeforge.codeforge

import com.codeforge.codeforge.data.AccountRole
import com.codeforge.codeforge.data.createApi
import com.codeforge.codeforge.data.validCredentials
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException

class SessionPolicyTest {
    @Test
    fun rolesFailClosed() {
        listOf(null, "VISITANTE", "LECTOR", "unknown", "").forEach {
            assertFalse(AccountRole.fromApi(it).canEdit)
        }
        listOf("ADMIN", "AUROR", "EDITOR").forEach { assertTrue(AccountRole.fromApi(it).canEdit) }
    }

    @Test
    fun credentialsHaveContractLimits() {
        assertTrue(validCredentials(" reader@example.org ", "a"))
        assertFalse(validCredentials("reader", "valid"))
        assertFalse(validCredentials("reader@example.org", " "))
        assertFalse(validCredentials("reader@example.org", "a".repeat(129)))
    }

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
