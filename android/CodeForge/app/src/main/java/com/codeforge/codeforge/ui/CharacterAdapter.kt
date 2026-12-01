package com.codeforge.codeforge.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.paging.LoadState
import androidx.paging.LoadStateAdapter
import androidx.paging.PagingDataAdapter
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.RoundedCornersTransformation
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.CharacterSummary
import com.codeforge.codeforge.data.thumbnailUrl
import com.codeforge.codeforge.databinding.ItemCharacterBinding
import com.codeforge.codeforge.databinding.ItemLoadStateBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class CharacterAdapter(
    private val baseUrl: String,
    private val scope: CoroutineScope,
    private val loadAutorretrato: suspend (String) -> String?,
    private val onClick: (String) -> Unit = {},
) :
    PagingDataAdapter<CharacterSummary, CharacterAdapter.Holder>(Diff) {
    class Holder(val ui: ItemCharacterBinding) : RecyclerView.ViewHolder(ui.root) {
        var characterId: String? = null
    }

    private val fallbackRequests = Semaphore(MAX_FALLBACK_REQUESTS)
    private val autorretratos = mutableMapOf<String, String?>()
    private val pendingFallbacks = mutableMapOf<String, Job>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemCharacterBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val character = getItem(position) ?: return
        val ui = holder.ui
        holder.characterId = character.id
        ui.root.setOnClickListener { onClick(character.id) }
        ui.root.isFocusable = true
        androidx.core.view.ViewCompat.setScreenReaderFocusable(ui.root, true)
        ui.name.text = character.nombre
        ui.house.text =
            if (character.casa == "SinCasa") ui.root.context.getString(R.string.no_house)
            else character.casa
        ui.role.text = character.rol ?: ui.root.context.getString(R.string.role_unknown)
        val accent = houseAccent(ui.root.context, character.casa)
        ui.houseAccent.setBackgroundColor(accent.background)
        ui.house.backgroundTintList = ColorStateList.valueOf(accent.background)
        ui.house.setTextColor(accent.foreground)
        ui.portrait.contentDescription =
            ui.root.context.getString(R.string.portrait_description, character.nombre)
        val hasFallback = autorretratos.containsKey(character.id)
        val fallbackHash = autorretratos[character.id]
        bindPortrait(holder, character.retrato ?: fallbackHash)
        if (character.retrato.isNullOrBlank() && !hasFallback)
            loadFallbackPortrait(holder, character.id)
    }

    fun invalidatePortraitFallbacks() {
        pendingFallbacks.values.forEach(Job::cancel)
        pendingFallbacks.clear()
        autorretratos.clear()
    }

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

    private fun bindPortrait(holder: Holder, hash: String?) {
        val image = holder.ui.portrait
        image.load(thumbnailUrl(baseUrl, hash)) {
            placeholder(R.drawable.portrait_placeholder)
            error(R.drawable.portrait_placeholder)
            fallback(R.drawable.portrait_placeholder)
            transformations(
                RoundedCornersTransformation(
                    PORTRAIT_CORNER_RADIUS_DP * image.resources.displayMetrics.density
                )
            )
            crossfade(true)
        }
    }

    private object Diff : DiffUtil.ItemCallback<CharacterSummary>() {
        override fun areItemsTheSame(oldItem: CharacterSummary, newItem: CharacterSummary) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: CharacterSummary, newItem: CharacterSummary) =
            oldItem == newItem
    }
}

class CharacterLoadAdapter(private val retry: () -> Unit) :
    LoadStateAdapter<CharacterLoadAdapter.Holder>() {
    class Holder(val ui: ItemLoadStateBinding) : RecyclerView.ViewHolder(ui.root)

    override fun onCreateViewHolder(parent: ViewGroup, loadState: LoadState) =
        Holder(ItemLoadStateBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            .also { it.ui.retry.setOnClickListener { retry() } }

    override fun onBindViewHolder(holder: Holder, loadState: LoadState) {
        holder.ui.progress.isVisible = loadState is LoadState.Loading
        holder.ui.retry.isVisible = loadState is LoadState.Error
        holder.ui.message.text =
            if (loadState is LoadState.Error) loadState.error.userMessage(holder.ui.root.context)
            else holder.ui.root.context.getString(R.string.loading_more)
    }
}

private const val PORTRAIT_CORNER_RADIUS_DP = 8f
private const val MAX_FALLBACK_REQUESTS = 2
