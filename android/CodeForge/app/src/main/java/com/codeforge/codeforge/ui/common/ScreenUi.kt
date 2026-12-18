package com.codeforge.codeforge.ui.common

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.codeforge.codeforge.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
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
        setBackgroundColor(
            com.google.android.material.color.MaterialColors.getColor(
                content,
                android.R.attr.colorBackground,
            )
        )
        addView(content)
    }

/**
 * Añade texto al formulario y lo devuelve; los encabezados reciben tipografía, acento y semántica
 * accesible propios.
 */
fun LinearLayout.label(value: CharSequence, heading: Boolean = false): TextView =
    TextView(context).also {
        it.text = value
        it.textSize = if (heading) HEADING_SIZE_SP else BODY_SIZE_SP
        it.setPadding(0, context.dp(FIELD_SPACING_DP), 0, context.dp(FIELD_SPACING_DP))
        if (heading) {
            it.setPadding(0, context.dp(FIELD_SPACING_DP), 0, context.dp(HEADING_BOTTOM_DP))
            it.typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD)
            it.setTextColor(
                MaterialColors.getColor(it, com.google.android.material.R.attr.colorOnSurface)
            )
            it.letterSpacing = UiDimensions.TITLE_TRACKING
            androidx.core.view.ViewCompat.setAccessibilityHeading(it, true)
        } else
            it.setTextColor(
                MaterialColors.getColor(
                    it,
                    com.google.android.material.R.attr.colorOnSurfaceVariant,
                )
            )
        addView(it)
    }

/**
 * Añade y devuelve un botón con tamaño táctil mínimo, estilo según la acción y callback de
 * pulsación.
 */
fun LinearLayout.action(
    title: Int,
    sameColor: Boolean = false,
    onClick: () -> Unit,
): MaterialButton =
    MaterialButton(context).also {
        it.setText(title)
        it.minHeight = context.dp(MIN_TOUCH_HEIGHT_DP)
        val primary =
            sameColor ||
                title in
                    setOf(
                        R.string.save,
                        R.string.photo_capture,
                        R.string.record_video,
                        R.string.send_photo,
                        R.string.send_video,
                        R.string.save_location,
                        R.string.photo_gallery,
                        R.string.edit_profile,
                    )
        it.insetTop = 0
        it.insetBottom = 0
        it.strokeWidth = if (primary) 0 else context.dp(1)
        val surface = MaterialColors.getColor(it, com.google.android.material.R.attr.colorSurface)
        val accent = MaterialColors.getColor(it, com.google.android.material.R.attr.colorOnSurface)
        val onPrimary =
            MaterialColors.getColor(it, com.google.android.material.R.attr.colorOnPrimary)
        it.strokeColor =
            ColorStateList.valueOf(if (primary) context.getColor(R.color.bronze) else context.getColor(R.color.border_subtle))
        it.iconTint = ColorStateList.valueOf(if (primary) onPrimary else accent)
        it.iconSize = context.dp(UiDimensions.ICON_SIZE_DP)
        it.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        it.backgroundTintList =
            ColorStateList.valueOf(
                if (primary) MaterialColors.getColor(it, androidx.appcompat.R.attr.colorPrimary)
                else surface
            )
        it.setTextColor(if (primary) onPrimary else accent)
        it.elevation = 0f
        it.textSize = UiDimensions.BODY_SP
        if (primary) it.setTypeface(it.typeface, android.graphics.Typeface.BOLD)
        it.setPadding(
            context.dp(UiDimensions.SPACE_SECTION_DP),
            0,
            context.dp(UiDimensions.SPACE_SECTION_DP),
            0,
        )
        it.layoutParams =
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply {
                    topMargin = context.dp(UiDimensions.SPACE_SMALL_DP)
                    bottomMargin = context.dp(UiDimensions.SPACE_SMALL_DP)
                }
        it.cornerRadius = context.dp(UiDimensions.SPACE_LARGE_DP)
        it.setOnClickListener { onClick() }
        addView(it)
    }

/**
 * Añade un campo Material con etiqueta y tipo de entrada configurados, y devuelve el editor de
 * texto.
 */
fun LinearLayout.input(
    title: Int,
    type: Int = android.text.InputType.TYPE_CLASS_TEXT,
): TextInputEditText {
    val box =
        TextInputLayout(context).apply {
            setHint(title)
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            val radius = context.dp(UiDimensions.SPACE_LARGE_DP).toFloat()
            setBoxCornerRadii(radius, radius, radius, radius)
        }
    val edit =
        TextInputEditText(context).apply {
            inputType = type
            background = null
            textSize = UiDimensions.SECONDARY_BODY_SP
            setPadding(
                context.dp(UiDimensions.SPACE_SECTION_DP),
                context.dp(UiDimensions.SPACE_LARGE_DP),
                context.dp(UiDimensions.SPACE_SECTION_DP),
                context.dp(UiDimensions.SPACE_LARGE_DP),
            )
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

/**
 * Marca la vista como región accesible de actualización cortés y actualiza el texto solo si ha
 * cambiado.
 */
fun View.announceStatus(value: CharSequence) {
    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    if (this is TextView && text.toString() != value.toString()) text = value
}

/** Cabecera compacta con retorno accesible, rótulo centrado e icono de sección. */
fun LinearLayout.screenBar(title: Int, icon: Int, onBack: () -> Unit) {
    val row =
        LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, context.dp(UiDimensions.TOUCH_TARGET_DP))
        }
    val back =
        MaterialButton(context, null, com.google.android.material.R.attr.materialButtonStyle)
            .apply {
                setIconResource(R.drawable.ic_back)
                iconTint =
                    ColorStateList.valueOf(
                        MaterialColors.getColor(
                            this,
                            com.google.android.material.R.attr.colorOnSurface,
                        )
                    )
                iconPadding = 0
                backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
                text = ""
                contentDescription = context.getString(R.string.back)
                minimumWidth = 0
                setPadding(
                    context.dp(UiDimensions.SPACE_LARGE_DP),
                    0,
                    context.dp(UiDimensions.SPACE_LARGE_DP),
                    0,
                )
                setOnClickListener { onBack() }
            }
    row.addView(
        back,
        LinearLayout.LayoutParams(
            context.dp(UiDimensions.TOUCH_TARGET_DP),
            context.dp(UiDimensions.TOUCH_TARGET_DP),
        ),
    )
    row.eyebrow(title).apply {
        gravity = android.view.Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    row.addView(
        android.widget.ImageView(context).apply {
            setImageResource(icon)
            setPadding(
                context.dp(UiDimensions.ICON_INSET_DP),
                context.dp(UiDimensions.ICON_INSET_DP),
                context.dp(UiDimensions.ICON_INSET_DP),
                context.dp(UiDimensions.ICON_INSET_DP),
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },
        LinearLayout.LayoutParams(
            context.dp(UiDimensions.SECTION_ICON_BOX_DP),
            context.dp(UiDimensions.SECTION_ICON_BOX_DP),
        ),
    )
    addView(row)
}

/** Rótulo editorial discreto para separar secciones sin competir con el título. */
fun LinearLayout.eyebrow(title: Int): TextView =
    label(context.getString(title)).apply {
        text = text.toString().uppercase(java.util.Locale.getDefault())
        textSize = UiDimensions.EYEBROW_SP
        letterSpacing = UiDimensions.EYEBROW_TRACKING
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
    }

internal const val FORM_MARGIN_DP = 20
internal const val FIELD_SPACING_DP = 8
internal const val CAPTURE_PREVIEW_HEIGHT_DP = 300
private const val FORM_TOP_DP = 4
private const val FORM_BOTTOM_DP = 24
private const val HEADING_SIZE_SP = 28f
private const val BODY_SIZE_SP = 16f
private const val MIN_TOUCH_HEIGHT_DP = 50
private const val INPUT_HEIGHT_DP = 56
private const val HEADING_BOTTOM_DP = 4
