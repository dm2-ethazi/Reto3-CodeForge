package com.codeforge.codeforge.ui.location

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.common.clientResult
import com.codeforge.codeforge.data.media.MediaPolicy
import com.codeforge.codeforge.ui.common.ApiAccessFragment
import com.codeforge.codeforge.ui.common.LoadingStatusView
import com.codeforge.codeforge.ui.common.UiDimensions
import com.codeforge.codeforge.ui.common.action
import com.codeforge.codeforge.ui.common.dp
import com.codeforge.codeforge.ui.common.eyebrow
import com.codeforge.codeforge.ui.common.form
import com.codeforge.codeforge.ui.common.input
import com.codeforge.codeforge.ui.common.label
import com.codeforge.codeforge.ui.common.loadingStatus
import com.codeforge.codeforge.ui.common.screenBar
import com.codeforge.codeforge.ui.common.scroll
import com.codeforge.codeforge.ui.common.userMessage
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.launch

/**
 * Formulario de ubicación manual o GPS con permisos, precisión y guardado en la ficha del
 * personaje.
 */
class LocationFragment : ApiAccessFragment() {
    private val model: LocationViewModel by viewModels()
    private val client by lazy {
        LocationServices.getFusedLocationProviderClient(requireActivity())
    }
    private var tracking = false
    private var waitingForFix = false
    private var precision: LoadingStatusView? = null
    private val callback =
        object : LocationCallback() {
            /**
             * Finaliza la espera del primer punto GPS y actualiza el borrador y la precisión
             * recibida.
             */
            override fun onLocationResult(result: LocationResult) {
                if (view == null || !tracking) return
                result.lastLocation?.let {
                    waitingForFix = false
                    model.coordinates(it.latitude, it.longitude, it.accuracy)
                    precision?.showStatus(getString(R.string.location_accuracy, it.accuracy))
                }
            }
        }
    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            startLocation()
        }

    /** Construye campos, acciones y observadores diferidos del formulario de ubicación. */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View {
        val form = requireContext().form()
        form.screenBar(R.string.location_eyebrow, R.drawable.ic_location) {
            findNavController().popBackStack()
        }
        form.label(getString(R.string.location_title), true)
        form.label(getString(R.string.location_subtitle)).apply {
            textSize = UiDimensions.CAPTION_SP
        }
        form.locationIllustration()
        val coordinates = form.coordinateLabel()
        precision = form.loadingStatus()
        form
            .action(R.string.gps_toggle, sameColor = true) { toggleLocation() }
            .setIconResource(R.drawable.ic_location)
        form.eyebrow(R.string.manual_coordinates)
        val numberType =
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
        val coordinateFields = android.widget.LinearLayout(requireContext())
        val latitude = coordinateFields.input(R.string.latitude_label, numberType)
        val longitude = coordinateFields.input(R.string.longitude_label, numberType)
        for (index in 0 until coordinateFields.childCount) {
            coordinateFields.getChildAt(index).layoutParams =
                android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply {
                        if (index == 0)
                            marginEnd = requireContext().dp(UiDimensions.SPACE_MEDIUM_DP)
                    }
        }
        form.addView(coordinateFields)
        latitude.typeface = android.graphics.Typeface.MONOSPACE
        longitude.typeface = android.graphics.Typeface.MONOSPACE
        val place = form.input(R.string.place_name)
        (place.parent.parent as com.google.android.material.textfield.TextInputLayout).apply {
            isCounterEnabled = true
            counterMaxLength = MediaPolicy.PLACE_MAX_LENGTH
            layoutParams =
                android.widget.LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = requireContext().dp(UiDimensions.SPACE_LARGE_DP) }
        }
        place.filters = arrayOf(android.text.InputFilter.LengthFilter(MediaPolicy.PLACE_MAX_LENGTH))
        latitude.setText(model.state.value.latitude)
        longitude.setText(model.state.value.longitude)
        place.setText(model.state.value.place)
        latitude.doAfterTextChanged { model.update("latitude", it?.toString().orEmpty()) }
        longitude.doAfterTextChanged { model.update("longitude", it?.toString().orEmpty()) }
        place.doAfterTextChanged { model.update("place", it?.toString().orEmpty()) }
        val message = form.loadingStatus()
        val save =
            form.action(R.string.save_location, sameColor = true) {
                withApiAccess { model.save() }
            }
        viewLifecycleOwnerLiveSetup = {
            observeDraft(latitude to longitude, place, coordinates, message, save)
        }
        return requireContext().scroll(form)
    }

    /**
     * Enlaza el borrador con los campos y mantiene la confirmación accesible durante el guardado.
     */
    private fun observeDraft(
        editors:
            Pair<
                com.google.android.material.textfield.TextInputEditText,
                com.google.android.material.textfield.TextInputEditText,
            >,
        place: com.google.android.material.textfield.TextInputEditText,
        coordinates: android.widget.TextView,
        message: LoadingStatusView,
        save: com.google.android.material.button.MaterialButton,
    ) {
        val (latitude, longitude) = editors
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { draft ->
                    coordinates.text =
                        listOf(draft.latitude, draft.longitude)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                    coordinates.isVisible = coordinates.text.isNotBlank()
                    if (latitude.text?.toString() != draft.latitude)
                        latitude.setText(draft.latitude)
                    if (longitude.text?.toString() != draft.longitude)
                        longitude.setText(draft.longitude)
                    if (place.text?.toString() != draft.place) place.setText(draft.place)
                    if (!waitingForFix)
                        draft.accuracy?.let {
                            precision?.showStatus(getString(R.string.location_accuracy, it))
                        }
                    save.isEnabled = !draft.busy
                    message.showStatus(
                        if (draft.busy) getString(R.string.saving_location)
                        else draft.error?.userMessage(requireContext()).orEmpty(),
                        loading = draft.busy,
                    )
                    if (draft.complete) {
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

    /** Marco ilustrado de ubicación; las coordenadas reales se muestran por separado. */
    private fun android.widget.LinearLayout.locationIllustration() {
        addView(
            android.widget.ImageView(context).apply {
                setImageResource(R.drawable.location_illustration)
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                contentDescription = getString(R.string.location_illustration)
                setBackgroundResource(R.drawable.bg_media_frame)
                clipToOutline = true
            },
            android.widget.LinearLayout.LayoutParams(
                    -1,
                    context.dp(UiDimensions.LOCATION_PREVIEW_DP),
                )
                .apply {
                    topMargin = context.dp(UiDimensions.SPACE_LARGE_DP)
                    bottomMargin = context.dp(UiDimensions.SPACE_MEDIUM_DP)
                },
        )
    }

    /** Coordenadas seleccionadas, con tipografía tabular y color de acento. */
    private fun android.widget.LinearLayout.coordinateLabel(): android.widget.TextView {
        val coordinates =
            label("").apply {
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = UiDimensions.CAPTION_SP
                setTextColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        this,
                        com.google.android.material.R.attr.colorSecondary,
                    )
                )
            }
        return coordinates
    }

    private var viewLifecycleOwnerLiveSetup: (() -> Unit)? = null

    /**
     * Activa la observación preparada cuando el propietario del ciclo de vida de la vista ya
     * existe.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwnerLiveSetup?.invoke()
    }

    /** Detiene el seguimiento activo o solicita permisos y comienza a recibir coordenadas. */
    private fun toggleLocation() {

        if (tracking) stopLocation()
        else {
            val fine =
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.ACCESS_FINE_LOCATION,
                )
            val coarse =
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            if (
                fine == PackageManager.PERMISSION_GRANTED ||
                    coarse == PackageManager.PERMISSION_GRANTED
            )
                startLocation()
            else
                permission.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    )
                )
        }
    }

    /**
     * Solicita actualizaciones GPS con precisión acorde al permiso concedido. Mantiene el anillo de
     * espera hasta recibir el primer punto o hasta que se detenga el seguimiento o falle la
     * solicitud.
     */
    private fun startLocation() {
        val fine =
            ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        val coarse =
            ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            precision?.showStatus(getString(R.string.location_help))
            return
        }
        clientResult {
                tracking = true
                waitingForFix = true
                precision?.showStatus(getString(R.string.location_waiting), loading = true)
                val request =
                    LocationRequest.Builder(
                            if (fine) Priority.PRIORITY_HIGH_ACCURACY
                            else Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                            GPS_INTERVAL_MILLIS,
                        )
                        .setMinUpdateIntervalMillis(GPS_MIN_INTERVAL_MILLIS)
                        .build()
                client
                    .requestLocationUpdates(request, callback, Looper.getMainLooper())
                    .addOnFailureListener {
                        tracking = false
                        waitingForFix = false
                        precision?.showStatus(getString(R.string.location_help))
                    }
            }
            .getOrElse { error ->
                tracking = false
                waitingForFix = false
                precision?.showStatus(getString(R.string.location_help))
            }
    }

    /**
     * Detiene las actualizaciones y la animación GPS, conservando la última precisión si está
     * disponible.
     */
    private fun stopLocation() {
        client.removeLocationUpdates(callback)
        tracking = false
        waitingForFix = false
        precision?.showStatus(
            model.state.value.accuracy?.let { getString(R.string.location_accuracy, it) }
                ?: getString(R.string.location_help)
        )
    }

    /** Detiene las actualizaciones de ubicación cuando la pantalla deja de estar visible. */
    override fun onStop() {
        stopLocation()
        super.onStop()
    }

    /**
     * Descarta la configuración diferida y la vista de precisión asociadas al formulario destruido.
     */
    override fun onDestroyView() {
        viewLifecycleOwnerLiveSetup = null
        precision = null
        super.onDestroyView()
    }
}

private const val GPS_INTERVAL_MILLIS = 2000L
private const val GPS_MIN_INTERVAL_MILLIS = 1000L
