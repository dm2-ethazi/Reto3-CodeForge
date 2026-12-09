package com.codeforge.codeforge

import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import androidx.appcompat.app.AppCompatDelegate
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.NoMatchingViewException
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.codeforge.codeforge.ui.common.LoadingStatusView
import com.google.android.material.progressindicator.CircularProgressIndicator
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifica los indicadores con peticiones HTTP demoradas de forma controlada a un backend de pruebas.
 *
 * Comprueba éxito y error en los temas claro y oscuro y captura los estados de espera para revisión.
 * Los escenarios conservan y restauran el servidor y la apariencia configurados antes de cada prueba.
 */
@RunWith(AndroidJUnit4::class)
class LoadingFeedbackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app
        get() = instrumentation.targetContext.applicationContext as AnuarioApplication
    private lateinit var backend: InstrumentedBackend
    private lateinit var originalServer: String
    private var originalMode = AppCompatDelegate.MODE_NIGHT_UNSPECIFIED
    private val requestStarted = CountDownLatch(1)
    private val releaseResponse = CountDownLatch(1)

    /** Aísla las peticiones de los escenarios en un backend local y conserva servidor y apariencia. */
    @Before
    fun prepare() {
        originalServer = app.session.baseUrl
        originalMode = AppCompatDelegate.getDefaultNightMode()
        backend = InstrumentedBackend()
        app.session.changeServer(backend.baseUrl)
    }

    /** Desbloquea respuestas pendientes y restaura la configuración al terminar cada escenario. */
    @After
    fun cleanup() {
        releaseResponse.countDown()
        app.session.changeServer(originalServer)
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(originalMode) }
        backend.close()
    }

    /** Comprueba en tema claro que la espera del servidor se anima hasta recibir la respuesta correcta. */
    @Test
    fun serverWaitEndsWhenHealthResponseArrives() {
        holdResponse("/health")
        instrumentation.runOnMainSync {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            navigate(scenario, R.id.settingsFragment)
            onView(withText(R.string.check_server)).perform(scrollTo(), click())
            assertTrue(requestStarted.await(5, TimeUnit.SECONDS))
            onView(isAssignableFrom(LoadingStatusView::class.java)).perform(scrollTo())
            onView(withText(R.string.checking_server)).check(matches(isDisplayed()))
            onView(isAssignableFrom(CircularProgressIndicator::class.java)).check(matches(isDisplayed()))
            capture("loading-server-light")
            releaseResponse.countDown()
            awaitText("ok · fixture")
            onView(isAssignableFrom(CircularProgressIndicator::class.java)).check(matches(not(isDisplayed())))
        }
    }

    /** Comprueba en tema oscuro que un error al descargar el vídeo detiene la animación y muestra el fallo. */
    @Test
    fun videoWaitEndsWhenDownloadFails() {
        // A previous media test may have cached this fixture, bypassing the HTTP request.
        val cachedFixture = File(app.cacheDir, "media/${"b".repeat(64)}.mp4")
        if (cachedFixture.exists()) assertTrue(cachedFixture.delete())
        backend.video = byteArrayOf(1)
        holdResponse("/media/" + "b".repeat(64), fail = true)
        instrumentation.runOnMainSync {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            navigate(scenario, R.id.detailFragment)
            assertTrue(requestStarted.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            SystemClock.sleep(250)
            onView(isAssignableFrom(LoadingStatusView::class.java)).perform(scrollTo())
            onView(withText(R.string.loading_video)).check(matches(isDisplayed()))
            onView(isAssignableFrom(CircularProgressIndicator::class.java)).check(matches(isDisplayed()))
            capture("loading-video-dark")
            releaseResponse.countDown()
            awaitText(app.getString(R.string.media_error))
            onView(isAssignableFrom(CircularProgressIndicator::class.java)).check(matches(not(isDisplayed())))
        }
    }

    /**
     * Retrasa la respuesta objetivo hasta liberar el cerrojo o transcurrir el límite de 15 segundos.
     *
     * @param suffix Terminación de la ruta HTTP que debe bloquearse; las demás peticiones siguen su curso.
     * @param fail Si es true, responde HTTP 503 al liberar la espera para comprobar la presentación del error.
     */
    private fun holdResponse(suffix: String, fail: Boolean = false) {
        val original = backend.server.dispatcher
        backend.server.dispatcher = object : Dispatcher() {
            /** Bloquea solo la petición objetivo y mantiene el resto del contrato del backend simulado. */
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.requestUrl?.encodedPath?.endsWith(suffix) == true) {
                    requestStarted.countDown()
                    releaseResponse.await(15, TimeUnit.SECONDS)
                    if (fail) return MockResponse().setResponseCode(503)
                }
                return original.dispatch(request)
            }
        }
    }

    /**
     * Abre el destino bajo prueba con un personaje conocido sin depender de una API externa.
     *
     * @param scenario Actividad instrumentada que contiene el host de navegación.
     * @param destination Identificador del fragmento del grafo que se desea comprobar.
     */
    private fun navigate(scenario: ActivityScenario<MainActivity>, destination: Int) {
        scenario.onActivity { activity ->
            val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment
            host.navController.navigate(destination, Bundle().apply { putString("characterId", "character") })
        }
    }

    /**
     * Espera hasta diez segundos a que una respuesta asíncrona cambie el mensaje visible de la pantalla.
     *
     * @param value Texto exacto del resultado esperado.
     * @throws AssertionError Si el mensaje no llega a mostrarse dentro del tiempo disponible.
     */
    private fun awaitText(value: String) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            try {
                onView(withText(value)).check(matches(isDisplayed()))
                return
            } catch (_: NoMatchingViewException) {
                SystemClock.sleep(100)
            } catch (_: AssertionError) {
                SystemClock.sleep(100)
            }
        }
        throw AssertionError("No se mostró el resultado de la operación: $value")
    }

    /**
     * Espera al dibujo de la animación de entrada y guarda una captura para revisar ambos temas.
     *
     * @param name Nombre sin extensión del PNG guardado en el directorio externo privado de la app.
     */
    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        SystemClock.sleep(250)
        File(app.getExternalFilesDir(null), "$name.png").outputStream().use { output ->
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }
}
