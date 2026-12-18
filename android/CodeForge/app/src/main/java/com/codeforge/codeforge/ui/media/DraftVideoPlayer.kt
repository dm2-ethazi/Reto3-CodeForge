package com.codeforge.codeforge.ui.media

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.codeforge.codeforge.R
import com.codeforge.codeforge.ui.common.CAPTURE_PREVIEW_HEIGHT_DP
import com.codeforge.codeforge.ui.common.dp
import com.google.android.material.color.MaterialColors
import java.io.IOException

/** Reproductor para el vídeo temporal, con los mismos controles básicos que la ficha del personaje. */
internal class DraftVideoPlayer(
    context: Context,
    private val onLoading: (Boolean) -> Unit,
    private val onError: () -> Unit,
    private val onFirstFrame: () -> Unit,
) : FrameLayout(context) {
    private val controlsHandler = Handler(Looper.getMainLooper())
    private var selectedPath: String? = null
    private var mediaPlayer: MediaPlayer? = null
    private var videoSurface: Surface? = null
    private var prepared = false
    private var firstFrameRendered = false
    private val texture = TextureView(context)
    private val thumbnail = ImageView(context)
    private val centerPlay = createPlayButton(context, context.dp(64))
    private val controlsPlay = createPlayButton(context, context.dp(40))
    private val currentTime = createTimeLabel(context)
    private val totalTime = createTimeLabel(context)
    private val seekBar = createSeekBar(context)

    private val updateControls =
        object : Runnable {
            override fun run() {
                val player = mediaPlayer ?: return
                if (prepared) {
                    runCatching {
                        if (player.isPlaying) {
                            seekBar.progress = player.currentPosition
                            currentTime.text = formatTime(player.currentPosition)
                        }
                    }
                    controlsHandler.postDelayed(this, CONTROL_REFRESH_MS)
                }
            }
        }

    val isPrepared: Boolean
        get() = prepared

    init {
        setBackgroundResource(R.drawable.bg_media_frame)
        isVisible = false
        clipToOutline = true
        clipChildren = true
        layoutParams =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                context.dp(CAPTURE_PREVIEW_HEIGHT_DP),
            )

        texture.contentDescription = context.getString(R.string.video_label)
        addView(
            texture,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        thumbnail.apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = context.getString(R.string.video_preview)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isVisible = false
        }
        addView(
            thumbnail,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        centerPlay.apply {
            contentDescription = context.getString(R.string.video_play_pause)
            isEnabled = false
            alpha = DISABLED_ALPHA
            setOnClickListener { togglePlayback() }
        }
        addView(centerPlay, LayoutParams(context.dp(64), context.dp(64), Gravity.CENTER))

        addView(
            createControls(context),
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM),
        )

        texture.surfaceTextureListener =
            object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(
                    surface: SurfaceTexture,
                    width: Int,
                    height: Int,
                ) {
                    selectedPath?.let { prepare(it, surface) }
                }

                override fun onSurfaceTextureSizeChanged(
                    surface: SurfaceTexture,
                    width: Int,
                    height: Int,
                ) = fitVideo(width, height)

                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                    releasePlayer()
                    return true
                }

                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
    }

    /** Carga un borrador local y conserva una sola superficie de vídeo dentro de la pantalla. */
    fun load(path: String?) {
        if (selectedPath == path && (path == null || mediaPlayer != null)) return
        releasePlayer()
        selectedPath = path
        firstFrameRendered = false
        thumbnail.setImageDrawable(null)
        thumbnail.isVisible = path != null
        isVisible = path != null
        updatePlayButtons(playing = false, enabled = false)
        if (path == null) {
            onLoading(false)
            return
        }
        onLoading(true)
        if (texture.isAvailable) texture.surfaceTexture?.let { prepare(path, it) }
    }

    /** Actualiza la imagen de respaldo que se muestra mientras el reproductor prepara el MP4. */
    fun setThumbnail(bitmap: android.graphics.Bitmap?) {
        thumbnail.setImageBitmap(bitmap)
        thumbnail.isVisible = selectedPath != null && bitmap != null && !firstFrameRendered
    }

    /** Libera el reproductor al ocultarse la pantalla y deja listo el borrador para reabrirse. */
    fun stopPlayback() {
        releasePlayer()
        onLoading(false)
    }

    /** Libera el reproductor y borra la ruta asociada a esta vista. */
    fun dispose() {
        stopPlayback()
        selectedPath = null
    }

    private fun prepare(path: String, surfaceTexture: SurfaceTexture) {
        if (mediaPlayer != null || path != selectedPath) return
        val player = MediaPlayer()
        val surface = Surface(surfaceTexture)
        mediaPlayer = player
        videoSurface = surface
        prepared = false
        try {
            player.setDataSource(path)
            player.setSurface(surface)
            player.setOnPreparedListener { ready ->
                if (mediaPlayer !== ready) return@setOnPreparedListener
                prepared = true
                ready.isLooping = true
                seekBar.max = ready.duration.coerceAtLeast(1)
                seekBar.isEnabled = ready.duration > 0
                totalTime.text = formatTime(ready.duration)
                updatePlayButtons(playing = false, enabled = true)
                fitVideo(texture.width, texture.height)
                onLoading(false)
                controlsHandler.removeCallbacks(updateControls)
                controlsHandler.post(updateControls)
            }
            player.setOnInfoListener { active, what, _ ->
                if (
                    mediaPlayer === active &&
                        what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START
                ) {
                    firstFrameRendered = true
                    thumbnail.isVisible = false
                    onFirstFrame()
                }
                false
            }
            player.setOnErrorListener { failed, _, _ ->
                if (mediaPlayer === failed) {
                    releasePlayer()
                    onLoading(false)
                    onError()
                }
                true
            }
            player.prepareAsync()
        } catch (_: IOException) {
            releasePlayer()
            onLoading(false)
            onError()
        } catch (_: IllegalArgumentException) {
            releasePlayer()
            onLoading(false)
            onError()
        } catch (_: IllegalStateException) {
            releasePlayer()
            onLoading(false)
            onError()
        }
    }

    private fun createControls(context: Context): LinearLayout {
        val row =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
                setBackgroundColor(
                    ColorUtils.setAlphaComponent(
                        MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface),
                        CONTROLS_ALPHA,
                    )
                )
            }
        controlsPlay.apply {
            contentDescription = context.getString(R.string.video_play_pause)
            isEnabled = false
            alpha = DISABLED_ALPHA
            setOnClickListener { togglePlayback() }
        }
        currentTime.text = formatTime(0)
        totalTime.text = formatTime(0)
        seekBar.apply {
            max = 1
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, context.dp(40), 1f)
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                        if (fromUser) currentTime.text = formatTime(value)
                    }

                    override fun onStartTrackingTouch(bar: SeekBar) = Unit

                    override fun onStopTrackingTouch(bar: SeekBar) {
                        runCatching { mediaPlayer?.seekTo(bar.progress) }
                    }
                }
            )
        }
        row.addView(controlsPlay)
        row.addView(currentTime)
        row.addView(seekBar)
        row.addView(totalTime)
        return row
    }

    private fun togglePlayback() {
        val player = mediaPlayer ?: return
        if (!prepared) return
        runCatching {
            if (player.isPlaying) {
                player.pause()
                updatePlayButtons(playing = false, enabled = true)
            } else {
                player.start()
                updatePlayButtons(playing = true, enabled = true)
            }
        }
    }

    private fun updatePlayButtons(playing: Boolean, enabled: Boolean) {
        val icon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        centerPlay.setImageResource(icon)
        controlsPlay.setImageResource(icon)
        centerPlay.isEnabled = enabled
        controlsPlay.isEnabled = enabled
        centerPlay.alpha = if (enabled) 1f else DISABLED_ALPHA
        controlsPlay.alpha = if (enabled) 1f else DISABLED_ALPHA
    }

    private fun releasePlayer() {
        controlsHandler.removeCallbacks(updateControls)
        prepared = false
        firstFrameRendered = false
        mediaPlayer?.release()
        mediaPlayer = null
        videoSurface?.release()
        videoSurface = null
        thumbnail.isVisible = selectedPath != null && thumbnail.drawable != null
        seekBar.isEnabled = false
        seekBar.progress = 0
        currentTime.text = formatTime(0)
        totalTime.text = formatTime(0)
        updatePlayButtons(playing = false, enabled = false)
    }

    private fun fitVideo(width: Int, height: Int) {
        val player = mediaPlayer ?: return
        if (player.videoWidth <= 0 || player.videoHeight <= 0 || width <= 0 || height <= 0) return
        val viewAspect = width.toFloat() / height
        val videoAspect = player.videoWidth.toFloat() / player.videoHeight
        val scaleX = if (videoAspect > viewAspect) 1f else videoAspect / viewAspect
        val scaleY = if (videoAspect > viewAspect) viewAspect / videoAspect else 1f
        texture.post {
            texture.setTransform(
                Matrix().apply { setScale(scaleX, scaleY, width / 2f, height / 2f) }
            )
        }
    }

    private fun formatTime(milliseconds: Int): String {
        val seconds = milliseconds.coerceAtLeast(0) / MILLIS_PER_SECOND
        return "%d:%02d".format(seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
    }

    private fun createPlayButton(context: Context, size: Int) =
        ImageButton(context).apply {
            setImageResource(android.R.drawable.ic_media_play)
            imageTintList =
                ColorStateList.valueOf(
                    MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondary)
                )
            background = null
            layoutParams = LinearLayout.LayoutParams(size, size)
        }

    private fun createTimeLabel(context: Context) =
        TextView(context).apply {
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
            textSize = 12f
        }

    private fun createSeekBar(context: Context) =
        SeekBar(context).apply {
            val accent = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondary)
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(accent)
        }

    private companion object {
        const val CONTROL_REFRESH_MS = 500L
        const val CONTROLS_ALPHA = 190
        const val DISABLED_ALPHA = 0.5f
        const val MILLIS_PER_SECOND = 1000
        const val SECONDS_PER_MINUTE = 60
    }
}
