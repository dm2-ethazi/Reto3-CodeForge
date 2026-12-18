package com.codeforge.codeforge.ui.common

import android.content.Context
import android.content.res.ColorStateList
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.codeforge.codeforge.AnuarioApplication
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.media.MediaIssue
import com.codeforge.codeforge.data.media.MediaRejected
import com.codeforge.codeforge.data.remote.parseApiProblem
import com.google.android.material.chip.Chip
import java.io.IOException
import retrofit2.HttpException

val Fragment.application: AnuarioApplication
    get() = requireActivity().application as AnuarioApplication

/** Un par de colores legible: acento de casa sobre el que se puede escribir. */
class Accent(val background: Int, val foreground: Int)

/**
 * Devuelve el recurso de color asociado a la casa, o ceniza para una casa desconocida o ausente.
 */
fun houseAccentColor(house: String?): Int =
    when (house) {
        "Gryffindor" -> R.color.gryffindor
        "Slytherin" -> R.color.slytherin
        "Ravenclaw" -> R.color.ravenclaw
        "Hufflepuff" -> R.color.hufflepuff
        else -> R.color.ash
    }

/** Resuelve el color de la casa y el tono de texto que ofrece mayor contraste con él. */
fun houseAccent(context: Context, house: String?): Accent =
    readableAccent(context, houseAccentColor(house))

/** Elige Pergamino o Azul Noche como texto según el contraste real del acento. */
fun readableAccent(context: Context, colorRes: Int): Accent {
    val background = ContextCompat.getColor(context, colorRes)
    val onParchment =
        ColorUtils.calculateContrast(ContextCompat.getColor(context, R.color.parchment), background)
    val onNight =
        ColorUtils.calculateContrast(ContextCompat.getColor(context, R.color.night), background)
    return Accent(
        background,
        if (onParchment >= onNight) ContextCompat.getColor(context, R.color.parchment)
        else ContextCompat.getColor(context, R.color.night),
    )
}

/** Chip de filtro con el acento de la casa, sin depender solo del color. */
fun Chip.applyHouseAccent(colorRes: Int) {
    chipIcon = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.OVAL
        setColor(context.getColor(colorRes))
        setSize(context.dp(9), context.dp(9))
    }
    chipIconTint = null
    chipIconSize = context.dp(9).toFloat()
    iconEndPadding = context.dp(4).toFloat()
    isChipIconVisible = true
    chipStrokeColor = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(context.getColor(R.color.gold), context.getColor(R.color.border_subtle)),
    )
    chipBackgroundColor =
        ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(
                context.getColor(R.color.green),
                com.google.android.material.color.MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorSurface,
                ),
            ),
        )
    setTextColor(
        ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(
                context.getColor(R.color.parchment),
                com.google.android.material.color.MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorOnSurface,
                ),
            ),
        )
    )
}

/**
 * Navega al destino con transición y vacía la pila previa para establecer una nueva raíz de sesión.
 */
fun Fragment.resetNavigation(destination: Int) {
    val controller = findNavController()
    val animations = screenTransitionOptions()
    controller.navigate(
        destination,
        null,
        NavOptions.Builder()
            .setPopUpTo(controller.graph.id, true)
            .setLaunchSingleTop(true)
            .setEnterAnim(R.anim.screen_enter)
            .setExitAnim(R.anim.screen_exit)
            .setPopEnterAnim(R.anim.screen_pop_enter)
            .setPopExitAnim(R.anim.screen_pop_exit)
            .build(),
    )
}

/**
 * Abre [destination] con los argumentos opcionales y las animaciones comunes de avance y retorno.
 */
fun Fragment.navigateWithTransition(destination: Int, args: android.os.Bundle? = null) {
    findNavController().navigate(destination, args, screenTransitionOptions())
}

/** Construye las animaciones compartidas al entrar, salir y volver atrás entre pantallas. */
private fun screenTransitionOptions(): NavOptions =
    NavOptions.Builder()
        .setEnterAnim(R.anim.screen_enter)
        .setExitAnim(R.anim.screen_exit)
        .setPopEnterAnim(R.anim.screen_pop_enter)
        .setPopExitAnim(R.anim.screen_pop_exit)
        .build()

/**
 * Traduce errores de medios, HTTP y red a un mensaje de interfaz, priorizando el mensaje
 * estructurado del servidor.
 */
fun Throwable.userMessage(context: Context): String {
    if (this is com.codeforge.codeforge.data.media.MediaRejected)
        return context.getString(
            when (issue) {
                com.codeforge.codeforge.data.media.MediaIssue.IMAGE -> R.string.image_invalid
                com.codeforge.codeforge.data.media.MediaIssue.PERMISSION -> R.string.edit_unavailable
                com.codeforge.codeforge.data.media.MediaIssue.VIDEO -> R.string.video_invalid
                com.codeforge.codeforge.data.media.MediaIssue.LOCATION -> R.string.location_invalid
                else -> R.string.generic_error
            }
        )
    return if (this is HttpException) {
        val problem =
            parseApiProblem(
                runCatching { response()?.errorBody()?.source()?.peek()?.readUtf8() }.getOrNull()
            )
        problem?.message
            ?: context.getString(
                if (code() == java.net.HttpURLConnection.HTTP_UNAUTHORIZED) R.string.unauthorized
                else R.string.http_error,
                code(),
            )
    } else
        context.getString(
            if (this is IOException) R.string.network_error else R.string.generic_error
        )
}
