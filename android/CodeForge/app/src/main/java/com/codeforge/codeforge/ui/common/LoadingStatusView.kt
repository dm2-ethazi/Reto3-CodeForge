package com.codeforge.codeforge.ui.common

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.codeforge.codeforge.R
import com.codeforge.codeforge.ui.media.DraftOperation
import com.google.android.material.color.MaterialColors
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.progressindicator.LinearProgressIndicator

/**
 * Panel reutilizable de estado con espera animada, porcentaje real opcional y colores del tema activo.
 *
 * El texto anuncia sus cambios como región accesible; los indicadores son decorativos para evitar
 * anuncios duplicados. El panel permanece oculto hasta recibir un mensaje no vacío.
 *
 * @param context Contexto de la pantalla con el tema Material que proporciona los colores del panel.
 */
class LoadingStatusView(context: Context) : LinearLayout(context) {
    private val accent = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondary)
    private val spinner = CircularProgressIndicator(context).apply {
        isIndeterminate = true
        indicatorSize = context.dp(26)
        indicatorInset = 0
        trackThickness = context.dp(3)
        setIndicatorColor(accent)
        trackColor = ColorUtils.setAlphaComponent(accent, 35)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        isVisible = false
    }
    private val message = TextView(context).apply {
        textSize = 14f
        setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val progressBar = LinearProgressIndicator(context).apply {
        max = 100
        trackThickness = context.dp(3)
        trackCornerRadius = context.dp(2)
        setIndicatorColor(accent)
        trackColor = ColorUtils.setAlphaComponent(accent, 35)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        isVisible = false
    }

    init {
        orientation = VERTICAL
        setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(12))
        background = GradientDrawable().apply {
            cornerRadius = context.dp(12).toFloat()
            setColor(ColorUtils.setAlphaComponent(accent, 14))
            setStroke(context.dp(1), ColorUtils.setAlphaComponent(accent, 45))
        }
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(8)
            bottomMargin = context.dp(8)
        }
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(spinner, LayoutParams(context.dp(26), context.dp(26)))
        row.addView(message, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(row)
        addView(progressBar, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(4)).apply {
            topMargin = context.dp(10)
        })
        isVisible = false
    }

    /**
     * Actualiza el mensaje y los indicadores desde el hilo principal. Un mensaje vacío oculta el panel.
     *
     * Anima la entrada cuando el panel aparece ya adjunto a la ventana y conserva el texto sin volver a
     * anunciarlo si no ha cambiado. Los indicadores dejan de mostrarse cuando termina la espera.
     *
     * @param value Mensaje de la operación; los espacios en blanco también ocultan el panel.
     * @param loading Activa el anillo de espera mientras la operación sigue pendiente.
     * @param progress Porcentaje real limitado a 0..100; null omite la barra. Solo se muestra durante la carga.
     */
    fun showStatus(value: CharSequence, loading: Boolean = false, progress: Int? = null) {
        val appearing = !isVisible && value.isNotBlank()
        if (message.text.toString() != value.toString()) message.text = value
        spinner.isVisible = loading
        (message.layoutParams as LayoutParams).marginStart = if (loading) context.dp(12) else 0
        message.requestLayout()
        progressBar.isVisible = loading && progress != null
        if (progress != null) progressBar.setProgressCompat(progress.coerceIn(0, 100), true)
        isVisible = value.isNotBlank()
        if (appearing && isAttachedToWindow) {
            alpha = 0f
            translationY = context.dp(4).toFloat()
            animate().alpha(1f).translationY(0f).setDuration(180).start()
        }
    }

    /** Detiene y oculta los indicadores sin borrar el mensaje ni ocultar un panel que tenga contenido. */
    fun stopLoading() {
        showStatus(message.text)
    }

    /**
     * Traduce el estado del borrador multimedia a un mensaje y una animación de carga.
     *
     * La importación usa espera indeterminada. Durante la subida muestra el porcentaje transmitido y,
     * al llegar al 100 %, mantiene el anillo mientras espera la confirmación de guardado del servidor.
     * Un error o una cancelación detienen los indicadores y presentan el mensaje correspondiente.
     *
     * @param operation Último estado publicado por el modelo de importación y subida.
     */
    fun showOperation(operation: DraftOperation) {
        when {
            operation.busy -> {
                val value = when {
                    !operation.uploading -> context.getString(R.string.importing_media)
                    operation.progress >= 100 -> context.getString(R.string.saving_media)
                    else -> context.getString(R.string.upload_progress, operation.progress)
                }
                showStatus(value, loading = true,
                    progress = operation.progress.takeIf { operation.uploading && it < 100 })
            }
            operation.cancelled -> showStatus(context.getString(R.string.upload_cancelled))
            operation.error != null -> showStatus(operation.error.userMessage(context))
            else -> stopLoading()
        }
    }
}

/**
 * Crea y añade al formulario un panel de estado con márgenes y colores compartidos.
 *
 * @return Panel inicialmente oculto que el llamador actualiza mediante [LoadingStatusView.showStatus].
 */
fun LinearLayout.loadingStatus(): LoadingStatusView = LoadingStatusView(context).also(::addView)
