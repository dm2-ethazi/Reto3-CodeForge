package com.codeforge.codeforge

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.appcompat.app.AppCompatDelegate
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Prueba instrumentada de presentación del catálogo en los temas claro y oscuro. */
@RunWith(AndroidJUnit4::class)
class AppearanceSmokeTest {
    /** Comprueba que el servidor configurado permita listar personajes con ambas apariencias. */
    @Test
    fun configuredServerListsCharactersInBothThemes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as AnuarioApplication
        val original = AppCompatDelegate.getDefaultNightMode()
        app.session.clearSession()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withId(R.id.guest)).perform(scrollTo(), click())
                for ((mode, name) in
                    listOf(
                        AppCompatDelegate.MODE_NIGHT_YES to "dark",
                        AppCompatDelegate.MODE_NIGHT_NO to "light",
                    )) {
                    scenario.onActivity { AppCompatDelegate.setDefaultNightMode(mode) }
                    verifyAndCapture(scenario, app, name)
                }
            }
        } finally {
            instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(original) }
        }
    }

    /**
     * Espera a que el catálogo tenga contenido y guarda una captura identificada con el nombre del tema.
     */
    private fun verifyAndCapture(
        scenario: ActivityScenario<MainActivity>,
        app: AnuarioApplication,
        name: String,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.elapsedRealtime() + 45_000
        var loaded = false
        while (!loaded && SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { activity ->
                loaded =
                    (activity.findViewById<RecyclerView>(R.id.characters)?.adapter?.itemCount
                        ?: 0) > 0
            }
            SystemClock.sleep(100)
        }
        org.junit.Assert.assertTrue("The configured API must list characters", loaded)
        instrumentation.waitForIdleSync()
        SystemClock.sleep(800)
        File(app.getExternalFilesDir(null), "appearance-$name.png").outputStream().use { stream ->
            instrumentation.uiAutomation
                .takeScreenshot()
                .compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }
}
