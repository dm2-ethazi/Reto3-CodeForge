package com.codeforge.codeforge

import android.Manifest
import android.content.ContentValues
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.os.SystemClock
import android.provider.MediaStore
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.Visibility
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility
import androidx.test.espresso.matcher.ViewMatchers.withHint
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.codeforge.codeforge.data.LocalMedia
import com.codeforge.codeforge.data.LoginResponse
import com.codeforge.codeforge.data.MediaIssue
import com.codeforge.codeforge.data.MediaPolicy
import com.codeforge.codeforge.data.MediaRejected
import com.codeforge.codeforge.ui.DetailFragment
import com.codeforge.codeforge.ui.DetailViewModel
import com.codeforge.codeforge.ui.LocationFragment
import com.codeforge.codeforge.ui.MediaDraftViewModel
import com.codeforge.codeforge.ui.PhotoFragment
import com.codeforge.codeforge.ui.VideoFragment
import com.google.android.material.button.MaterialButton
import java.io.File
import java.nio.ByteBuffer
import java.util.regex.Pattern
import org.hamcrest.Matchers.allOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FeatureFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app
        get() = instrumentation.targetContext.applicationContext as AnuarioApplication

    private lateinit var backend: InstrumentedBackend
    private lateinit var originalServer: String

    @Before
    fun prepare() {
        originalServer = app.session.baseUrl
        backend = InstrumentedBackend()
        app.session.changeServer(backend.baseUrl)
        app.session.clearSession()
    }

    @After
    fun cleanup() {
        app.session.clearSession()
        app.session.changeServer(originalServer)
        backend.close()
    }

    @Test
    fun aDeniedPermissionsStillAllowGalleryAndManualLocation() {
        editorSession()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openDetail(scenario)
            button(R.string.photo_label)
            await { currentFragment(scenario) is PhotoFragment }
            button(R.string.camera_start)
            denySystemPermissionIfShown()
            assertFalse(viewModel<MediaDraftViewModel>(scenario).operation.value.busy)
            button(R.string.photo_gallery)
            UiDevice.getInstance(instrumentation).waitForIdle()
            UiDevice.getInstance(instrumentation).pressBack()
            awaitAppResumed()
            button(R.string.back)
            await { currentFragment(scenario) is DetailFragment }
            button(R.string.save_location)
            await { currentFragment(scenario) is LocationFragment }
            button(R.string.gps_toggle)
            denySystemPermissionIfShown()
            onView(withHint(R.string.latitude_label)).perform(replaceText("40.123456"))
            onView(withHint(R.string.longitude_label)).perform(replaceText("-3.123456"))
            onView(withHint(R.string.place_label)).perform(replaceText("Lugar de prueba"))
            button(R.string.save_location)
            await { backend.locations.get() == 1 && currentFragment(scenario) is DetailFragment }
            assertEquals(40.123456, backend.location!!.get("latitud").asDouble, 0.000001)
            assertEquals("Lugar de prueba", backend.location!!.get("nombreLugar").asString)
            await {
                viewModel<DetailViewModel>(scenario)
                    .state
                    .value
                    .data
                    ?.ubicacionMuggle
                    ?.nombreLugar == "Lugar de prueba"
            }
        }
    }

    @Test
    fun bCameraPhotoGalleryUriAndMultipartUploadWorkAfterRecreation() {
        grant(Manifest.permission.CAMERA)
        editorSession()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openDetail(scenario)
            button(R.string.photo_label)
            await { currentFragment(scenario) is PhotoFragment }
            button(R.string.camera_start)
            awaitTextExists(app.getString(R.string.camera_ready))
            button(R.string.photo_capture)
            val model = viewModel<MediaDraftViewModel>(scenario)
            await { model.selected.value != null }
            val file = File(model.selected.value!!)
            assertEquals("image/jpeg", LocalMedia.imageMime(file))
            val uri =
                app.contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "codeforge-instrumented.jpg")
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    },
                )!!
            try {
                copyToGallery(file, uri)
                scenario.onActivity { model.importMedia(uri, false) }
                await { !model.operation.value.busy && model.selected.value != file.absolutePath }
                assertNull(model.operation.value.error)
            } finally {
                app.contentResolver.delete(uri, null, null)
            }
            scenario.recreate()
            await { currentFragment(scenario) is PhotoFragment }
            val restored = viewModel<MediaDraftViewModel>(scenario)
            assertNotNull(restored.selected.value)
            val bytes = File(restored.selected.value!!).length().toInt()
            backend.rejectImage = true
            button(R.string.send_photo)
            await { restored.operation.value.error != null }
            awaitTextExists("Imagen rechazada por el servidor de prueba")
            assertTrue(app.session.hasSession)
            backend.rejectImage = false
            button(R.string.send_photo)
            await { backend.images.get() == 1 && currentFragment(scenario) is DetailFragment }
            assertEquals(bytes, backend.image!!.size)
            await {
                viewModel<DetailViewModel>(scenario).state.value.data?.medios?.autorretrato != null
            }
        }
    }

    @Test
    fun cVideoStopsAutomaticallyAtOneMinuteAndRejectsLongMetadataBeforeSending() {
        grant(Manifest.permission.CAMERA)
        grant(Manifest.permission.RECORD_AUDIO)
        editorSession()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openDetail(scenario)
            button(R.string.video_label)
            await { currentFragment(scenario) is VideoFragment }
            button(R.string.camera_start)
            awaitTextExists(app.getString(R.string.camera_ready))
            val started = SystemClock.elapsedRealtime()
            button(R.string.record_video)
            val model = viewModel<MediaDraftViewModel>(scenario)
            await(90_000) { model.selected.value != null }
            assertTrue(SystemClock.elapsedRealtime() - started in 58_000..80_000)
            val file = File(model.selected.value!!)
            val metadata = LocalMedia.videoMetadata(file)
            assertTrue(metadata.durationMillis in 1..MediaPolicy.VIDEO_MAX_MILLIS)
            assertEquals("video/mp4", metadata.mime)
            val tooLong = stretchVideo(file)
            try {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(tooLong.absolutePath)
                    assertTrue(
                        retriever
                            .extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
                            )!!
                            .toLong() > MediaPolicy.VIDEO_MAX_MILLIS
                    )
                } finally {
                    retriever.release()
                }
                try {
                    LocalMedia.videoMetadata(tooLong)
                    fail("Overlong media was accepted")
                } catch (error: MediaRejected) {
                    assertEquals(MediaIssue.VIDEO, error.issue)
                }
                assertEquals(0, backend.videos.get())
            } finally {
                tooLong.delete()
            }
            importSelectedVideo(scenario, model, file)
            button(R.string.send_video)
            await { backend.videos.get() == 1 && currentFragment(scenario) is DetailFragment }
            await { viewModel<DetailViewModel>(scenario).state.value.data?.medios?.video != null }
        }
    }

    @Test
    fun dOfflineQueriesAndAutomaticRecoveryUseTheVerifiedSnapshot() {
        editorSession()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            await { app.cache().use.value.generatedAt != null }
            backend.offline = true
            openActionBarOverflowOrOptionsMenu(app)
            onView(withText(R.string.refresh)).perform(click())
            await { app.cache().use.value.offline }
            onView(withId(R.id.search)).perform(replaceText("absent"))
            awaitTextExists(app.getString(R.string.empty))
            onView(withId(R.id.search)).perform(replaceText(""))
            await { listCount(scenario) > 0 }
            openDetail(scenario)
            assertTrue(app.cache().use.value.offline)
            onView(
                    allOf(
                        withText(R.string.photo_label),
                        isAssignableFrom(MaterialButton::class.java),
                    )
                )
                .check(doesNotExist())
            button(R.string.back)
            backend.offline = false
            await(30_000) { !app.cache().use.value.offline }
            assertTrue(listCount(scenario) > 0)
        }
    }

    @Test
    fun eLoginRejectionRoleRestrictionsLogoutAndExpiredSessionAreHandled() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.email)).perform(replaceText("reader@example.org"))
            onView(withId(R.id.password)).perform(replaceText("incorrect"))
            onView(withId(R.id.sign_in)).perform(scrollTo(), click())
            awaitTextExists("Credenciales de prueba incorrectas")
            backend.accountRole = "VISITANTE"
            onView(withId(R.id.password)).perform(replaceText("fixture"))
            onView(withId(R.id.sign_in)).perform(scrollTo(), click())
            openDetail(scenario)
            assertFalse(app.session.canEdit)
            onView(
                    allOf(
                        withText(R.string.photo_label),
                        isAssignableFrom(MaterialButton::class.java),
                    )
                )
                .check(doesNotExist())
            button(R.string.back)
            openActionBarOverflowOrOptionsMenu(app)
            onView(withText(R.string.sign_out)).perform(click())
            scenario.recreate()
            onView(withId(R.id.sign_in)).check(matches(isDisplayed()))
        }
        app.session.saveSession(LoginResponse("expiring-fixture", 1, "reader@example.org", "AUROR"))
        SystemClock.sleep(1200)
        assertFalse(app.session.hasSession)
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.sign_in)).check(matches(isDisplayed()))
        }
    }

    private fun importSelectedVideo(
        scenario: ActivityScenario<MainActivity>,
        model: MediaDraftViewModel,
        file: File,
    ) {
        val videoUri =
            app.contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "codeforge-instrumented.mp4")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                },
            )!!
        try {
            copyToGallery(file, videoUri)
            scenario.onActivity { model.importMedia(videoUri, true) }
            await { !model.operation.value.busy && model.selected.value != file.absolutePath }
            assertNull(model.operation.value.error)
        } finally {
            app.contentResolver.delete(videoUri, null, null)
        }
    }

    private fun copyToGallery(file: File, uri: android.net.Uri) {
        app.contentResolver.openOutputStream(uri)!!.use { output ->
            file.inputStream().use { it.copyTo(output) }
        }
    }

    private fun editorSession() {
        app.session.saveSession(
            LoginResponse("instrumented-fixture", 3600, "editor@example.org", "AUROR")
        )
    }

    private fun grant(permission: String) {
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName, permission)
    }

    private fun denySystemPermissionIfShown() {
        val device = UiDevice.getInstance(instrumentation)
        device
            .wait(Until.findObject(By.res(Pattern.compile(".*:id/permission_deny_button"))), 5000)
            ?.click()
        device.waitForIdle()
        awaitAppResumed()
    }

    private fun awaitAppResumed() {
        await {
            var resumed = false
            instrumentation.runOnMainSync {
                resumed =
                    androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                        .any { it is MainActivity }
            }
            resumed
        }
    }

    private fun button(title: Int) {
        onView(allOf(withText(title), isAssignableFrom(MaterialButton::class.java)))
            .perform(scrollTo(), click())
    }

    private fun currentFragment(scenario: ActivityScenario<MainActivity>): Fragment? {
        var fragment: Fragment? = null
        scenario.onActivity { activity ->
            fragment =
                (activity.supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment)
                    .childFragmentManager
                    .primaryNavigationFragment
        }
        return fragment
    }

    private inline fun <reified T : ViewModel> viewModel(
        scenario: ActivityScenario<MainActivity>
    ): T {
        var value: T? = null
        scenario.onActivity {
            value = ViewModelProvider(currentFragment(scenario)!!)[T::class.java]
        }
        return value!!
    }

    private fun listCount(scenario: ActivityScenario<MainActivity>): Int {
        var count = 0
        scenario.onActivity {
            count = it.findViewById<RecyclerView>(R.id.characters)?.adapter?.itemCount ?: 0
        }
        return count
    }

    private fun openDetail(scenario: ActivityScenario<MainActivity>) {
        await { listCount(scenario) > 0 }
        onView(withText("Fixture")).perform(click())
        await {
            currentFragment(scenario) is DetailFragment &&
                viewModel<DetailViewModel>(scenario).state.value.data != null
        }
    }

    private fun awaitTextExists(text: String) {
        await {
            try {
                onView(withText(text)).check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
                true
            } catch (_: androidx.test.espresso.NoMatchingViewException) {
                false
            } catch (_: AssertionError) {
                false
            }
        }
    }

    private fun await(timeout: Long = 20_000, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return
            SystemClock.sleep(100)
        }
        fail("Timed out waiting for an instrumented state")
    }

    private fun stretchVideo(input: File): File {
        val output = File.createTempFile("long-test-", ".mp4", app.cacheDir)
        val extractor = MediaExtractor()
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            extractor.setDataSource(input.absolutePath)
            val tracks =
                IntArray(extractor.trackCount) { index ->
                    extractor.selectTrack(index)
                    muxer.addTrack(extractor.getTrackFormat(index))
                }
            muxer.start()
            val buffer = ByteBuffer.allocate(1024 * 1024)
            while (extractor.sampleTrackIndex >= 0) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val info =
                    MediaCodec.BufferInfo().apply {
                        set(0, size, extractor.sampleTime * 4, extractor.sampleFlags)
                    }
                muxer.writeSampleData(tracks[extractor.sampleTrackIndex], buffer, info)
                extractor.advance()
            }
            muxer.stop()
        } finally {
            extractor.release()
            muxer.release()
        }
        return output
    }
}
