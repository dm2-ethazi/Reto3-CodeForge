package com.codeforge.codeforge.ui

import android.app.Application
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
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
import com.codeforge.codeforge.data.mediaHash
import com.codeforge.codeforge.data.mediaUrl
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Carga la ficha cuyo identificador está en el estado guardado y conserva los datos durante los
 * refrescos.
 */
class DetailViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    val characterId: String = requireNotNull(saved["characterId"])
    private val application = app as AnuarioApplication
    private val request =
        com.codeforge.codeforge.data.RequestController<CharacterDetail>(viewModelScope)
    val state = request.state

    init {
        refresh()
    }

    /** Solicita la ficha actualizada mediante el controlador que evita cargas simultáneas. */
    fun refresh() {
        request.load { application.repository().detail(characterId) }
    }
}

/**
 * Presenta la ficha, sus acciones de edición y el vídeo con controles, repetición y pantalla
 * completa.
 */
class DetailFragment : ApiAccessFragment() {
    private val model: DetailViewModel by viewModels()
    private var content: LinearLayout? = null
    private var player: MediaPlayer? = null
    private var videoSurface: Surface? = null
    private var playButton: ImageButton? = null
    private var controlPlayButton: ImageButton? = null
    private var seekBar: SeekBar? = null
    private var currentTime: TextView? = null
    private var totalTime: TextView? = null
    private var inlineTexture: TextureView? = null
    private var fullscreenTexture: TextureView? = null
    private var inlineSurfaceTexture: SurfaceTexture? = null
    private var fullscreenDialog: Dialog? = null
    private var fullscreenActive = false
    private var videoLoad: Job? = null
    private val controlsHandler = Handler(Looper.getMainLooper())
    private val updateControls =
        object : Runnable {
            /**
             * Sincroniza tiempo y barra de búsqueda con el reproductor y programa la próxima
             * actualización de controles.
             */
            override fun run() {
                val mediaPlayer = player ?: return
                if (mediaPlayer.isPlaying) {
                    seekBar?.progress = mediaPlayer.currentPosition
                    currentTime?.text = formatTime(mediaPlayer.currentPosition)
                }
                controlsHandler.postDelayed(this, CONTROL_REFRESH_MS)
            }
        }

    /** Crea el formulario desplazable donde se renderiza la ficha. */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View {
        val form =
            requireContext().form().also {
                content = it
                it.setPadding(0, 0, 0, 0)
            }
        return requireContext().scroll(form)
    }

    /**
     * Observa la ficha mientras la vista está iniciada y reconstruye su presentación con cada
     * estado.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { render(it) }
            }
        }
    }

    /**
     * Reconstruye la ficha con carga, errores, datos y acciones acordes al modo conectado o sin
     * conexión.
     */
    private fun render(state: ScreenState<CharacterDetail>) {
        val form = content ?: return
        videoLoad?.cancel()
        releasePlayer()
        form.removeAllViews()
        if (state.data == null) {
            form.screenBar(R.string.character_detail, R.drawable.ic_crest_logo) {
                findNavController().popBackStack()
            }
        }
        if (state.loading)
            form.loadingStatus().showStatus(getString(R.string.loading), loading = true)
        state.error?.let { error ->
            form
                .label(error.userMessage(requireContext()))
                .announceStatus(error.userMessage(requireContext()))
            form.action(R.string.refresh) { withApiAccess { model.refresh() } }.isEnabled =
                !state.loading
        }
        val person = state.data ?: return
        val offline = application.cache().use.value.offline
        form.characterCover(
            person,
            if (offline) null
            else
                mediaUrl(
                    application.session.baseUrl,
                    person.medios?.autorretrato ?: person.medios?.retrato,
                ),
            onBack = { findNavController().popBackStack() },
            onSettings = { navigateWithTransition(R.id.settingsFragment) },
            onRefresh = { withApiAccess { model.refresh() } },
        )
        val body = requireContext().form()
        form.addView(body)
        if (offline)
            body.label(
                getString(
                    R.string.offline_label,
                    application.cache().use.value.generatedAt.orEmpty(),
                )
            )
        body.characterStory(person)
        renderEditActions(body, person, offline)
        renderVideo(body, person, offline)
        body.characterExtraFields(person)
    }

    /**
     * Descarga el vídeo de una ficha conectada y crea su superficie y controles; informa si no está
     * disponible.
     */
    private fun renderVideo(form: LinearLayout, person: CharacterDetail, offline: Boolean) {
        val hash = mediaHash(person.medios?.video)
        videoLoad?.cancel()
        if (hash != null && !offline) {
            form.label(getString(R.string.video_label), true)
            val videoStatus =
                form.loadingStatus().apply {
                    showStatus(getString(R.string.loading_video), loading = true)
                }
            videoLoad =
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val file = downloadVideo(hash)
                        if (content == null || form.parent !== content) return@launch
                        videoStatus.showStatus(getString(R.string.preparing_video), loading = true)
                        val frame =
                            FrameLayout(requireContext()).apply {
                                setBackgroundResource(R.drawable.bg_media_frame)
                                clipToOutline = true
                                layoutParams =
                                    LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        context.dp(DETAIL_MEDIA_HEIGHT_DP),
                                    )
                            }
                        val texture =
                            TextureView(requireContext()).apply {
                                contentDescription = getString(R.string.video_label)
                                layoutParams =
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                            }
                        val button =
                            ImageButton(requireContext()).apply {
                                setImageResource(android.R.drawable.ic_media_play)
                                imageTintList =
                                    ColorStateList.valueOf(
                                        com.google.android.material.color.MaterialColors.getColor(
                                            this,
                                            com.google.android.material.R.attr.colorSecondary,
                                        )
                                    )
                                background = null
                                isEnabled = false
                                alpha = 0.5f
                                contentDescription = getString(R.string.video_label)
                                layoutParams =
                                    FrameLayout.LayoutParams(
                                        context.dp(64),
                                        context.dp(64),
                                        android.view.Gravity.CENTER,
                                    )
                            }
                        frame.addView(texture)
                        frame.addView(button)
                        frame.addView(
                            createVideoControls(fullscreen = false),
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                android.view.Gravity.BOTTOM,
                            ),
                        )
                        player = MediaPlayer()
                        playButton = button
                        inlineTexture = texture
                        button.isEnabled = false
                        button.alpha = 0.5f
                        texture.surfaceTextureListener =
                            object : TextureView.SurfaceTextureListener {
                                /**
                                 * Guarda la superficie del reproductor integrado y prepara el
                                 * archivo descargado.
                                 */
                                override fun onSurfaceTextureAvailable(
                                    surfaceTexture: SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) {
                                    inlineSurfaceTexture = surfaceTexture
                                    prepareVideo(file, surfaceTexture, videoStatus)
                                }

                                /**
                                 * Reajusta la textura integrada a las dimensiones notificadas por
                                 * la superficie.
                                 */
                                override fun onSurfaceTextureSizeChanged(
                                    surface: SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) = fitVideo(texture, width, height)

                                /**
                                 * Libera el reproductor integrado si no está activo en pantalla
                                 * completa y permite liberar la textura.
                                 */
                                override fun onSurfaceTextureDestroyed(
                                    surface: SurfaceTexture
                                ): Boolean {
                                    if (!fullscreenActive) releasePlayer()
                                    return true
                                }

                                /**
                                 * Recibe cada actualización de textura sin trabajo adicional; el
                                 * reproductor gestiona el contenido.
                                 */
                                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                            }
                        button.setOnClickListener { togglePlayback() }
                        form.addView(frame)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (content != null && form.parent === content)
                            videoStatus.showStatus(getString(R.string.media_error))
                    }
                }
        } else
            form.label("${getString(R.string.video_label)}: ${getString(R.string.not_available)}")
    }

    /**
     * Prepara el archivo de forma asíncrona, activa el bucle y habilita los controles cuando el
     * reproductor está listo.
     *
     * @param file Vídeo local completo obtenido del servidor o de la caché multimedia.
     * @param texture Superficie de la vista integrada donde se presentarán los fotogramas.
     * @param status Panel que mantiene la espera hasta la preparación y muestra los fallos de
     *   reproducción.
     */
    private fun prepareVideo(file: File, texture: SurfaceTexture, status: LoadingStatusView) {
        val mediaPlayer = player ?: return
        try {
            videoSurface = Surface(texture)
            mediaPlayer.setDataSource(file.absolutePath)
            mediaPlayer.setSurface(videoSurface)
            mediaPlayer.setOnPreparedListener { prepared ->
                if (player === prepared) {
                    status.showStatus("")
                    prepared.isLooping = true
                    playButton?.isEnabled = true
                    playButton?.alpha = 1f
                    controlPlayButton?.isEnabled = true
                    controlPlayButton?.alpha = 1f
                    seekBar?.max = prepared.duration.coerceAtLeast(1)
                    seekBar?.isEnabled = true
                    totalTime?.text = formatTime(prepared.duration)
                    inlineTexture?.let { view ->
                        fitVideo(view, prepared.videoWidth, prepared.videoHeight)
                    }
                    fullscreenTexture?.let { view ->
                        fitVideo(view, prepared.videoWidth, prepared.videoHeight)
                    }
                    controlsHandler.removeCallbacks(updateControls)
                    controlsHandler.post(updateControls)
                }
            }
            mediaPlayer.setOnErrorListener { failed, _, _ ->
                if (player === failed) {
                    status.showStatus(getString(R.string.media_error))
                    releasePlayer()
                }
                true
            }
            mediaPlayer.prepareAsync()
        } catch (_: Exception) {
            status.showStatus(getString(R.string.media_error))
            releasePlayer()
        }
    }

    /**
     * Crea controles de pausa, avance, tiempos y pantalla completa con colores del tema y estado
     * del reproductor.
     */
    private fun createVideoControls(fullscreen: Boolean): LinearLayout {
        val context = requireContext()
        val row =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
                setBackgroundColor(
                    androidx.core.graphics.ColorUtils.setAlphaComponent(
                        com.google.android.material.color.MaterialColors.getColor(
                            this,
                            com.google.android.material.R.attr.colorSurface,
                        ),
                        VIDEO_CONTROLS_ALPHA,
                    )
                )
            }
        val play =
            ImageButton(context).apply {
                setImageResource(android.R.drawable.ic_media_play)
                imageTintList =
                    ColorStateList.valueOf(
                        com.google.android.material.color.MaterialColors.getColor(
                            this,
                            com.google.android.material.R.attr.colorSecondary,
                        )
                    )
                background = null
                contentDescription = getString(R.string.video_play_pause)
                layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(40))
                val ready = runCatching { player?.duration ?: 0 }.getOrDefault(0) > 0
                isEnabled = ready
                alpha = if (ready) 1f else 0.5f
                setOnClickListener { togglePlayback() }
            }
        val elapsed =
            TextView(context).apply {
                text = formatTime(player?.currentPosition ?: 0)
                setTextColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        this,
                        com.google.android.material.R.attr.colorOnSurface,
                    )
                )
                textSize = 12f
            }
        val seek =
            SeekBar(context).apply {
                val durationMs = runCatching { player?.duration ?: 0 }.getOrDefault(0)
                max = durationMs.coerceAtLeast(1)
                val accent =
                    com.google.android.material.color.MaterialColors.getColor(
                        this,
                        com.google.android.material.R.attr.colorSecondary,
                    )
                progressTintList = ColorStateList.valueOf(accent)
                thumbTintList = ColorStateList.valueOf(accent)
                isEnabled = durationMs > 0
                layoutParams = LinearLayout.LayoutParams(0, context.dp(40), 1f)
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        /**
                         * Actualiza el tiempo mostrado al arrastrar la barra sin adelantar todavía
                         * el reproductor.
                         */
                        override fun onProgressChanged(
                            bar: SeekBar,
                            value: Int,
                            fromUser: Boolean,
                        ) {
                            if (fromUser) currentTime?.text = formatTime(value)
                        }

                        /**
                         * Recibe el inicio del arrastre sin pausar ni modificar la reproducción.
                         */
                        override fun onStartTrackingTouch(bar: SeekBar) = Unit

                        /** Mueve la reproducción a la posición elegida al terminar el arrastre. */
                        override fun onStopTrackingTouch(bar: SeekBar) {
                            player?.seekTo(bar.progress)
                        }
                    }
                )
            }
        val duration =
            TextView(context).apply {
                text = formatTime(runCatching { player?.duration ?: 0 }.getOrDefault(0))
                setTextColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        this,
                        com.google.android.material.R.attr.colorOnSurface,
                    )
                )
                textSize = 12f
            }
        row.addView(play)
        row.addView(elapsed)
        row.addView(seek)
        row.addView(duration)
        val expand =
            ImageButton(context).apply {
                setImageResource(
                    if (fullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen
                )
                imageTintList =
                    ColorStateList.valueOf(
                        com.google.android.material.color.MaterialColors.getColor(
                            this,
                            com.google.android.material.R.attr.colorSecondary,
                        )
                    )
                background = null
                contentDescription =
                    getString(
                        if (fullscreen) R.string.video_exit_fullscreen
                        else R.string.video_fullscreen
                    )
                layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(40))
                setOnClickListener {
                    if (fullscreen) fullscreenDialog?.dismiss() else showFullscreen()
                }
            }
        row.addView(expand)
        controlPlayButton = play
        seekBar = seek
        currentTime = elapsed
        totalTime = duration
        return row
    }

    /**
     * Abre un diálogo inmersivo y transfiere el reproductor a su textura; al cerrarlo restaura
     * superficie y controles.
     */
    private fun showFullscreen() {
        if (fullscreenDialog?.isShowing == true) return
        val inlinePlay = controlPlayButton
        val inlineSeek = seekBar
        val inlineElapsed = currentTime
        val inlineDuration = totalTime
        val dialog = Dialog(requireContext())
        val root =
            FrameLayout(requireContext()).apply {
                setBackgroundColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        this,
                        com.google.android.material.R.attr.colorSurface,
                    )
                )
            }
        val texture =
            TextureView(requireContext()).apply {
                layoutParams =
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
            }
        fullscreenTexture = texture
        root.addView(texture)
        val close =
            ImageButton(requireContext()).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                imageTintList =
                    ColorStateList.valueOf(
                        com.google.android.material.color.MaterialColors.getColor(
                            this,
                            com.google.android.material.R.attr.colorSecondary,
                        )
                    )
                background = null
                contentDescription = getString(R.string.video_exit_fullscreen)
                layoutParams =
                    FrameLayout.LayoutParams(
                        context.dp(48),
                        context.dp(48),
                        android.view.Gravity.TOP or android.view.Gravity.END,
                    )
                setOnClickListener { dialog.dismiss() }
            }
        root.addView(close)
        root.addView(
            createVideoControls(fullscreen = true),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM,
            ),
        )
        texture.surfaceTextureListener =
            object : TextureView.SurfaceTextureListener {
                /** Activa la pantalla completa y conecta su superficie al reproductor existente. */
                override fun onSurfaceTextureAvailable(
                    surface: SurfaceTexture,
                    width: Int,
                    height: Int,
                ) {
                    fullscreenActive = true
                    attachPlayerSurface(surface)
                }

                /**
                 * Recalcula el encaje del vídeo en pantalla completa usando las dimensiones del
                 * contenido.
                 */
                override fun onSurfaceTextureSizeChanged(
                    surface: SurfaceTexture,
                    width: Int,
                    height: Int,
                ) {
                    val mediaPlayer = player ?: return
                    fitVideo(texture, mediaPlayer.videoWidth, mediaPlayer.videoHeight)
                }

                /**
                 * Descarta la textura de pantalla completa y vuelve a conectar la superficie
                 * integrada si procede.
                 */
                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                    fullscreenTexture = null
                    if (fullscreenActive) {
                        fullscreenActive = false
                        inlineSurfaceTexture?.let(::attachPlayerSurface)
                    }
                    return true
                }

                /**
                 * Recibe cada actualización de textura sin trabajo adicional; el reproductor
                 * gestiona el contenido.
                 */
                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
        dialog.setContentView(root)
        dialog.setOnDismissListener {
            fullscreenActive = false
            inlineSurfaceTexture?.let(::attachPlayerSurface)
            fullscreenTexture = null
            controlPlayButton = inlinePlay
            seekBar = inlineSeek
            currentTime = inlineElapsed
            totalTime = inlineDuration
            fullscreenDialog = null
        }
        dialog.setOnShowListener {
            dialog.window?.apply {
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundDrawableResource(android.R.color.transparent)
                addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(this, false)
                androidx.core.view.WindowInsetsControllerCompat(this, decorView).apply {
                    hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior =
                        androidx.core.view.WindowInsetsControllerCompat
                            .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
        }
        fullscreenDialog = dialog
        dialog.show()
    }

    /**
     * Conecta el reproductor a una nueva superficie y libera la anterior sin reiniciar el
     * contenido.
     */
    private fun attachPlayerSurface(surfaceTexture: SurfaceTexture) {
        val mediaPlayer = player ?: return
        val nextSurface = Surface(surfaceTexture)
        mediaPlayer.setSurface(nextSurface)
        videoSurface?.release()
        videoSurface = nextSurface
    }

    /**
     * Escala la textura alrededor de su centro para encajar la relación de aspecto del vídeo sin
     * deformarlo.
     */
    private fun fitVideo(texture: TextureView, videoWidth: Int, videoHeight: Int) {
        if (videoWidth <= 0 || videoHeight <= 0) return
        texture.post {
            val viewWidth = texture.width.toFloat()
            val viewHeight = texture.height.toFloat()
            if (viewWidth <= 0f || viewHeight <= 0f) return@post
            val viewAspect = viewWidth / viewHeight
            val videoAspect = videoWidth.toFloat() / videoHeight
            val scaleX = if (videoAspect > viewAspect) 1f else videoAspect / viewAspect
            val scaleY = if (videoAspect > viewAspect) viewAspect / videoAspect else 1f
            val transform =
                android.graphics.Matrix().apply {
                    setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
                }
            texture.setTransform(transform)
        }
    }

    /**
     * Alterna entre reproducción y pausa y actualiza los iconos si el reproductor está en un estado
     * válido.
     */
    private fun togglePlayback() {
        val mediaPlayer = player ?: return
        try {
            if (mediaPlayer.isPlaying) {
                mediaPlayer.pause()
                updatePlayButtons(playing = false)
            } else {
                mediaPlayer.start()
                updatePlayButtons(playing = true)
            }
        } catch (_: IllegalStateException) {
            return
        }
    }

    /** Sincroniza los iconos central y de controles con el estado de reproducción indicado. */
    private fun updatePlayButtons(playing: Boolean) {
        val icon =
            if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        playButton?.setImageResource(icon)
        controlPlayButton?.setImageResource(icon)
    }

    /**
     * Convierte milisegundos en minutos y segundos con formato m:ss, tratando valores negativos
     * como cero.
     */
    private fun formatTime(milliseconds: Int): String {
        val seconds = milliseconds.coerceAtLeast(0) / 1000
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }

    /**
     * Detiene actualizaciones, cierra la pantalla completa y libera reproductor, superficies y
     * referencias de controles.
     */
    private fun releasePlayer() {
        controlsHandler.removeCallbacks(updateControls)
        fullscreenDialog?.dismiss()
        fullscreenDialog = null
        player?.release()
        player = null
        videoSurface?.release()
        videoSurface = null
        playButton = null
        controlPlayButton = null
        seekBar = null
        currentTime = null
        totalTime = null
        inlineTexture = null
        fullscreenTexture = null
        inlineSurfaceTexture = null
        fullscreenActive = false
    }

    /**
     * Reutiliza o descarga el MP4 del servidor en IO, con límite de 50 MiB y eliminación de
     * descargas incompletas.
     *
     * @param hash Identificador multimedia validado por la ficha.
     * @return Archivo local completo disponible para el reproductor.
     * @throws IOException Si el contenido está vacío, supera el límite o no puede guardarse.
     */
    private suspend fun downloadVideo(hash: String): File =
        withContext(Dispatchers.IO) {
            val directory = File(requireContext().cacheDir, "media").apply { mkdirs() }
            val target = File(directory, "$hash.mp4")
            if (target.isFile && target.length() > 0L) return@withContext target
            val temporary = File(directory, "$hash.part")
            try {
                application.api().media(hash).use { body ->
                    if (body.contentLength() > MAX_CACHED_VIDEO_BYTES)
                        throw IOException("Video exceeds playback size limit")
                    body.byteStream().use { input ->
                        temporary.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_CACHED_VIDEO_BYTES)
                                    throw IOException("Video exceeds playback size limit")
                                output.write(buffer, 0, count)
                            }
                            if (total == 0L) throw IOException("Empty video response")
                        }
                    }
                }
                if (!temporary.renameTo(target)) throw IOException("Unable to cache video")
                target
            } catch (error: Exception) {
                temporary.delete()
                throw error
            }
        }

    /**
     * Añade acciones de foto, vídeo y ubicación para sesiones editoras conectadas y marca la ficha
     * para refrescar al volver.
     */
    private fun renderEditActions(form: LinearLayout, person: CharacterDetail, offline: Boolean) {
        if (!application.session.canEdit || offline) return
        val destinations = intArrayOf(R.id.photoFragment, R.id.videoFragment, R.id.locationFragment)
        val titles = intArrayOf(R.string.photo_label, R.string.video_label, R.string.save_location)
        val labels = intArrayOf(R.string.portrait_short, R.string.video_short, R.string.place_short)
        val icons = intArrayOf(R.drawable.ic_camera, R.drawable.ic_play, R.drawable.ic_location)
        fun open(index: Int) {
            findNavController()
                .currentBackStackEntry
                ?.savedStateHandle
                ?.set("refreshAfterEdit", true)
            navigateWithTransition(
                destinations[index],
                Bundle().apply { putString("characterId", person.id) },
            )
        }
        val row =
            LinearLayout(requireContext()).apply {
                gravity = android.view.Gravity.CENTER
                setPadding(
                    0,
                    context.dp(UiDimensions.SPACE_LARGE_DP),
                    0,
                    context.dp(UiDimensions.SPACE_MEDIUM_DP),
                )
            }
        titles.indices.forEach { index ->
            val column =
                LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                }
            val button =
                com.google.android.material.button.MaterialButton(requireContext()).apply {
                    setIconResource(icons[index])
                    iconTint = ColorStateList.valueOf(context.getColor(R.color.gold))
                    iconPadding = 0
                    iconSize = context.dp(UiDimensions.ICON_SIZE_DP)
                    text = ""
                    contentDescription = getString(titles[index])
                    minimumWidth = 0
                    insetTop = 0
                    insetBottom = 0
                    setPadding(
                        context.dp(UiDimensions.ACTION_ICON_INSET_DP),
                        0,
                        context.dp(UiDimensions.ACTION_ICON_INSET_DP),
                        0,
                    )
                    cornerRadius = context.dp(UiDimensions.ROUND_ACTION_RADIUS_DP)
                    strokeWidth = context.dp(1)
                    strokeColor = ColorStateList.valueOf(context.getColor(R.color.gold))
                    backgroundTintList = ColorStateList.valueOf(context.getColor(R.color.green))
                    setOnClickListener { open(index) }
                }
            column.addView(
                button,
                LinearLayout.LayoutParams(
                    requireContext().dp(UiDimensions.ROUND_ACTION_SIZE_DP),
                    requireContext().dp(UiDimensions.ROUND_ACTION_SIZE_DP),
                ),
            )
            column.label(getString(labels[index])).apply {
                textSize = UiDimensions.CAPTION_SP
                gravity = android.view.Gravity.CENTER
            }
            row.addView(
                column,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
        }
        form.addView(row)
        form.action(R.string.edit_profile) {
            com.google.android.material.dialog
                .MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.edit_profile)
                .setItems(titles.map { getString(it) }.toTypedArray()) { _, index -> open(index) }
                .show()
        }
    }

    /** Libera el reproductor al dejar de estar visible la pantalla. */
    override fun onStop() {
        releasePlayer()
        super.onStop()
    }

    /**
     * Consume las marcas de edición al volver y solicita una nueva ficha con posibilidad de
     * reintentar la red.
     */
    override fun onResume() {
        super.onResume()
        val saved = findNavController().currentBackStackEntry?.savedStateHandle
        val edited = saved?.remove<Boolean>("characterChanged") == true
        if (saved?.remove<Boolean>("refreshAfterEdit") == true || edited) {
            application.cache().requestNetworkRetry()
            model.refresh()
        }
    }

    /** Cancela la descarga de vídeo, libera la reproducción y descarta el formulario destruido. */
    override fun onDestroyView() {
        videoLoad?.cancel()
        videoLoad = null
        releasePlayer()
        content = null
        super.onDestroyView()
    }
}

private const val DETAIL_MEDIA_HEIGHT_DP = 240
private const val MAX_CACHED_VIDEO_BYTES = 50L * 1024L * 1024L
private const val CONTROL_REFRESH_MS = 500L
private const val VIDEO_CONTROLS_ALPHA = 0xCC
