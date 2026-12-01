package com.codeforge.codeforge.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.paging.LoadState
import androidx.recyclerview.widget.GridLayoutManager
import com.codeforge.codeforge.R
import com.codeforge.codeforge.databinding.FragmentYearbookBinding
import com.google.android.material.chip.Chip
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException

class YearbookFragment : ApiAccessFragment() {
    private var binding: FragmentYearbookBinding? = null
    private val model: YearbookViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View = FragmentYearbookBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = requireNotNull(binding)
        val characters =
            CharacterAdapter(
                model.baseUrl,
                viewLifecycleOwner.lifecycleScope,
                loadAutorretrato = { id ->
                    val media = application.repository().detail(id).medios
                    media?.autorretrato ?: media?.retrato
                },
            ) { id ->
                navigateWithTransition(
                    R.id.detailFragment,
                    androidx.core.os.bundleOf("characterId" to id),
                )
            }
        setUpGrid(ui, characters)
        val offlineBanner =
            android.widget.TextView(requireContext()).apply {
                setPadding(
                    context.dp(FORM_MARGIN_DP),
                    context.dp(FIELD_SPACING_DP),
                    context.dp(FORM_MARGIN_DP),
                    context.dp(FIELD_SPACING_DP),
                )
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                isVisible = false
            }
        (ui.count.parent as ViewGroup).let { it.addView(offlineBanner, it.indexOfChild(ui.count)) }
        setUpToolbar(ui, characters)
        setUpSearch(ui)
        observeCatalogue(ui, characters, offlineBanner)
        withApiAccess { characters.retry() }
    }

    private fun setUpGrid(ui: FragmentYearbookBinding, characters: CharacterAdapter) {
        val columns = resources.getInteger(R.integer.yearbook_columns)
        val grid = GridLayoutManager(requireContext(), columns)
        grid.spanSizeLookup =
            object : GridLayoutManager.SpanSizeLookup() {
                    // The load-state footer always takes the full row, whatever the column count.
                    override fun getSpanSize(position: Int): Int =
                        if (position < characters.itemCount) 1 else columns
                }
                .apply { isSpanIndexCacheEnabled = false }
        ui.characters.layoutManager = grid
        ui.characters.adapter =
            characters.withLoadStateFooter(CharacterLoadAdapter { characters.retry() })
    }

    private fun setUpToolbar(ui: FragmentYearbookBinding, characters: CharacterAdapter) {
        ui.retry.setOnClickListener { withApiAccess { characters.retry() } }
        // The branded header below carries the screen title; keep the app bar clear for actions.
        ui.toolbar.title = null
        ui.toolbar.menu.add(R.string.settings).setOnMenuItemClickListener {
            navigateWithTransition(R.id.settingsFragment)
            true
        }
        ui.toolbar.menu.add(R.string.refresh).setOnMenuItemClickListener {
            withApiAccess {
                application.cache().requestNetworkRetry()
                characters.refresh()
            }
            true
        }
        ui.toolbar.menu
            .add(if (application.session.hasSession) R.string.sign_out else R.string.sign_in)
            .setOnMenuItemClickListener {
                application.session.clearSession()
                resetNavigation(R.id.loginFragment)
                true
            }
    }

    private fun setUpSearch(ui: FragmentYearbookBinding) {
        ui.search.setText(model.query.value)
        ui.search.doAfterTextChanged { model.search(it?.toString().orEmpty()) }
        val houses = listOf(null, "Gryffindor", "Slytherin", "Ravenclaw", "Hufflepuff", "SinCasa")
        houses.forEach { house ->
            val chip =
                Chip(requireContext()).apply {
                    id = View.generateViewId()
                    text =
                        when (house) {
                            null -> getString(R.string.all_houses)
                            "SinCasa" -> getString(R.string.no_house)
                            else -> house
                        }
                    isCheckable = true
                    isChecked = model.house.value == house
                    setOnClickListener { model.filter(house) }
                    applyHouseAccent(if (house == null) R.color.gold else houseAccentColor(house))
                }
            ui.houses.addView(chip)
        }
    }

    private fun observeCatalogue(
        ui: FragmentYearbookBinding,
        characters: CharacterAdapter,
        offlineBanner: android.widget.TextView,
    ) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    application.catalogueVersion.collect { version ->
                        if (model.observedCatalogueVersion != version) {
                            model.observedCatalogueVersion = version
                            characters.invalidatePortraitFallbacks()
                            characters.refresh()
                        }
                    }
                }
                launch {
                    application.cache().use.collect { cache ->
                        offlineBanner.isVisible = cache.offline || cache.warning != null
                        offlineBanner.text =
                            if (cache.offline)
                                getString(R.string.offline_label, cache.generatedAt.orEmpty()) +
                                    if (cache.stale) "\n${getString(R.string.cache_stale)}" else ""
                            else getString(R.string.cache_warning)
                    }
                }
                launch {
                    application.networkRecovered.collect {
                        if (application.cache().use.value.offline) {
                            application.cache().requestNetworkRetry()
                            characters.refresh()
                        }
                    }
                }
                launch {
                    while (kotlinx.coroutines.currentCoroutineContext().isActive) {
                        kotlinx.coroutines.delay(OFFLINE_RETRY_MILLIS)
                        if (application.cache().use.value.offline) {
                            application.cache().requestNetworkRetry()
                            characters.refresh()
                        }
                    }
                }
                launch { model.characters.collectLatest { characters.submitData(it) } }
                launch { observeLoadState(ui, characters) }
            }
        }
    }

    private suspend fun observeLoadState(
        ui: FragmentYearbookBinding,
        characters: CharacterAdapter,
    ) {
        characters.loadStateFlow.collectLatest { state ->
            val error = (state.refresh as? LoadState.Error)?.error
            val appendError = (state.append as? LoadState.Error)?.error
            if (
                (error as? HttpException)?.code() == java.net.HttpURLConnection.HTTP_UNAUTHORIZED ||
                    (appendError as? HttpException)?.code() ==
                        java.net.HttpURLConnection.HTTP_UNAUTHORIZED
            ) {
                expireSession()
                return@collectLatest
            }
            ui.progress.isVisible = state.refresh is LoadState.Loading
            ui.errorPanel.isVisible = error != null
            ui.error.text = error?.userMessage(requireContext())
            ui.empty.isVisible =
                state.refresh is LoadState.NotLoading && error == null && characters.itemCount == 0
            ui.count.text =
                resources.getQuantityString(
                    R.plurals.displayed_count,
                    characters.itemCount,
                    characters.itemCount,
                )
        }
    }

    override fun onResume() {
        super.onResume()
        if (application.session.email.isNotEmpty() && !application.session.hasSession)
            expireSession()
    }

    private fun expireSession() {
        application.session.clearSession()
        Toast.makeText(requireContext(), R.string.session_expired, Toast.LENGTH_LONG).show()
        resetNavigation(R.id.loginFragment)
    }

    override fun onDestroyView() {
        binding?.characters?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

private const val OFFLINE_RETRY_MILLIS = 15_000L
