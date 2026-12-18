package com.codeforge.codeforge.ui.media

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.logging.AppFileLogger
import com.codeforge.codeforge.data.media.MediaPolicy
import com.codeforge.codeforge.ui.common.ApiAccessFragment
import com.codeforge.codeforge.ui.common.CAPTURE_PREVIEW_HEIGHT_DP
import com.codeforge.codeforge.ui.common.LoadingStatusView
import com.codeforge.codeforge.ui.common.action
import com.codeforge.codeforge.ui.common.application
import com.codeforge.codeforge.ui.common.dp
import com.codeforge.codeforge.ui.common.form
import com.codeforge.codeforge.ui.common.label
import com.codeforge.codeforge.ui.common.loadingStatus
import com.codeforge.codeforge.ui.common.scroll
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Graba o importa un vídeo de presentación, muestra su borrador y coordina el envío con límite de un minuto. */
class VideoFragment : ApiAccessFragment() {
    private val model: MediaDraftViewModel by viewModels()
    private var provider: ProcessCameraProvider? = null
    private var recorder: Recorder? = null
    private var recording: Recording? = null
    private var recordingTimer: kotlinx.coroutines.Job? = null
    private var timeLimitReached = false
    private var preview: PreviewView? = null
    private var playerContainer: FrameLayout? = null
    private var player: VideoView? = null
    private var videoThumbnail: ImageView? = null
    private var thumbnailJob: kotlinx.coroutines.Job? = null
    private var playbackTimeoutJob: kotlinx.coroutines.Job? = null
    private var playerPrepared = false
    private var status: LoadingStatusView? = null
    private var videoStatus: LoadingStatusView? = null
    private var discardRecording = false
    private var starting = false
    private var recordButton: com.google.android.material.button.MaterialButton? = null
    private val gallery =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) model.importMedia(uri, true)
        }
    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasRecordingPermissions()) startCamera()
            else status?.showStatus(getString(R.string.video_permission_help))
        }

    /**
     * Construye el formulario con cámara, reproductor de borrador, estado y acciones de grabación e
     * importación.
     */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View {
        val form = requireContext().form()
        form
            .action(R.string.back, sameColor = true) {
                model.cancelOperation()
                findNavController().popBackStack()
            }
            .tag = "cancel"
        form.label(getString(R.string.video_label), true)
        status = form.loadingStatus().apply { showStatus(getString(R.string.video_permission_help)) }
        preview =
            PreviewView(requireContext()).also {
                it.setBackgroundResource(R.drawable.bg_media_frame)
                it.clipToOutline = true
                it.isVisible = false
                it.layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        requireContext().dp(CAPTURE_PREVIEW_HEIGHT_DP),
                    )
                it.contentDescription = getString(R.string.camera_preview)
                form.addView(it)
            }
        val videoPlayer = createVideoPlayer(
            form,
            onLoading = { loading ->
                val waitingForPreview =
                    loading && !playerPrepared && videoThumbnail?.drawable == null
                videoStatus?.showStatus(
                    if (waitingForPreview) getString(R.string.preparing_video) else "",
                    loading = waitingForPreview,
                )
            },
            onPrepared = {
                playerPrepared = true
                playbackTimeoutJob?.cancel()
                videoStatus?.showStatus("")
            },
            onError = { what, extra ->
                playerPrepared = false
                playbackTimeoutJob?.cancel()
                videoStatus?.showStatus("")
                AppFileLogger.warn(
                    "VideoPreview",
                    "MediaPlayer error (what=$what, extra=$extra)",
                )
                status?.showStatus(getString(R.string.media_error))
            },
            onFirstFrame = {
                videoThumbnail?.isVisible = false
                AppFileLogger.info("VideoPreview", "First video frame rendered")
            },
        )
        playerContainer = videoPlayer.container
        player = videoPlayer.player
        videoThumbnail = videoPlayer.thumbnail
        videoStatus = form.loadingStatus()
        form.action(R.string.video_camera_start, sameColor = true) { requestCamera() }
        recordButton =
            form.action(R.string.record_video, sameColor = true) { toggleRecording() }.apply {
                isEnabled = false
            }
        form.action(R.string.video_gallery, sameColor = true) {
            discardRecording = true
            recording?.stop()
            recording?.close()
            recording = null
            provider?.unbindAll()
            recorder = null
            preview?.isVisible = false
            updateRecordButton()
            gallery.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.VideoOnly
                )
            )
        }
        form.action(R.string.retake_video, sameColor = true) {
            discardRecording = true
            recording?.stop()
            model.clear()
            requestCamera()
        }
        form.action(R.string.send_video, sameColor = true) {
            withApiAccess { model.uploadVideo() }
        }
        form.action(R.string.cancel_upload, sameColor = true) { model.cancelOperation() }.tag = "cancel"
        return requireContext().scroll(form)
    }

    /**
     * Observa selección y subida para alternar cámara y reproducción, actualizar controles y volver tras
     * completar el envío.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.selected.collect { path ->
                        updateRecordButton()
                        thumbnailJob?.cancel()
                        playbackTimeoutJob?.cancel()
                        playerPrepared = false
                        preview?.isVisible = false
                        playerContainer?.isVisible = path != null
                        videoThumbnail?.apply {
                            setImageDrawable(null)
                            isVisible = path != null
                        }
                        videoStatus?.showStatus(
                            if (path != null) getString(R.string.preparing_video) else "",
                            loading = path != null,
                        )
                        if (path != null) {
                            provider?.unbindAll()
                            player?.stopPlayback()
                            player?.setVideoPath(path)
                            playbackTimeoutJob =
                                viewLifecycleOwner.lifecycleScope.launch {
                                    kotlinx.coroutines.delay(PLAYBACK_PREPARATION_TIMEOUT_MILLIS)
                                    if (model.selected.value == path && !playerPrepared) {
                                        videoStatus?.showStatus("")
                                        AppFileLogger.warn(
                                            "VideoPreview",
                                            "Playback preparation timed out; thumbnail remains visible",
                                        )
                                    }
                                }
                            thumbnailJob =
                                viewLifecycleOwner.lifecycleScope.launch {
                                    val bitmap = extractVideoThumbnail(path)
                                    if (model.selected.value == path) {
                                        videoThumbnail?.setImageBitmap(bitmap)
                                        videoStatus?.showStatus("")
                                        if (bitmap == null) {
                                            AppFileLogger.warn(
                                                "VideoPreview",
                                                "Could not extract a video thumbnail",
                                            )
                                            status?.showStatus(getString(R.string.media_error))
                                        } else {
                                            AppFileLogger.info(
                                                "VideoPreview",
                                                "Video thumbnail extracted",
                                            )
                                        }
                                    }
                                }
                            status?.showStatus(getString(R.string.video_preview))
                        } else {
                            player?.stopPlayback()
                        }
                    }
                }
                launch {
                    model.operation.collect { operation ->
                        (preview?.parent as? LinearLayout)?.let { form ->
                            for (index in 0 until form.childCount) {
                                (form.getChildAt(index)
                                        as? com.google.android.material.button.MaterialButton)
                                    ?.let { it.isEnabled = it.tag == "cancel" || !operation.busy }
                            }
                        }
                        status?.showOperation(operation)
                        updateRecordButton()
                        if (operation.complete) {
                            findNavController()
                                .previousBackStackEntry
                                ?.savedStateHandle
                                ?.set("characterChanged", true)
                            findNavController().popBackStack()
                        }
                    }
                }
            }
        }
    }

    /** Comprueba que estén concedidos tanto el permiso de cámara como el de micrófono. */
    private fun hasRecordingPermissions(): Boolean =
        listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO).all {
            ContextCompat.checkSelfPermission(requireContext(), it) ==
                PackageManager.PERMISSION_GRANTED
        }

    /**
     * Exige una sesión editable conectada y obtiene los permisos de cámara y audio antes de iniciar la
     * captura.
     */
    private fun requestCamera() {
        if (!application.session.canEdit || application.cache().use.value.offline) {
            status?.showStatus(getString(R.string.edit_unavailable))
            return
        }
        if (hasRecordingPermissions()) startCamera()
        else
            permission.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    /** Vincula cámara frontal, vista previa y grabador SD al ciclo de vida si la pantalla sigue activa. */
    private fun startCamera() {
        if (view == null || recording != null) return
        status?.showStatus(getString(R.string.opening_camera), loading = true)
        val future = ProcessCameraProvider.getInstance(requireContext())
        future.addListener(
            {
                if (
                    view == null ||
                        !viewLifecycleOwner.lifecycle.currentState.isAtLeast(
                            Lifecycle.State.STARTED
                        )
                )
                    return@addListener
                preview?.isVisible = true
                clientResult {
                        provider = future.get().also { it.unbindAll() }
                        val live =
                            Preview.Builder().build().also {
                                it.setSurfaceProvider(preview?.surfaceProvider)
                            }
                        val output =
                            Recorder.Builder()
                                .setQualitySelector(
                                    QualitySelector.from(
                                        Quality.SD,
                                        FallbackStrategy.higherQualityOrLowerThan(Quality.SD),
                                    )
                                )
                                .build()
                        recorder = output
                        provider?.bindToLifecycle(
                            viewLifecycleOwner,
                            CameraSelector.DEFAULT_FRONT_CAMERA,
                            live,
                            VideoCapture.withOutput(output),
                        )
                        preview?.isVisible = true
                        player?.isVisible = false
                        status?.showStatus(getString(R.string.camera_ready))
                        updateRecordButton()
                    }
                    .getOrElse { error ->
                        preview?.isVisible = false
                        status?.showStatus(getString(R.string.camera_unavailable))
                    }
            },
            ContextCompat.getMainExecutor(requireContext()),
        )
    }

    /** Detiene una grabación activa o inicia una nueva si hay permisos y no existe un borrador seleccionado. */
    private fun toggleRecording() {
        when {
            recording != null -> {
                starting = true
                updateRecordButton()
                recording?.stop()
            }
            starting || model.selected.value != null -> Unit
            !hasRecordingPermissions() -> requestCamera()
            else -> recorder?.let { beginRecording(it) }
        }
    }

    /** Inicia una captura MP4 con audio, límites de duración y tamaño, y borra el temporal si el inicio falla. */
    private fun beginRecording(activeRecorder: Recorder) {
        if (
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            requestCamera()
            return
        }
        val file = model.newFile("mp4")
        starting = true
        updateRecordButton()
        status?.showStatus(getString(R.string.starting_recording), loading = true)
        discardRecording = false
        timeLimitReached = false
        clientResult {
                val options =
                    FileOutputOptions.Builder(file)
                        .setDurationLimitMillis(MediaPolicy.VIDEO_MAX_MILLIS)
                        .setFileSizeLimit(MediaPolicy.VIDEO_MAX_BYTES)
                        .build()
                recording =
                    activeRecorder
                        .prepareRecording(requireContext(), options)
                        .withAudioEnabled()
                        .start(ContextCompat.getMainExecutor(requireContext())) { event ->
                            onRecordingEvent(event, file)
                        }
            }
            .getOrElse { error ->
                file.delete()
                starting = false
                updateRecordButton()
                status?.showStatus(getString(R.string.camera_unavailable))
            }
    }

    /**
     * Actualiza el temporizador y procesa el cierre, conservando capturas válidas incluso al alcanzar el
     * límite.
     */
    private fun onRecordingEvent(event: VideoRecordEvent, file: File) {
        when (event) {
            is VideoRecordEvent.Start -> {
                starting = false
                updateRecordButton()
                status?.stopLoading()
                recordingTimer =
                    viewLifecycleOwner.lifecycleScope.launch {
                        val started = android.os.SystemClock.elapsedRealtime()
                        val deadline = started + MediaPolicy.VIDEO_MAX_MILLIS
                        while (android.os.SystemClock.elapsedRealtime() < deadline) {
                            val seconds =
                                ((android.os.SystemClock.elapsedRealtime() - started) /
                                        MILLIS_PER_SECOND)
                                    .toInt()
                            status?.showStatus(getString(R.string.recording_time, seconds))
                            kotlinx.coroutines.delay(TIMER_TICK_MILLIS)
                        }
                        timeLimitReached = true
                        recording?.stop()
                    }
            }
            is VideoRecordEvent.Finalize -> {
                recordingTimer?.cancel()
                starting = false
                recording?.close()
                recording = null
                updateRecordButton()
                val limit =
                    timeLimitReached ||
                        event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED ||
                        event.error == VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED
                val unusable = event.hasError() && !limit
                if (discardRecording || view == null || unusable) {
                    file.delete()
                    if (view != null) status?.showStatus(
                        getString(if (unusable) R.string.camera_unavailable else R.string.video_permission_help)
                    )
                } else {
                    model.select(file)
                    if (limit) status?.showStatus(getString(R.string.recording_limit))
                }
            }
            else -> Unit
        }
    }

    /**
     * Cancela temporizador, descarta una captura en curso y detiene cámara y reproducción al ocultarse la
     * pantalla.
     */
    override fun onStop() {
        discardRecording = true
        recordingTimer?.cancel()
        recording?.stop()
        recording?.close()
        recording = null
        provider?.unbindAll()
        recorder = null
        updateRecordButton()
        player?.stopPlayback()
        thumbnailJob?.cancel()
        playbackTimeoutJob?.cancel()
        status?.stopLoading()
        videoStatus?.showStatus("")
        super.onStop()
    }

    /** Libera referencias a la previsualización, al reproductor y al texto de estado. */
    override fun onDestroyView() {
        recordButton = null
        preview = null
        playerContainer = null
        player = null
        videoThumbnail = null
        thumbnailJob = null
        playbackTimeoutJob = null
        playerPrepared = false
        status = null
        videoStatus = null
        super.onDestroyView()
    }

    /** Distingue grabar y detener, y bloquea la captura mientras la cámara o el borrador no estén listos. */
    private fun updateRecordButton() {
        recordButton?.apply {
            setText(if (recording != null) R.string.stop_recording else R.string.record_video)
            isEnabled = recorder != null && !starting && !model.operation.value.busy &&
                model.selected.value == null && application.session.canEdit
        }
    }
}

private const val MILLIS_PER_SECOND = 1000L
private const val TIMER_TICK_MILLIS = 250L

/**
 * Añade un reproductor de borrador, una imagen de respaldo y controles nativos con notificaciones.
 *
 * @param form Contenedor al que se añade el reproductor con las dimensiones comunes de vista previa.
 * @param onLoading Recibe true al comenzar el buffering y false al terminar o quedar preparado el vídeo.
 * @param onError Presenta el fallo y detiene cualquier indicador de espera asociado a la vista previa.
 * @return Vistas del reproductor y su imagen inicial, listas para recibir la ruta del borrador.
 */
private data class VideoPlayerViews(
    val container: FrameLayout,
    val player: VideoView,
    val thumbnail: ImageView,
)

private fun createVideoPlayer(
    form: LinearLayout,
    onLoading: (Boolean) -> Unit,
    onPrepared: () -> Unit,
    onError: (Int, Int) -> Unit,
    onFirstFrame: () -> Unit,
): VideoPlayerViews {
    val container =
        FrameLayout(form.context).apply {
            setBackgroundResource(R.drawable.bg_media_frame)
            clipToOutline = true
            clipChildren = true
            isVisible = false
            layoutParams =
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    form.context.dp(CAPTURE_PREVIEW_HEIGHT_DP),
                )
        }
    val video =
        VideoView(form.context).apply {
            contentDescription = form.context.getString(R.string.video_preview)
            setMediaController(
                MediaController(form.context).also { controller -> controller.setAnchorView(this) }
            )
            setOnPreparedListener { mediaPlayer ->
                mediaPlayer.isLooping = true
                onPrepared()
                onLoading(false)
                start()
            }
            setOnInfoListener { _, what, _ ->
                when (what) {
                    android.media.MediaPlayer.MEDIA_INFO_BUFFERING_START -> onLoading(true)
                    android.media.MediaPlayer.MEDIA_INFO_BUFFERING_END -> onLoading(false)
                    android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> onFirstFrame()
                }
                false
            }
            setOnErrorListener { _, what, extra ->
                onLoading(false)
                onError(what, extra)
                true
            }
        }
    val thumbnail =
        ImageView(form.context).apply {
            isVisible = false
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = form.context.getString(R.string.video_preview)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    container.addView(
        video,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ),
    )
    container.addView(
        thumbnail,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ),
    )
    form.addView(container)
    return VideoPlayerViews(container, video, thumbnail)
}

/** Extrae en IO el primer fotograma para que el borrador tenga una vista visible mientras se prepara. */
private suspend fun extractVideoThumbnail(path: String): Bitmap? =
    withContext(Dispatchers.IO) {
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            retriever.getFrameAtTime(
                0L,
                android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
            )
        } catch (_: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
    }

private const val PLAYBACK_PREPARATION_TIMEOUT_MILLIS = 8_000L
