package com.codeforge.codeforge.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.MediaPolicy
import com.codeforge.codeforge.data.clientResult
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class LocationDraft(
    val latitude: String = "",
    val longitude: String = "",
    val place: String = "",
    val accuracy: Float? = null,
    val busy: Boolean = false,
    val complete: Boolean = false,
    val error: Throwable? = null,
)

class LocationViewModel(app: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(app) {
    private val application = app as AnuarioApplication
    val characterId: String = requireNotNull(saved["characterId"])
    val state =
        MutableStateFlow(
            LocationDraft(saved["latitude"] ?: "", saved["longitude"] ?: "", saved["place"] ?: "")
        )

    init {
        if (!saved.contains("place"))
            viewModelScope.launch {
                clientResult {
                        val location = application.repository().detail(characterId).ubicacionMuggle
                        if (
                            location != null &&
                                saved.keys().none { it in setOf("latitude", "longitude", "place") }
                        ) {
                            update("latitude", location.latitud.toString())
                            update("longitude", location.longitud.toString())
                            update("place", location.nombreLugar)
                        }
                    }
                    .getOrElse { error -> state.value = state.value.copy(error = error) }
            }
    }

    fun update(field: String, value: String) {
        saved[field] = value
        state.value =
            when (field) {
                "latitude" -> state.value.copy(latitude = value)
                "longitude" -> state.value.copy(longitude = value)
                else -> state.value.copy(place = value)
            }
    }

    fun coordinates(latitude: Double, longitude: Double, accuracy: Float) {
        update("latitude", String.format(Locale.ROOT, "%.6f", latitude))
        update("longitude", String.format(Locale.ROOT, "%.6f", longitude))
        state.value = state.value.copy(accuracy = accuracy)
    }

    fun save() {
        if (state.value.busy) return
        val draft = state.value
        viewModelScope.launch {
            state.value = draft.copy(busy = true, error = null)

            clientResult {
                    val location =
                        MediaPolicy.location(
                            draft.latitude.replace(',', '.').toDoubleOrNull(),
                            draft.longitude.replace(',', '.').toDoubleOrNull(),
                            draft.place,
                        )
                    application.mediaRepository().saveLocation(characterId, location)
                    application.onServerMutation()
                    state.value = state.value.copy(busy = false, complete = true)
                }
                .getOrElse { error -> state.value = state.value.copy(busy = false, error = error) }
        }
    }
}
