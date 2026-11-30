package com.codeforge.codeforge.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import coil.load
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.clientResult
import kotlinx.coroutines.launch

class PhotoFragment : ApiAccessFragment() {
    private val model: MediaDraftViewModel by viewModels()
    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null
    private var preview: PreviewView? = null
    private var status: TextView? = null
    private var photo: ImageView? = null
    private var shooting = false
    private val gallery =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) model.importMedia(uri, false)
        }
    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else status?.announceStatus(getString(R.string.camera_permission_help))
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View {
        val form = requireContext().form()
        form
            .action(R.string.back) {
                model.cancelOperation()
                findNavController().popBackStack()
            }
            .tag = "cancel"
        form.label(getString(R.string.photo_label), true)
        status = form.label(getString(R.string.camera_permission_help))
        preview =
            PreviewView(requireContext()).also {
                it.setBackgroundResource(R.drawable.bg_media_frame)
                it.clipToOutline = true
                it.layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        requireContext().dp(CAPTURE_PREVIEW_HEIGHT_DP),
                    )
                it.contentDescription = getString(R.string.camera_preview)
                form.addView(it)
            }
        photo =
            ImageView(requireContext()).also {
                it.setBackgroundResource(R.drawable.bg_media_frame)
                it.clipToOutline = true
                it.setPadding(
                    requireContext().dp(FORM_MARGIN_DP),
                    requireContext().dp(FIELD_SPACING_DP),
                    requireContext().dp(FORM_MARGIN_DP),
                    requireContext().dp(FIELD_SPACING_DP),
                )
                it.layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        requireContext().dp(CAPTURE_PREVIEW_HEIGHT_DP),
                    )
                it.scaleType = ImageView.ScaleType.FIT_CENTER
                it.contentDescription = getString(R.string.photo_preview)
                form.addView(it)
            }
        form.action(R.string.camera_start) { requestCamera() }
        form.action(R.string.photo_capture) { takePhoto() }
        form.action(R.string.photo_gallery) {
            provider?.unbindAll()
            capture = null
            gallery.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.ImageOnly
                )
            )
        }
        form.action(R.string.retake) {
            model.clear()
            requestCamera()
        }
        form.action(R.string.send_photo) { withApiAccess { model.uploadImage() } }
        form.action(R.string.cancel_upload) { model.cancelOperation() }.tag = "cancel"
        return requireContext().scroll(form)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.selected.collect { path ->
                        photo?.isVisible = path != null
                        preview?.isVisible = path == null
                        if (path != null) {
                            provider?.unbindAll()
                            photo?.load(java.io.File(path))
                            status?.announceStatus(getString(R.string.photo_preview))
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
                        if (operation.busy)
                            status?.announceStatus(
                                getString(R.string.upload_progress, operation.progress)
                            )
                        if (operation.cancelled)
                            status?.announceStatus(getString(R.string.upload_cancelled))
                        operation.error?.let {
                            status?.announceStatus(it.userMessage(requireContext()))
                        }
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

    private fun requestCamera() {
        if (!application.session.canEdit || application.cache().use.value.offline) {
            status?.announceStatus(getString(R.string.edit_unavailable))
            return
        }
        if (
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
            startCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        if (view == null) return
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
                clientResult {
                        val cameraProvider = future.get().also { provider = it }
                        cameraProvider.unbindAll()
                        val live =
                            Preview.Builder().build().also {
                                it.setSurfaceProvider(preview?.surfaceProvider)
                            }
                        capture =
                            ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()
                        cameraProvider.bindToLifecycle(
                            viewLifecycleOwner,
                            CameraSelector.DEFAULT_FRONT_CAMERA,
                            live,
                            capture,
                        )
                        preview?.isVisible = true
                        photo?.isVisible = false
                        status?.announceStatus(getString(R.string.camera_ready))
                    }
                    .getOrElse { error ->
                        status?.announceStatus(getString(R.string.camera_unavailable))
                    }
            },
            ContextCompat.getMainExecutor(requireContext()),
        )
    }

    private fun takePhoto() {
        val imageCapture = capture ?: return
        if (shooting || model.selected.value != null) return
        shooting = true
        val output = model.newFile("jpg")
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(output).build(),
            ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    shooting = false
                    if (view == null) output.delete() else model.select(output)
                }

                override fun onError(exception: ImageCaptureException) {
                    shooting = false
                    output.delete()
                    if (view != null) status?.announceStatus(getString(R.string.camera_unavailable))
                }
            },
        )
    }

    override fun onStop() {
        provider?.unbindAll()
        capture = null
        super.onStop()
    }

    override fun onDestroyView() {
        preview = null
        photo = null
        status = null
        super.onDestroyView()
    }
}
