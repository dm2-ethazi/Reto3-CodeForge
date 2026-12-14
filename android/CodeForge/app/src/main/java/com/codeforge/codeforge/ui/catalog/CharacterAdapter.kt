package com.codeforge.codeforge.ui.catalog

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.paging.LoadState
import androidx.paging.LoadStateAdapter
import androidx.paging.PagingDataAdapter
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.remote.CharacterSummary
import com.codeforge.codeforge.data.remote.thumbnailUrl
import com.codeforge.codeforge.databinding.ItemCharacterBinding
import com.codeforge.codeforge.databinding.ItemLoadStateBinding
import com.codeforge.codeforge.ui.common.houseAccent
import com.codeforge.codeforge.ui.common.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Presenta tarjetas paginadas y resuelve autorretratos alternativos con concurrencia limitada.
 *
 * @param baseUrl URL del servidor para las miniaturas.
 * @param scope Ámbito que controla la vida de las cargas alternativas.
 * @param loadAutorretrato Consulta de la referencia alternativa de un personaje.
 * @param onClick Acción que recibe el identificador de la tarjeta pulsada.
 */
class CharacterAdapter(
    private val baseUrl: String,
    private val scope: CoroutineScope,
    private val loadAutorretrato: suspend (String) -> String?,
    private val onClick: (String) -> Unit = {},
) : PagingDataAdapter<CharacterSummary, CharacterAdapter.Holder>(Diff) {
    /**
     * Vistas de una tarjeta y personaje actualmente asociado para evitar cargas de retratos en
     * celdas recicladas.
     */
    class Holder(val ui: ItemCharacterBinding) : RecyclerView.ViewHolder(ui.root) {
        var characterId: String? = null
    }

    private val fallbackRequests = Semaphore(MAX_FALLBACK_REQUESTS)
    private val autorretratos = mutableMapOf<String, String?>()
    private val pendingFallbacks = mutableMapOf<String, Job>()

    /** Infla una tarjeta de personaje sin adjuntarla aún al contenedor padre. */
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemCharacterBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    /**
     * Asocia los datos, accesibilidad y colores de casa a la tarjeta y solicita un retrato
     * alternativo si falta.
     */
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val character = getItem(position) ?: return
        val ui = holder.ui
        holder.characterId = character.id
        ui.root.setOnClickListener { onClick(character.id) }
        ui.root.isFocusable = true
        androidx.core.view.ViewCompat.setScreenReaderFocusable(ui.root, true)
        ui.name.text = character.nombre
        ui.house.text =
            if (character.casa == "Sin casa") ui.root.context.getString(R.string.no_house)
            else character.casa
        ui.role.text = " · ${character.rol ?: ui.root.context.getString(R.string.role_unknown)}"
        val accent = houseAccent(ui.root.context, character.casa)
        ui.root.setCardBackgroundColor(
            com.google.android.material.color.MaterialColors.getColor(
                ui.root, com.google.android.material.R.attr.colorSurfaceContainerHigh,
            )
        )
        ui.name.setTextColor(com.google.android.material.color.MaterialColors.getColor(
            ui.root, com.google.android.material.R.attr.colorOnSurface,
        ))
        val secondaryText = com.google.android.material.color.MaterialColors.getColor(
            ui.root, com.google.android.material.R.attr.colorOnSurfaceVariant,
        )
        ui.house.setTextColor(secondaryText)
        ui.role.setTextColor(secondaryText)
        ui.houseAccent.setBackgroundColor(accent.background)
        ui.portrait.contentDescription =
            ui.root.context.getString(R.string.portrait_description, character.nombre)
        val hasFallback = autorretratos.containsKey(character.id)
        val fallbackHash = autorretratos[character.id]
        bindPortrait(holder, character.retrato ?: fallbackHash)
        if (character.retrato.isNullOrBlank() && !hasFallback)
            loadFallbackPortrait(holder, character.id)
    }

    /**
     * Cancela las consultas de autorretratos pendientes y vacía sus resultados para permitir una
     * nueva carga.
     */
    fun invalidatePortraitFallbacks() {
        pendingFallbacks.values.forEach(Job::cancel)
        pendingFallbacks.clear()
        autorretratos.clear()
    }

    /**
     * Consulta una referencia alternativa por id y solo actualiza la celda si sigue vinculada al
     * mismo personaje.
     */
    private fun loadFallbackPortrait(holder: Holder, id: String) {
        if (pendingFallbacks.containsKey(id)) return
        pendingFallbacks[id] =
            scope.launch {
                try {
                    val hash = fallbackRequests.withPermit { loadAutorretrato(id) }
                    autorretratos[id] = hash
                    if (holder.characterId == id) bindPortrait(holder, hash)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    autorretratos[id] = null
                } finally {
                    pendingFallbacks.remove(id)
                }
            }
    }

    /**
     * Carga la miniatura del servidor con esquinas redondeadas, transición y marcador para
     * referencias ausentes o erróneas.
     */
    private fun bindPortrait(holder: Holder, hash: String?) {
        val image = holder.ui.portrait
        image.load(thumbnailUrl(baseUrl, hash)) {
            placeholder(R.drawable.portrait_placeholder)
            error(R.drawable.portrait_placeholder)
            fallback(R.drawable.portrait_placeholder)
            crossfade(true)
        }
    }

    /** Criterios de identidad y contenido usados para actualizar solo las tarjetas modificadas. */
    private object Diff : DiffUtil.ItemCallback<CharacterSummary>() {
        /**
         * Compara identificadores para determinar si ambos resúmenes representan al mismo
         * personaje.
         */
        override fun areItemsTheSame(oldItem: CharacterSummary, newItem: CharacterSummary) =
            oldItem.id == newItem.id

        /**
         * Compara todos los datos del resumen para decidir si la tarjeta necesita volver a
         * enlazarse.
         */
        override fun areContentsTheSame(oldItem: CharacterSummary, newItem: CharacterSummary) =
            oldItem == newItem
    }
}

/** Pie de paginación que presenta progreso o permite reintentar una carga fallida. */
class CharacterLoadAdapter(private val retry: () -> Unit) :
    LoadStateAdapter<CharacterLoadAdapter.Holder>() {
    /** Vistas del pie de carga y del botón de reintento de la paginación. */
    class Holder(val ui: ItemLoadStateBinding) : RecyclerView.ViewHolder(ui.root)

    /** Infla el pie de paginación y conecta el botón al reintento proporcionado. */
    override fun onCreateViewHolder(parent: ViewGroup, loadState: LoadState) =
        Holder(ItemLoadStateBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            .also { it.ui.retry.setOnClickListener { retry() } }

    /** Muestra progreso durante la carga o mensaje y reintento cuando falla la siguiente página. */
    override fun onBindViewHolder(holder: Holder, loadState: LoadState) {
        holder.ui.progress.isVisible = loadState is LoadState.Loading
        holder.ui.retry.isVisible = loadState is LoadState.Error
        holder.ui.message.text =
            if (loadState is LoadState.Error) loadState.error.userMessage(holder.ui.root.context)
            else holder.ui.root.context.getString(R.string.loading_more)
    }
}

private const val MAX_FALLBACK_REQUESTS = 2
