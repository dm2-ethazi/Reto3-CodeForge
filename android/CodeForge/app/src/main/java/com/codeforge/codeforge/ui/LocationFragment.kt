package com.codeforge.codeforge.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.MediaPolicy
import com.codeforge.codeforge.data.clientResult
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.launch

/** Formulario de ubicación manual o GPS con permisos, precisión y guardado en la ficha del personaje. */
class LocationFragment : ApiAccessFragment() {
    private val model: LocationViewModel by viewModels()
    private val client by lazy {
        LocationServices.getFusedLocationProviderClient(requireActivity())
    }
    private var tracking = false
    private var precision: TextView? = null
    private val callback =
        object : LocationCallback() {
            /** Traslada la última ubicación recibida al borrador y anuncia la precisión de la medición. */
            override fun onLocationResult(result: LocationResult) {
                if (view == null || !tracking) return
                result.lastLocation?.let {
                    model.coordinates(it.latitude, it.longitude, it.accuracy)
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
        form.action(R.string.back) { findNavController().popBackStack() }
        form.label(getString(R.string.place_label), true)
        form.label(getString(R.string.location_help))
        val numberType =
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
        val latitude = form.input(R.string.latitude_label, numberType)
        val longitude = form.input(R.string.longitude_label, numberType)
        latitude.typeface = android.graphics.Typeface.MONOSPACE
        longitude.typeface = android.graphics.Typeface.MONOSPACE
        val place = form.input(R.string.place_label)
        place.filters = arrayOf(android.text.InputFilter.LengthFilter(MediaPolicy.PLACE_MAX_LENGTH))
        latitude.setText(model.state.value.latitude)
        longitude.setText(model.state.value.longitude)
        place.setText(model.state.value.place)
        latitude.doAfterTextChanged { model.update("latitude", it?.toString().orEmpty()) }
        longitude.doAfterTextChanged { model.update("longitude", it?.toString().orEmpty()) }
        place.doAfterTextChanged { model.update("place", it?.toString().orEmpty()) }
        precision = form.label(getString(R.string.location_waiting))
        form.action(R.string.gps_toggle) { toggleLocation() }
        val message = form.label("")
        val save = form.action(R.string.save_location) { withApiAccess { model.save() } }
        viewLifecycleOwnerLiveSetup = {
            viewLifecycleOwner.lifecycleScope.launch {
                viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    model.state.collect { draft ->
                        if (latitude.text?.toString() != draft.latitude)
                            latitude.setText(draft.latitude)
                        if (longitude.text?.toString() != draft.longitude)
                            longitude.setText(draft.longitude)
                        if (place.text?.toString() != draft.place) place.setText(draft.place)
                        draft.accuracy?.let {
                            precision?.announceStatus(getString(R.string.location_accuracy, it))
                        }
                        save.isEnabled = !draft.busy
                        message.announceStatus(
                            if (draft.busy) getString(R.string.loading)
                            else draft.error?.userMessage(requireContext()).orEmpty()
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
        return requireContext().scroll(form)
    }

    private var viewLifecycleOwnerLiveSetup: (() -> Unit)? = null

    /** Activa la observación preparada cuando el propietario del ciclo de vida de la vista ya existe. */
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
     * Solicita actualizaciones GPS con precisión acorde al permiso concedido y anuncia errores de
     * disponibilidad.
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
            precision?.announceStatus(getString(R.string.location_help))
            return
        }
        clientResult {
                tracking = true
                precision?.announceStatus(getString(R.string.location_waiting))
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
                        precision?.announceStatus(getString(R.string.location_help))
                    }
            }
            .getOrElse { error ->
                tracking = false
                precision?.announceStatus(getString(R.string.location_help))
            }
    }

    /** Elimina el callback de ubicación y marca el seguimiento como detenido. */
    private fun stopLocation() {
        client.removeLocationUpdates(callback)
        tracking = false
    }

    /** Detiene las actualizaciones de ubicación cuando la pantalla deja de estar visible. */
    override fun onStop() {
        stopLocation()
        super.onStop()
    }

    /** Descarta la configuración diferida y la vista de precisión asociadas al formulario destruido. */
    override fun onDestroyView() {
        viewLifecycleOwnerLiveSetup = null
        precision = null
        super.onDestroyView()
    }
}

private const val GPS_INTERVAL_MILLIS = 2000L
private const val GPS_MIN_INTERVAL_MILLIS = 1000L
