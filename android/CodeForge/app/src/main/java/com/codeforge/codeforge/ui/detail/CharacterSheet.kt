package com.codeforge.codeforge.ui.detail

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import coil.load
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.model.CharacterDetail
import com.codeforge.codeforge.ui.common.UiDimensions
import com.codeforge.codeforge.ui.common.dp
import com.codeforge.codeforge.ui.common.eyebrow
import com.codeforge.codeforge.ui.common.form
import com.codeforge.codeforge.ui.common.label

/** Portada de la ficha con retrato, degradado y navegación superpuesta. */
fun LinearLayout.characterCover(
    person: CharacterDetail,
    portraitUrl: String?,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    val form = this
    val hero =
        FrameLayout(context).apply {
            layoutParams =
                LinearLayout.LayoutParams(
                    -1,
                    context.dp(
                        (resources.configuration.screenWidthDp * UiDimensions.HERO_RATIO)
                            .toInt()
                            .coerceIn(UiDimensions.HERO_MIN_DP, UiDimensions.HERO_MAX_DP)
                    ),
                )
            setBackgroundResource(R.drawable.bg_media_frame)
        }
    val image =
        ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = context.getString(R.string.portrait_description, person.nombre)
        }
    hero.addView(image, FrameLayout.LayoutParams(-1, -1))
    hero.addView(
        View(context).apply { setBackgroundResource(R.drawable.bg_portrait_fade) },
        FrameLayout.LayoutParams(
            -1,
            context.dp(UiDimensions.HERO_FADE_DP),
            android.view.Gravity.BOTTOM,
        ),
    )
    val title = coverTitle(person)
    hero.addView(
        title,
        FrameLayout.LayoutParams(
            -1,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.BOTTOM,
        ),
    )
    val toolbar = coverToolbar(onBack, onSettings, onRefresh)
    hero.addView(
        toolbar,
        FrameLayout.LayoutParams(
            -1,
            context.dp(UiDimensions.TOOLBAR_HEIGHT_DP),
            android.view.Gravity.TOP,
        ),
    )
    form.addView(hero)
    image.load(portraitUrl) {
        placeholder(R.drawable.portrait_placeholder)
        error(R.drawable.portrait_placeholder)
        fallback(R.drawable.portrait_placeholder)
        crossfade(true)
    }
}

/** Historia y citas con jerarquía editorial, antes de las acciones de edición. */
fun LinearLayout.characterStory(person: CharacterDetail) {
    val form = this
    val wand =
        person.varita?.let {
            listOfNotNull(it.madera, it.nucleo, it.longitudCm?.let { cm -> "$cm cm" })
                .joinToString(" · ")
        }
    form
        .label(wand?.takeIf { it.isNotBlank() } ?: context.getString(R.string.not_available))
        .apply {
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = UiDimensions.MONOSPACE_SP
            setTextColor(
                com.google.android.material.color.MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorSecondary,
                )
            )
        }
    form.eyebrow(R.string.story_title)
    val biography = person.editorial?.biografia.orEmpty().filter { it.isNotBlank() }.joinToString("\n\n")
    form.label(biography.ifBlank { context.getString(R.string.not_available) }).apply {
        textSize = UiDimensions.BODY_SP
        setLineSpacing(0f, UiDimensions.BODY_LINE_HEIGHT)
    }
    person.editorial
        ?.citas
        ?.takeIf { it.isNotEmpty() }
        ?.let { quotes ->
            val quoteRow = LinearLayout(context)
            quoteRow.addView(
                View(context).apply { setBackgroundColor(context.getColor(R.color.gold)) },
                LinearLayout.LayoutParams(context.dp(2), -1),
            )
            quoteRow.label(quotes.joinToString("\n") { "«$it»" }).apply {
                setPadding(
                    context.dp(UiDimensions.SPACE_LARGE_DP),
                    context.dp(UiDimensions.SPACE_MEDIUM_DP),
                    0,
                    context.dp(UiDimensions.SPACE_MEDIUM_DP),
                )
                setLineSpacing(0f, UiDimensions.QUOTE_LINE_HEIGHT)
                setTextColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        this,
                        com.google.android.material.R.attr.colorOnSurface,
                    )
                )
            }
            form.addView(quoteRow)
        }
}

/** Mantiene los datos complementarios debajo de las acciones principales de la ficha. */
fun LinearLayout.characterExtraFields(person: CharacterDetail) {
    val form = this
    fun field(title: Int, value: String?) {
        if (!value.isNullOrBlank()) {
            form.eyebrow(title)
            form.label(value).apply { textSize = UiDimensions.SECONDARY_BODY_SP }
        }
    }
    field(R.string.alias_label, person.alias?.joinToString(", "))
    field(R.string.birth_date_label, person.fechaNacimiento)
    field(R.string.birth_year_label, person.anioNacimiento?.toString())
    field(R.string.birth_place_label, person.lugarNacimiento)
    field(R.string.birth_country_label, person.paisNacimiento)
    field(R.string.species_label, person.especie)
    field(R.string.gender_label, person.genero)
    field(R.string.blood_status_label, person.linaje)
    field(R.string.patronus_label, person.patronus)
    field(R.string.animagus_label, person.animagus)
    field(R.string.facts_label, person.editorial?.curiosidades?.joinToString("\n"))
    field(R.string.tags_label, person.editorial?.etiquetas?.joinToString(", "))
    field(R.string.place_label, person.ubicacionMuggle?.nombreLugar)
    person.ubicacionMuggle?.let {
        field(R.string.coordinates_label, "${it.latitud}, ${it.longitud}")
    }
    field(R.string.updated_label, person.actualizadoEn)
    field(R.string.reviewed_by_label, person.editorial?.revisionUsuario)
    field(R.string.reviewed_at_label, person.editorial?.revisionFecha)
}

/** Nombre y casa sobre la zona inferior del retrato. */
private fun LinearLayout.coverTitle(person: CharacterDetail): LinearLayout {
    val title =
        context.form().apply {
            setPadding(
                context.dp(UiDimensions.SCREEN_MARGIN_DP),
                0,
                context.dp(UiDimensions.SCREEN_MARGIN_DP),
                context.dp(UiDimensions.SPACE_SECTION_DP),
            )
        }
    title.label(person.nombre, true).apply {
        textSize = UiDimensions.HERO_TITLE_SP
        setTextColor(context.getColor(R.color.parchment))
    }
    title
        .label(
            listOfNotNull(
                if (person.summary().casa == "Sin casa") context.getString(R.string.no_house)
                else person.casa,
                person.rol,
            )
                .joinToString(" · ")
                .uppercase(java.util.Locale.getDefault())
        )
        .apply {
            textSize = UiDimensions.CAPTION_SP
            letterSpacing = UiDimensions.HOUSE_TRACKING
            setTextColor(context.getColor(R.color.gold))
        }
    return title
}

/** Navegación de la portada, independiente del contenido de la ficha. */
private fun LinearLayout.coverToolbar(
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
): com.google.android.material.appbar.MaterialToolbar {
    val toolbar =
        com.google.android.material.appbar.MaterialToolbar(context).apply {
            setNavigationIcon(R.drawable.ic_back)
            navigationContentDescription = context.getString(R.string.back)
            setNavigationOnClickListener { onBack() }
            menu.add(R.string.settings).apply {
                setIcon(R.drawable.ic_settings)
                setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
                setOnMenuItemClickListener {
                    onSettings()
                    true
                }
            }
            menu.add(R.string.refresh).setOnMenuItemClickListener {
                onRefresh()
                true
            }
        }
    return toolbar
}
