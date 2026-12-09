package com.codeforge.codeforge.ui.catalog

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.graphics.drawable.toBitmap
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
import com.codeforge.codeforge.ui.common.ApiAccessFragment
import com.codeforge.codeforge.ui.common.FIELD_SPACING_DP
import com.codeforge.codeforge.ui.common.FORM_MARGIN_DP
import com.codeforge.codeforge.ui.common.UiDimensions
import com.codeforge.codeforge.ui.common.application
import com.codeforge.codeforge.ui.common.applyHouseAccent
import com.codeforge.codeforge.ui.common.dp
import com.codeforge.codeforge.ui.common.houseAccentColor
import com.codeforge.codeforge.ui.common.navigateWithTransition
import com.codeforge.codeforge.ui.common.resetNavigation
import com.codeforge.codeforge.ui.common.userMessage
import com.google.android.material.chip.Chip
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException

/** Catálogo paginado con búsqueda, filtros de casa, recuperación de red y avisos de caché local. */
class YearbookFragment : ApiAccessFragment() {
    private var binding: FragmentYearbookBinding? = null
    private val model: YearbookViewModel by viewModels()

    /** Infla el catálogo y conserva el enlace de vistas hasta su destrucción. */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View = FragmentYearbookBinding.inflate(inflater, container, false).also { binding = it }.root

    /**
     * Crea el adaptador y el aviso sin conexión, configura acciones y filtros y comienza a observar
     * el catálogo.
     */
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

    /**
     * Configura el número de columnas según el dispositivo y un pie de carga que ocupa la fila
     * completa.
     */
    private fun setUpGrid(ui: FragmentYearbookBinding, characters: CharacterAdapter) {
        val columns = resources.getInteger(R.integer.yearbook_columns)
        val grid = GridLayoutManager(requireContext(), columns)
        grid.spanSizeLookup =
            object : GridLayoutManager.SpanSizeLookup() {
                    /**
                     * Asigna una columna a cada personaje y todas las columnas al pie de estado de
                     * carga.
                     */
                    // The load-state footer always takes the full row, whatever the column count.
                    override fun getSpanSize(position: Int): Int =
                        if (position < characters.itemCount) 1 else columns
                }
                .apply { isSpanIndexCacheEnabled = false }
        ui.characters.layoutManager = grid
        ui.characters.adapter =
            characters.withLoadStateFooter(CharacterLoadAdapter { characters.retry() })
    }

    /**
     * Conecta reintento, configuración, refresco e inicio o cierre de sesión en las acciones del
     * catálogo.
     */
    private fun setUpToolbar(ui: FragmentYearbookBinding, characters: CharacterAdapter) {
        ui.retry.setOnClickListener { withApiAccess { characters.retry() } }
        ui.toolbar.title =
            getString(R.string.yearbook_eyebrow).uppercase(java.util.Locale.getDefault())
        ui.toolbar.setTitleTextColor(
            com.google.android.material.color.MaterialColors.getColor(
                ui.toolbar,
                com.google.android.material.R.attr.colorSecondary,
            )
        )
        ui.toolbar.logo = requireContext().toolbarLogo()
        ui.toolbar.menu.add(R.string.search).apply {
            setIcon(R.drawable.ic_search)
            setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
            setOnMenuItemClickListener {
                ui.search.requestFocus()
                androidx.core.view.WindowCompat.getInsetsController(
                        requireActivity().window,
                        ui.search,
                    )
                    .show(androidx.core.view.WindowInsetsCompat.Type.ime())
                true
            }
        }
        ui.toolbar.menu
            .add(R.string.settings)
            .apply {
                setIcon(R.drawable.ic_settings)
                setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
            .setOnMenuItemClickListener {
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

    /**
     * Restaura la búsqueda y crea filtros de casa con selección persistente y colores accesibles.
     */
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

    /**
     * Observa páginas, cambios remotos y estado de caché mientras la vista está iniciada, y
     * reintenta tras recuperar red.
     */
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

    /**
     * Actualiza carga, errores, contador y estado vacío; redirige al acceso ante respuestas de
     * sesión no autorizada.
     */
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

    /**
     * Comprueba al volver si una sesión que tenía identidad ha caducado y necesita autenticarse de
     * nuevo.
     */
    override fun onResume() {
        super.onResume()
        if (application.session.email.isNotEmpty() && !application.session.hasSession)
            expireSession()
    }

    /**
     * Borra la sesión, informa de su vencimiento y establece el formulario de acceso como nueva
     * raíz.
     */
    private fun expireSession() {
        application.session.clearSession()
        Toast.makeText(requireContext(), R.string.session_expired, Toast.LENGTH_LONG).show()
        resetNavigation(R.id.loginFragment)
    }

    /** Descarta el enlace de vistas del catálogo al destruirse su jerarquía. */
    override fun onDestroyView() {
        binding?.characters?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

private const val OFFLINE_RETRY_MILLIS = 15_000L

/** Reduce el escudo al tamaño del icono de navegación. */
private fun android.content.Context.toolbarLogo(): android.graphics.drawable.Drawable {
    return android.graphics.drawable.BitmapDrawable(
        resources,
        requireNotNull(
                androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_crest_logo)
            )
            .toBitmap(
                this.dp(UiDimensions.ROUND_ACTION_RADIUS_DP),
                this.dp(UiDimensions.ROUND_ACTION_RADIUS_DP),
            ),
    )
}
