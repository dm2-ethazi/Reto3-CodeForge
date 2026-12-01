package com.codeforge.codeforge

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.codeforge.codeforge.data.LoginResponse
import com.codeforge.codeforge.data.SessionStorage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.hamcrest.Matchers.allOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Pruebas instrumentadas de sesión cifrada, paginación y cambios de servidor desde configuración. */
@RunWith(AndroidJUnit4::class)
class YearbookFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app
        get() = instrumentation.targetContext.applicationContext as AnuarioApplication

    /** Concede acceso de red local en las versiones de Android que incorporan ese permiso. */
    @Before
    fun grantLocalNetworkAccess() {
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(
                app.packageName,
                Manifest.permission.ACCESS_LOCAL_NETWORK,
            )
        }
    }

    /** Restaura la URL y sesión usadas por las pruebas para no dejar configuración temporal. */
    @After
    fun restoreSettings() {
        app.session.changeServer(SessionStorage.DEFAULT_URL)
        app.session.clearSession()
    }

    /** Verifica almacenamiento cifrado, caducidad e invalidación de sesión cuando cambia la API. */
    @Test
    fun sessionIsEncryptedAndBoundToServer() {
        app.session.changeServer(SessionStorage.DEFAULT_URL)
        app.session.saveSession(
            LoginResponse("private-token-test", 3600, "reader@example.org", "AUROR")
        )
        assertTrue(SessionStorage(app).hasSession)
        val xml = File(app.applicationInfo.dataDir, "shared_prefs/session.xml").readText()
        assertFalse(xml.contains("private-token-test"))
        assertFalse(xml.contains("reader@example.org"))
        assertFalse(app.session.changeServer(SessionStorage.DEFAULT_URL))
        assertTrue(app.session.hasSession)
        assertTrue(app.session.changeServer("https://example.org"))
        assertFalse(SessionStorage(app).hasSession)
        assertEquals("https://example.org/api/v1/", SessionStorage(app).baseUrl)
    }

    /** Recorre tres páginas del catálogo y comprueba el reintento de una carga intermedia fallida. */
    @Test
    fun listLoadsThreePagesAndRetriesFailedAppend() {
        val pages = CopyOnWriteArrayList<Int>()
        val portraits = CopyOnWriteArrayList<String>()
        var failSecondPage = true
        val png =
            ByteArrayOutputStream()
                .also { output ->
                    Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                        .apply { eraseColor(0xff2e5247.toInt()) }
                        .compress(Bitmap.CompressFormat.PNG, 100, output)
                }
                .toByteArray()
        val server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                /**
                 * Responde a las solicitudes de paginación con datos y fallos controlados para ejercitar el
                 * reintento.
                 */
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when {
                        request.path?.startsWith("/api/v1/cache/") == true ->
                            MockResponse().setResponseCode(404)
                        request.path?.contains("/miniatura") == true -> {
                            portraits.add(request.path.orEmpty())
                            MockResponse()
                                .setHeader("Content-Type", "image/png")
                                .setBody(okio.Buffer().write(png))
                        }
                        else -> pageResponse(request)
                    }
                }

                /**
                 * Construye la respuesta de página correspondiente a los parámetros recibidos por el
                 * servidor simulado.
                 */
                private fun pageResponse(request: RecordedRequest): MockResponse {
                    val page = request.requestUrl?.queryParameter("page")?.toInt() ?: 1
                    assertEquals("20", request.requestUrl?.queryParameter("tamano"))
                    pages.add(page)
                    if (page == 2 && failSecondPage) {
                        failSecondPage = false
                        return MockResponse().setResponseCode(503)
                    }
                    val items =
                        (((page - 1) * 20 + 1)..minOf(page * 20, 45)).joinToString(",") {
                            """
                    {"id":"$it",
                    "nombre":"Personaje $it",
                    "casa":"Ravenclaw",
                    "rol":"Estudiante",
                    "retrato":"${"a".repeat(64)}"}
                    """
                        }
                    return MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"total":45,"pagina":$page,"paginas":3,"elementos":[$items]}""")
                }
            }
        server.start()
        try {
            app.session.clearSession()
            app.session.changeServer(server.url("/api/v1/").toString())
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withId(R.id.guest)).perform(scrollTo(), click())
                awaitText("20 personajes cargados")
                onView(withId(R.id.characters))
                    .perform(RecyclerViewActions.scrollToPosition<RecyclerView.ViewHolder>(19))
                awaitCondition {
                    var ready = false
                    scenario.onActivity {
                        ready =
                            it.findViewById<RecyclerView>(R.id.characters).adapter!!.itemCount > 20
                    }
                    ready
                }
                onView(withId(R.id.characters))
                    .perform(RecyclerViewActions.scrollToPosition<RecyclerView.ViewHolder>(20))
                awaitText(app.getString(R.string.http_error, 503))
                onView(allOf(withId(R.id.retry), isDisplayed())).perform(click())
                awaitText("40 personajes cargados")
                onView(withId(R.id.characters))
                    .perform(RecyclerViewActions.scrollToPosition<RecyclerView.ViewHolder>(39))
                awaitText("45 personajes cargados")
                onView(withId(R.id.characters))
                    .perform(RecyclerViewActions.scrollToPosition<RecyclerView.ViewHolder>(44))
                awaitText("Personaje 45")
                scenario.recreate()
                awaitText("45 personajes cargados")
                openActionBarOverflowOrOptionsMenu(app)
                onView(withText(R.string.settings)).perform(click())
                onView(withId(R.id.server))
                    .check(matches(withText(server.url("/api/v1/").toString())))
                onView(withId(R.id.back)).perform(click())
                awaitText("45 personajes cargados")
                assertEquals(listOf(1, 2, 2, 3), pages.toList())
                assertTrue("The list must request real thumbnail URLs", portraits.isNotEmpty())
            }
        } finally {
            server.shutdown()
        }
    }

    /** Comprueba el flujo de login y catálogo y que cambiar el servidor desde configuración cierre la sesión. */
    @Test
    fun liveLoginListsYearbookAndSettingsInvalidateSession() {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("apiEmail").orEmpty()
        val password = args.getString("apiPassword").orEmpty()
        assumeTrue(
            "Provide apiEmail and apiPassword to verify a running backend",
            email.isNotEmpty() && password.isNotEmpty(),
        )
        app.session.changeServer(args.getString("apiUrl") ?: SessionStorage.DEFAULT_URL)
        app.session.clearSession()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.email)).perform(typeText(email), closeSoftKeyboard())
            onView(withId(R.id.password)).perform(typeText(password), closeSoftKeyboard())
            onView(withId(R.id.sign_in)).perform(scrollTo(), click())
            awaitText("Albus Dumbledore")
            assertTrue(app.session.hasSession)
            scenario.recreate()
            awaitText("Albus Dumbledore")
            instrumentation.waitForIdleSync()
            SystemClock.sleep(300) // Let the recreated window submit its first rendered frame.
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            File(app.getExternalFilesDir(null), "live-yearbook.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            onView(withId(R.id.search)).perform(replaceText("Luna"))
            awaitText("1 personaje cargado")
            awaitText("Luna Lovegood")
            onView(allOf(withText("Gryffindor"), isDescendantOfA(withId(R.id.houses))))
                .perform(click())
            awaitText(app.getString(R.string.empty))
            openActionBarOverflowOrOptionsMenu(app)
            onView(withText(R.string.settings)).perform(click())
            onView(withId(R.id.server)).perform(replaceText("invalid"))
            onView(withId(R.id.save)).perform(scrollTo(), click())
            awaitText(app.getString(R.string.server_invalid))
            onView(withId(R.id.server)).perform(replaceText("http://10.0.2.2:8000/other/api/v1/"))
            onView(withId(R.id.save)).perform(scrollTo(), click())
            awaitText(app.getString(R.string.welcome))
            assertFalse(app.session.hasSession)
            scenario.recreate()
            awaitText(app.getString(R.string.welcome))
            assertEquals("http://10.0.2.2:8000/other/api/v1/", SessionStorage(app).baseUrl)
        }
    }

    /** Espera con límite de tiempo a que el texto esperado aparezca en la interfaz. */
    private fun awaitText(text: String) {
        val deadline = SystemClock.elapsedRealtime() + 20_000
        var last: Throwable? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            try {
                onView(withText(text)).check(matches(isDisplayed()))
                return
            } catch (error: androidx.test.espresso.NoMatchingViewException) {
                last = error
            } catch (error: AssertionError) {
                last = error
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Text did not appear: $text", last)
    }

    /** Reintenta una condición de prueba hasta cumplirse o agotar el tiempo disponible. */
    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        throw AssertionError("Timed out waiting for the next list item")
    }
}
