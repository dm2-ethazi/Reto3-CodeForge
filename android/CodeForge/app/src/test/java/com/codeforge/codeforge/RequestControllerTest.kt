package com.codeforge.codeforge

import com.codeforge.codeforge.data.common.RequestController
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas de estado, exclusión de cargas duplicadas y descarte de respuestas canceladas. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RequestControllerTest {
    /** Verifica la conservación de datos previos al cargar, recibir resultados o fallar una petición. */
    @Test
    fun loadingSuccessAndErrorKeepPreviousData() = runTest {
        val controller = RequestController<String>(backgroundScope)
        assertNull(controller.state.value.data)
        controller.load { "loaded" }
        assertTrue(controller.state.value.loading)
        runCurrent()
        assertEquals("loaded", controller.state.value.data)
        assertFalse(controller.state.value.loading)
        controller.load { throw IOException("network") }
        runCurrent()
        assertEquals("loaded", controller.state.value.data)
        assertTrue(controller.state.value.error is IOException)
        assertFalse(controller.state.value.loading)
    }

    /** Comprueba que varios refrescos durante una carga no inicien peticiones duplicadas. */
    @Test
    fun duplicateRefreshesDoNotStartDuplicateRequests() = runTest {
        val controller = RequestController<String>(backgroundScope)
        val response = CompletableDeferred<String>()
        var calls = 0
        controller.load {
            calls++
            response.await()
        }
        controller.load {
            calls++
            "duplicate"
        }
        runCurrent()
        assertEquals(1, calls)
        response.complete("result")
        runCurrent()
        assertEquals("result", controller.state.value.data)
    }

    /** Verifica que una petición cancelada no sobrescriba el resultado de una búsqueda más reciente. */
    @Test
    fun cancelledRequestCannotReplaceANewerSearch() = runTest {
        val controller = RequestController<String>(backgroundScope)
        val response = CompletableDeferred<String>()
        controller.load { response.await() }
        runCurrent()
        controller.cancel()
        controller.load { "new" }
        response.complete("obsolete")
        runCurrent()
        assertEquals("new", controller.state.value.data)
        assertNull(controller.state.value.error)
    }
}
