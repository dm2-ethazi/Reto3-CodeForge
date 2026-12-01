package com.codeforge.codeforge.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.codeforge.codeforge.R
import com.google.android.material.color.MaterialColors
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/** Convierte una distancia en dp a píxeles enteros usando la densidad del contexto. */
fun Context.dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()

/** Crea un contenedor vertical con los márgenes comunes de los formularios del anuario. */
fun Context.form(): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(FORM_MARGIN_DP), dp(FORM_TOP_DP), dp(FORM_MARGIN_DP), dp(FORM_BOTTOM_DP))
        layoutParams =
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
    }

/** Envuelve el formulario en un contenedor desplazable que rellena el área visible. */
fun Context.scroll(content: LinearLayout): NestedScrollView =
    NestedScrollView(this).apply {
        isFillViewport = true
        addView(content)
    }

/**
 * Añade texto al formulario y lo devuelve; los encabezados reciben tipografía, acento y semántica accesible
 * propios.
 */
fun LinearLayout.label(value: CharSequence, heading: Boolean = false): TextView =
    TextView(context).also {
        it.text = value
        it.textSize = if (heading) HEADING_SIZE_SP else BODY_SIZE_SP
        it.setPadding(0, context.dp(FIELD_SPACING_DP), 0, context.dp(FIELD_SPACING_DP))
        if (heading) {
            it.typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD)
            it.setTextColor(
                MaterialColors.getColor(it, com.google.android.material.R.attr.colorSecondary)
            )
            it.letterSpacing = 0.01f
            androidx.core.view.ViewCompat.setAccessibilityHeading(it, true)
        } else
            it.setTextColor(
                MaterialColors.getColor(it, com.google.android.material.R.attr.colorOnSurfaceVariant)
            )
        addView(it)
        if (heading)
            addView(
                View(context).apply { setBackgroundColor(context.getColor(R.color.bronze)) },
                LinearLayout.LayoutParams(context.dp(36), context.dp(2)).apply {
                    bottomMargin = context.dp(FIELD_SPACING_DP)
                },
            )
    }

/** Añade y devuelve un botón con tamaño táctil mínimo, estilo según la acción y callback de pulsación. */
fun LinearLayout.action(title: Int, onClick: () -> Unit): MaterialButton =
    MaterialButton(context).also {
        it.setText(title)
        it.minHeight = context.dp(MIN_TOUCH_HEIGHT_DP)
        val primary =
            title == R.string.save || title == R.string.photo_capture ||
                title == R.string.send_photo || title == R.string.send_video
        it.cornerRadius = context.dp(10)
        it.insetTop = 0
        it.insetBottom = 0
        it.strokeWidth = if (primary) 0 else context.dp(1)
        val surface =
            MaterialColors.getColor(it, com.google.android.material.R.attr.colorSurface)
        val accent =
            MaterialColors.getColor(it, com.google.android.material.R.attr.colorSecondary)
        val onPrimary =
            MaterialColors.getColor(it, com.google.android.material.R.attr.colorOnPrimary)
        it.strokeColor =
            ColorStateList.valueOf(if (primary) context.getColor(R.color.bronze) else accent)
        it.backgroundTintList =
            ColorStateList.valueOf(if (primary) context.getColor(R.color.gold) else surface)
        it.setTextColor(if (primary) onPrimary else accent)
        it.elevation = context.dp(1).toFloat()
        it.setPadding(context.dp(16), 0, context.dp(16), 0)
        it.layoutParams =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = context.dp(4) }
        it.cornerRadius = context.dp(12)
        it.setOnClickListener { onClick() }
        addView(it)
    }

/** Añade un campo Material con etiqueta y tipo de entrada configurados, y devuelve el editor de texto. */
fun LinearLayout.input(
    title: Int,
    type: Int = android.text.InputType.TYPE_CLASS_TEXT,
): TextInputEditText {
    val box = TextInputLayout(context).apply { setHint(title) }
    val edit =
        TextInputEditText(context).apply {
            inputType = type
            minHeight = context.dp(INPUT_HEIGHT_DP)
            layoutParams =
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
        }
    box.addView(edit)
    addView(box)
    return edit
}

/** Marca la vista como región accesible de actualización cortés y actualiza el texto solo si ha cambiado. */
fun View.announceStatus(value: CharSequence) {
    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    if (this is TextView && text.toString() != value.toString()) text = value
}

internal const val FORM_MARGIN_DP = 20
internal const val FIELD_SPACING_DP = 8
internal const val CAPTURE_PREVIEW_HEIGHT_DP = 300
private const val FORM_TOP_DP = 12
private const val FORM_BOTTOM_DP = 24
private const val HEADING_SIZE_SP = 22f
private const val BODY_SIZE_SP = 16f
private const val MIN_TOUCH_HEIGHT_DP = 48
private const val INPUT_HEIGHT_DP = 56
