package com.codeforge.codeforge

import com.codeforge.codeforge.data.AnuCache
import com.codeforge.codeforge.data.AnuCodec
import com.codeforge.codeforge.data.clientResult
import com.codeforge.codeforge.data.createApi
import com.codeforge.codeforge.data.sha256
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CacheRefreshTest {
    @get:Rule val temporary = TemporaryFolder()
    private val bytes = snapshotFixture("[]")
    private val hash = AnuCodec.decode(bytes).metadata.sha256

    private fun status(version: Int = 1, checksum: String = hash) =
        MockResponse()
            .setHeader("Content-Type", "application/json")
            .setBody(
                """{"version":$version,"generadoEn":"2026-11-30T00:00:00Z","total":0,"sha256":"$checksum"}"""
            )

    private fun snapshot() =
        MockResponse().setHeader("ETag", "\"${sha256(bytes)}\"").setBody(Buffer().write(bytes))

    @Test
    fun unchangedSnapshotSkipsDownloadAndRespectsCheckInterval() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { null }
            val cache = AnuCache(temporary.root, "server")
            server.enqueue(status())
            server.enqueue(snapshot())
            cache.refresh(api, true)
            server.enqueue(status())
            cache.refresh(api, true)
            cache.refresh(api)
            assertEquals(3, server.requestCount)
            assertEquals(hash, cache.read().metadata.sha256)
        }
    }

    @Test
    fun contradictory304AndUnsupportedVersionPreserveVerifiedFile() = runTest {
        MockWebServer().use { server ->
            server.start()
            val api = createApi(server.url("/api/v1/").toString()) { null }
            val cache = AnuCache(temporary.root, "server")
            server.enqueue(status())
            server.enqueue(snapshot())
            cache.refresh(api, true)
            server.enqueue(status(checksum = "0".repeat(64)))
            server.enqueue(MockResponse().setResponseCode(304))
            try {
                cache.refresh(api, true)
                fail("Contradictory status accepted")
            } catch (_: IllegalArgumentException) {}
            server.enqueue(status(version = 2))
            try {
                cache.refresh(api, true)
                fail("Unsupported version accepted")
            } catch (_: IllegalArgumentException) {}
            assertEquals(hash, cache.read().metadata.sha256)
        }
    }

    @Test
    fun boundariesPropagateCancellationAndFatalErrorsButRetainRecoverableCauses() {
        assertThrows(CancellationException::class.java) {
            clientResult<Unit> { throw CancellationException("cancelled") }
        }
        assertThrows(LinkageError::class.java) {
            clientResult<Unit> { throw LinkageError("incompatible") }
        }
    }

    @Test fun recoverableCausesAreRetained() {
        val failure = IOException("offline")
        assertEquals(failure, clientResult<Unit> { throw failure }.exceptionOrNull())
        assertTrue(clientResult { 42 }.isSuccess)
    }
}
