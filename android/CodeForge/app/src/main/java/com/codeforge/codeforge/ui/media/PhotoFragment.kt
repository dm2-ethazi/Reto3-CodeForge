package com.codeforge.codeforge.ui.media

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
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
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.ui.common.ApiAccessFragment
import com.codeforge.codeforge.ui.common.CAPTURE_PREVIEW_HEIGHT_DP
import com.codeforge.codeforge.ui.common.LoadingStatusView
import com.codeforge.codeforge.ui.common.UiDimensions
import com.codeforge.codeforge.ui.common.action
import com.codeforge.codeforge.ui.common.application
import com.codeforge.codeforge.ui.common.dp
import com.codeforge.codeforge.ui.common.form
import com.codeforge.codeforge.ui.common.label
import com.codeforge.codeforge.ui.common.loadingStatus
import com.codeforge.codeforge.ui.common.screenBar
import com.codeforge.codeforge.ui.common.scroll
import kotlinx.coroutines.launch

/** Captura o importa un autorretrato y permite revisar y subir el borrador validado. */
class PhotoFragment : ApiAccessFragment() {
    private val model: MediaDraftViewModel by viewModels()
    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null
    private var preview: PreviewView? = null
    private var status: LoadingStatusView? = null
    private var photo: ImageView? = null
    private var currentPortrait: String? = null
    private var shooting = false
    private val gallery =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) model.importMedia(uri, false)
        }
    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else status?.showStatus(getString(R.string.camera_permission_help))
        }

    /**
     * Construye el formulario de captura, la previsualización, el estado y las acciones de
     * selección y envío.
     */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View {
        val form = requireContext().form()
        form.screenBar(R.string.photo_label, R.drawable.ic_camera) {
            model.cancelOperation()
            findNavController().popBackStack()
        }
        form.label(getString(R.string.photo_title), true)
        form.label(getString(R.string.photo_specs)).apply { textSize = UiDimensions.CAPTION_SP }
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
                    requireContext().dp(UiDimensions.PHOTO_INSET_DP),
                    requireContext().dp(UiDimensions.PHOTO_INSET_DP),
                    requireContext().dp(UiDimensions.PHOTO_INSET_DP),
                    requireContext().dp(UiDimensions.PHOTO_INSET_DP),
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
        status = form.loadingStatus()
        form.action(R.string.photo_gallery, sameColor = true) {
            provider?.unbindAll()
            capture = null
            gallery.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.ImageOnly
                )
            )
        }
        form.action(R.string.camera_start, sameColor = true) { requestCamera() }
        form.action(R.string.photo_capture, sameColor = true) { takePhoto() }.tag = "capture"
        form
            .action(R.string.retake, sameColor = true) {
                model.clear()
                requestCamera()
            }
            .tag = "draft"
        form.action(R.string.remove_draft, sameColor = true) { model.clear() }.tag = "draft"
        form
            .action(R.string.send_photo, sameColor = true) { withApiAccess { model.uploadImage() } }
            .tag = "draft"
        form.action(R.string.cancel_upload, sameColor = true) { model.cancelOperation() }.tag = "cancel"
        if (!application.session.canEdit) form.label(getString(R.string.edit_unavailable))
        return requireContext().scroll(form)
    }

    /**
     * Observa borrador y operación mientras la vista está activa para presentar la imagen y el
     * progreso de subida.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            com.codeforge.codeforge.data.common.clientResult {
                val media = application.repository().detail(model.characterId).medios
                currentPortrait =
                    com.codeforge.codeforge.data.model.mediaUrl(
                        application.session.baseUrl,
                        media?.autorretrato ?: media?.retrato,
                    )
                if (model.selected.value == null) showPortrait(null)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.selected.collect { path ->
                        provider?.unbindAll()
                        capture = null
                        showPortrait(path)
                    }
                }
                launch {
                    model.operation.collect { operation ->
                        (preview?.parent as? LinearLayout)?.let { form ->
                            for (index in 0 until form.childCount) {
                                (form.getChildAt(index)
                                        as? com.google.android.material.button.MaterialButton)
                                    ?.let {
                                        it.isEnabled =
                                            (it.tag == "cancel" || !operation.busy) &&
                                                application.session.canEdit
                                        it.isVisible =
                                            when (it.tag) {
                                                "capture" -> capture != null
                                                "draft" -> model.selected.value != null
                                                "cancel" -> operation.busy
                                                else -> true
                                            }
                                    }
                            }
                        }
                        status?.showOperation(operation)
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

    /** Presenta el borrador circular o el retrato actual dentro del marco verde. */
    private fun showPortrait(path: String?) {
        photo?.isVisible = true
        preview?.isVisible = false
        photo?.load(path?.let { java.io.File(it) } ?: currentPortrait) {
            transformations(coil.transform.CircleCropTransformation())
            placeholder(R.drawable.portrait_placeholder)
            error(R.drawable.portrait_placeholder)
            fallback(R.drawable.portrait_placeholder)
        }
        (photo?.parent as? LinearLayout)?.let { form ->
            for (index in 0 until form.childCount) {
                val button = form.getChildAt(index)
                if (button.tag == "draft") button.isVisible = path != null
                if (button.tag == "capture") button.isVisible = false
            }
        }
        status?.showStatus(if (path != null) getString(R.string.photo_preview) else "")
    }

    /** Comprueba permiso de edición y conexión antes de abrir o solicitar acceso a la cámara. */
    private fun requestCamera() {
        if (!application.session.canEdit || application.cache().use.value.offline) {
            status?.showStatus(getString(R.string.edit_unavailable))
            return
        }
        if (
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
            startCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    /**
     * Vincula la cámara frontal y la captura de imagen al ciclo de vida de la vista si sigue
     * iniciada.
     */
    private fun startCamera() {
        if (view == null) return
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
                        (preview?.parent as? LinearLayout)?.let { form ->
                            for (index in 0 until form.childCount) {
                                val button = form.getChildAt(index)
                                if (button.tag == "capture") button.isVisible = true
                            }
                        }
                        status?.showStatus(getString(R.string.camera_ready))
                    }
                    .getOrElse { error ->
                        status?.showStatus(getString(R.string.camera_unavailable))
                    }
            },
            ContextCompat.getMainExecutor(requireContext()),
        )
    }

    /**
     * Captura un JPEG temporal y lo selecciona al completarse; elimina el archivo e informa si la
     * captura falla.
     */
    private fun takePhoto() {
        val imageCapture = capture ?: return
        if (shooting || model.selected.value != null) return
        shooting = true
        status?.showStatus(getString(R.string.taking_photo), loading = true)
        val output = model.newFile("jpg")
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(output).build(),
            ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageSavedCallback {
                /**
                 * Selecciona la captura completada como borrador para revisión y posterior envío.
                 */
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    shooting = false
                    if (view == null) output.delete() else model.select(output)
                }

                /** Elimina la captura fallida y comunica que no se pudo obtener la fotografía. */
                override fun onError(exception: ImageCaptureException) {
                    shooting = false
                    output.delete()
                    if (view != null) status?.showStatus(getString(R.string.camera_unavailable))
                }
            },
        )
    }

    /** Desvincula los casos de uso de cámara al dejar de estar visible la pantalla. */
    override fun onStop() {
        provider?.unbindAll()
        capture = null
        status?.stopLoading()
        super.onStop()
    }

    /** Libera referencias a las vistas de captura y previsualización destruidas. */
    override fun onDestroyView() {
        preview = null
        photo = null
        status = null
        super.onDestroyView()
    }
}
