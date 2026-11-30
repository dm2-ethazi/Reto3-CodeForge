package com.codeforge.codeforge.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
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
import com.codeforge.codeforge.data.MediaPolicy
import kotlinx.coroutines.launch
import java.io.File

class VideoFragment : ApiAccessFragment() {
    private val model: MediaDraftViewModel by viewModels()
    private var provider: ProcessCameraProvider? = null
    private var recorder: Recorder? = null
    private var recording: Recording? = null
    private var preview: PreviewView? = null
    private var player: VideoView? = null
    private var status: TextView? = null
    private var discardRecording = false
    private var starting = false
    private val gallery = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.importVideo(uri)
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasRecordingPermissions()) startCamera() else status?.announceStatus(getString(R.string.video_permission_help))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val form = requireContext().form()
        form.action(R.string.back) { model.cancelOperation(); findNavController().popBackStack() }.tag = "cancel"
        form.label(getString(R.string.video_label), true)
        status = form.label(getString(R.string.video_permission_help))
        preview = PreviewView(requireContext()).also {
            it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, requireContext().dp(300))
            it.contentDescription = getString(R.string.camera_preview)
            form.addView(it)
        }
        player = VideoView(requireContext()).also {
            it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, requireContext().dp(300))
            it.contentDescription = getString(R.string.video_preview)
            it.setMediaController(MediaController(requireContext()).apply { setAnchorView(it) })
            it.setOnErrorListener { _, _, _ -> status?.announceStatus(getString(R.string.media_error)); true }
            form.addView(it)
        }
        form.action(R.string.camera_start) { requestCamera() }
        form.action(R.string.record_video) { toggleRecording() }
        form.action(R.string.video_gallery) {
            discardRecording = true; recording?.stop(); recording?.close(); recording = null
            provider?.unbindAll(); recorder = null
            gallery.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }
        form.action(R.string.retake) {
            discardRecording = true; recording?.stop(); model.clear(); requestCamera()
        }
        form.action(R.string.send_video) { withApiAccess { model.uploadVideo() } }
        form.action(R.string.cancel_upload) { model.cancelOperation() }.tag = "cancel"
        return requireContext().scroll(form)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.selected.collect { path ->
                    player?.isVisible = path != null
                    preview?.isVisible = path == null
                    if (path != null) {
                        provider?.unbindAll()
                        player?.setVideoPath(path)
                        status?.announceStatus(getString(R.string.video_preview))
                    }
                } }
                launch { model.operation.collect { operation ->
                    (preview?.parent as? LinearLayout)?.let { form ->
                        for (index in 0 until form.childCount) {
                            (form.getChildAt(index) as? com.google.android.material.button.MaterialButton)?.let { it.isEnabled = it.tag == "cancel" || !operation.busy }
                        }
                    }
                    if (operation.busy) status?.announceStatus(getString(R.string.upload_progress, operation.progress))
                    if (operation.cancelled) status?.announceStatus(getString(R.string.upload_cancelled))
                    operation.error?.let { status?.announceStatus(it.userMessage(requireContext())) }
                    if (operation.complete) {
                        findNavController().previousBackStackEntry?.savedStateHandle?.set("characterChanged", true)
                        findNavController().popBackStack()
                    }
                } }
            }
        }
    }

    private fun hasRecordingPermissions(): Boolean = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO).all {
        ContextCompat.checkSelfPermission(requireContext(), it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestCamera() {
        if (!application.session.canEdit || application.cache().use.value.offline) {
            status?.announceStatus(getString(R.string.edit_unavailable)); return
        }
        if (hasRecordingPermissions()) startCamera()
        else permission.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun startCamera() {
        if (view == null || recording != null) return
        val future = ProcessCameraProvider.getInstance(requireContext())
        future.addListener({
            if (view == null || !viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@addListener
            try {
                provider = future.get().also { it.unbindAll() }
                val live = Preview.Builder().build().also { it.setSurfaceProvider(preview?.surfaceProvider) }
                val output = Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.SD)).build()
                recorder = output
                provider?.bindToLifecycle(viewLifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, live, VideoCapture.withOutput(output))
                preview?.isVisible = true; player?.isVisible = false
                status?.announceStatus(getString(R.string.camera_ready))
            } catch (error: Exception) { status?.announceStatus(getString(R.string.camera_unavailable)) }
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun toggleRecording() {
        recording?.let { it.stop(); return }
        if (starting || model.selected.value != null) return
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestCamera(); return
        }
        val activeRecorder = recorder ?: return
        val file = model.newFile("mp4")
        starting = true
        discardRecording = false
        try {
            val options = FileOutputOptions.Builder(file).setDurationLimitMillis(MediaPolicy.VIDEO_MAX_MILLIS)
                .setFileSizeLimit(MediaPolicy.VIDEO_MAX_BYTES).build()
            recording = activeRecorder.prepareRecording(requireContext(), options).withAudioEnabled()
                .start(ContextCompat.getMainExecutor(requireContext())) { event -> onRecordingEvent(event, file) }
        } catch (error: Exception) {
            file.delete(); starting = false
            status?.announceStatus(getString(R.string.camera_unavailable))
        }
    }

    private fun onRecordingEvent(event: VideoRecordEvent, file: File) {
        when (event) {
            is VideoRecordEvent.Status -> status?.announceStatus(getString(R.string.recording_time, (event.recordingStats.recordedDurationNanos / 1_000_000_000).toInt()))
            is VideoRecordEvent.Finalize -> {
                starting = false
                recording?.close(); recording = null
                val limit = event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED || event.error == VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED
                if (discardRecording || view == null || (event.hasError() && !limit)) file.delete()
                else {
                    model.select(file)
                    if (limit) status?.announceStatus(getString(R.string.recording_limit))
                }
            }
        }
    }

    override fun onStop() {
        discardRecording = true; recording?.stop(); recording?.close(); recording = null
        provider?.unbindAll(); recorder = null; player?.stopPlayback()
        super.onStop()
    }
    override fun onDestroyView() { preview = null; player = null; status = null; super.onDestroyView() }
}
