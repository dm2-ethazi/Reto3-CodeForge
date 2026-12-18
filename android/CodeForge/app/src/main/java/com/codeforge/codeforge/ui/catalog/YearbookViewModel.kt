package com.codeforge.codeforge.ui.catalog

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.data.repository.CharacterPagingSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest

/** Mantiene búsqueda y casa en el estado guardado y expone un catálogo paginado con búsqueda diferida. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class YearbookViewModel(app: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(app) {
    private val application = app as AnuarioApplication
    var observedCatalogueVersion = application.catalogueVersion.value
    val baseUrl = application.session.baseUrl
    private val api = application.api()
    val query = saved.getStateFlow("query", "")
    val house = saved.getStateFlow<String?>("house", null)
    val characters =
        combine(query.debounce(SEARCH_DEBOUNCE_MILLIS), house) { query, house ->
                query.trim() to house
            }
            .distinctUntilChanged()
            .flatMapLatest { (query, house) ->
                Pager(
                        PagingConfig(
                            pageSize = CharacterPagingSource.PAGE_SIZE,
                            initialLoadSize = CharacterPagingSource.PAGE_SIZE,
                            prefetchDistance = 4,
                            enablePlaceholders = false,
                        )
                    ) {
                        CharacterPagingSource(application.repository(), query, house)
                    }
                    .flow
            }
            .cachedIn(viewModelScope)

    /** Guarda el texto de búsqueda para actualizar el catálogo tras el intervalo de debounce. */
    fun search(value: String) {
        saved["query"] = value
    }

    /** Guarda la casa seleccionada; null elimina el filtro de casa. */
    fun filter(value: String?) {
        saved["house"] = value
    }
}

private const val SEARCH_DEBOUNCE_MILLIS = 300L
