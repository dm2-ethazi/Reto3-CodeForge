package com.codeforge.codeforge.ui

import android.app.Application
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import coil.load
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.CharacterDetail
import com.codeforge.codeforge.data.RequestController
import com.codeforge.codeforge.data.ScreenState
import com.codeforge.codeforge.data.mediaUrl
import kotlinx.coroutines.launch

class DetailViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    val characterId: String = requireNotNull(saved["characterId"])
    private val application = app as AnuarioApplication
    private val request =
        com.codeforge.codeforge.data.RequestController<CharacterDetail>(viewModelScope)
    val state = request.state

    init {
        refresh()
    }

    fun refresh() {
        request.load { application.repository().detail(characterId) }
    }
}

class DetailFragment : ApiAccessFragment() {
    private val model: DetailViewModel by viewModels()
    private var content: LinearLayout? = null
    private var player: VideoView? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View {
        val form = requireContext().form().also { content = it }
        return requireContext().scroll(form)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { render(it) }
            }
        }
    }

    private fun render(state: ScreenState<CharacterDetail>) {
        val form = content ?: return
        player?.stopPlayback()
        player = null
        form.removeAllViews()
        form.action(R.string.back) { findNavController().popBackStack() }
        if (state.loading)
            form.label(getString(R.string.loading)).announceStatus(getString(R.string.loading))
        state.error?.let { error ->
            form
                .label(error.userMessage(requireContext()))
                .announceStatus(error.userMessage(requireContext()))
        }
        form.action(R.string.refresh) { withApiAccess { model.refresh() } }.isEnabled =
            !state.loading
        val person = state.data ?: return
        val offline = application.cache().use.value.offline
        renderEditActions(form, person, offline)
        if (offline)
            form.label(
                getString(
                    R.string.offline_label,
                    application.cache().use.value.generatedAt.orEmpty(),
                )
            )
        renderInformation(form, person, offline)
        renderVideo(form, person, offline)
    }

    private fun renderVideo(form: LinearLayout, person: CharacterDetail, offline: Boolean) {
        val url = mediaUrl(application.session.baseUrl, person.medios?.video)
        if (url != null && !offline) {
            form.label(getString(R.string.video_label), true)
            val video =
                VideoView(requireContext()).apply {
                    setBackgroundResource(R.drawable.bg_media_frame)
                    clipToOutline = true
                    layoutParams =
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            context.dp(DETAIL_MEDIA_HEIGHT_DP),
                        )
                    contentDescription = getString(R.string.video_label)
                    setVideoPath(url)
                    setMediaController(
                        MediaController(requireContext()).also { it.setAnchorView(this) }
                    )
                    setOnErrorListener { _, _, _ ->
                        form.label(getString(R.string.media_error))
                        true
                    }
                }
            player = video
            form.addView(video)
        } else
            form.label("${getString(R.string.video_label)}: ${getString(R.string.not_available)}")
    }

    private fun renderEditActions(form: LinearLayout, person: CharacterDetail, offline: Boolean) {
        if (application.session.canEdit && !offline) {
            form.action(R.string.photo_label) {
                findNavController()
                    .currentBackStackEntry
                    ?.savedStateHandle
                    ?.set("refreshAfterEdit", true)
                findNavController()
                    .navigate(
                        R.id.photoFragment,
                        Bundle().apply { putString("characterId", person.id) },
                    )
            }
            form.action(R.string.video_label) {
                findNavController()
                    .currentBackStackEntry
                    ?.savedStateHandle
                    ?.set("refreshAfterEdit", true)
                findNavController()
                    .navigate(
                        R.id.videoFragment,
                        Bundle().apply { putString("characterId", person.id) },
                    )
            }
            form.action(R.string.save_location) {
                findNavController()
                    .currentBackStackEntry
                    ?.savedStateHandle
                    ?.set("refreshAfterEdit", true)
                findNavController()
                    .navigate(
                        R.id.locationFragment,
                        Bundle().apply { putString("characterId", person.id) },
                    )
            }
        }
    }

    private fun renderInformation(form: LinearLayout, person: CharacterDetail, offline: Boolean) {
        form.label(person.nombre, true)
        val image =
            ImageView(requireContext()).apply {
                setBackgroundResource(R.drawable.bg_media_frame)
                clipToOutline = true
                setPadding(
                    requireContext().dp(FORM_MARGIN_DP),
                    requireContext().dp(FIELD_SPACING_DP),
                    requireContext().dp(FORM_MARGIN_DP),
                    requireContext().dp(FIELD_SPACING_DP),
                )
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        context.dp(DETAIL_MEDIA_HEIGHT_DP),
                    )
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = getString(R.string.portrait_description, person.nombre)
            }
        form.addView(image)
        image.load(
            if (offline) null
            else
                mediaUrl(
                    application.session.baseUrl,
                    person.medios?.autorretrato ?: person.medios?.retrato,
                )
        ) {
            placeholder(R.drawable.portrait_placeholder)
            error(R.drawable.portrait_placeholder)
            fallback(R.drawable.portrait_placeholder)
        }
        renderFields(form, person)
    }

    private fun renderFields(form: LinearLayout, person: CharacterDetail) {
        fun field(title: Int, value: String?) {
            form.label(
                "${getString(title)}: ${value?.takeIf { it.isNotBlank() } ?: getString(R.string.not_available)}"
            )
        }
        field(R.string.house_label, person.casa)
        field(R.string.role_label, person.rol)
        field(R.string.alias_label, person.alias?.joinToString(", "))
        field(
            R.string.wand_label,
            person.varita?.let {
                listOfNotNull(it.madera, it.nucleo, it.longitudCm?.let { cm -> "$cm cm" })
                    .joinToString(" · ")
            },
        )
        field(
            R.string.biography_label,
            listOfNotNull(person.descripcion, person.editorial?.biografia?.joinToString("\n\n"))
                .filter { it.isNotBlank() }
                .joinToString("\n\n"),
        )
        field(R.string.quotes_label, person.editorial?.citas?.joinToString("\n"))
        field(R.string.facts_label, person.editorial?.curiosidades?.joinToString("\n"))
        field(R.string.tags_label, person.editorial?.etiquetas?.joinToString(", "))
        field(R.string.updated_label, person.actualizadoEn)
        field(R.string.place_label, person.ubicacionMuggle?.nombreLugar)
        person.ubicacionMuggle?.let {
            field(R.string.coordinates_label, "${it.latitud}, ${it.longitud}")
        }
    }

    override fun onStop() {
        player?.stopPlayback()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val saved = findNavController().currentBackStackEntry?.savedStateHandle
        val edited = saved?.remove<Boolean>("characterChanged") == true
        if (saved?.remove<Boolean>("refreshAfterEdit") == true || edited) {
            application.cache().requestNetworkRetry()
            model.refresh()
        }
    }

    override fun onDestroyView() {
        player?.stopPlayback()
        player = null
        content = null
        super.onDestroyView()
    }
}

private const val DETAIL_MEDIA_HEIGHT_DP = 240
