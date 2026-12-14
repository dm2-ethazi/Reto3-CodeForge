package com.codeforge.codeforge.ui.settings

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Filter
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.codeforge.codeforge.R
import com.codeforge.codeforge.databinding.FragmentSettingsBinding
import com.codeforge.codeforge.ui.common.FIELD_SPACING_DP
import com.codeforge.codeforge.ui.common.LoadingStatusView
import com.codeforge.codeforge.ui.common.dp
import com.codeforge.codeforge.ui.common.label
import com.codeforge.codeforge.ui.common.resetNavigation
import com.google.android.material.button.MaterialButton
import java.util.Locale
import kotlinx.coroutines.launch

/** Permite seleccionar idioma y apariencia, configurar la API y comprobar su disponibilidad. */
class SettingsFragment : Fragment() {
    private var binding: FragmentSettingsBinding? = null
    private val model: SettingsViewModel by viewModels()
    private val languages =
        listOf(
            "es" to R.string.language_es,
            "en" to R.string.language_en,
            "eu" to R.string.language_eu,
        )

    /** Infla el formulario de configuración y conserva su enlace mientras exista la vista. */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View = FragmentSettingsBinding.inflate(inflater, container, false).also { binding = it }.root

    /** Conecta selectores y comprobación del servidor y guarda la URL, volviendo al acceso si cambia. */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = requireNotNull(binding)
        setUpLanguagePicker(ui)
        setUpAppearance(ui)
        val status = LoadingStatusView(requireContext())
        val check = secondaryAction(R.string.check_server) { model.checkHealth() }
        (ui.save.parent as ViewGroup).apply {
            addView(check)
            addView(status)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            model.health.collect { health ->
                val loading = health == "…"
                check.isEnabled = !loading
                status.showStatus(
                    if (loading) getString(R.string.checking_server) else health.orEmpty(),
                    loading = loading,
                )
            }
        }
        if (savedInstanceState == null) ui.server.setText(model.baseUrl)
        ui.back.setOnClickListener { findNavController().popBackStack() }
        ui.save.setOnClickListener {
            when (model.save(ui.server.text?.toString().orEmpty())) {
                null -> ui.serverLayout.error = getString(R.string.server_invalid)
                true -> {
                    Toast.makeText(requireContext(), R.string.server_saved, Toast.LENGTH_SHORT)
                        .show()
                    resetNavigation(R.id.loginFragment)
                }
                false -> findNavController().popBackStack()
            }
        }
    }

    /** Añade al formulario el botón que abre el selector de apariencia. */
    private fun setUpAppearance(ui: FragmentSettingsBinding) {
        (ui.save.parent as ViewGroup).let { parent ->
            parent.addView(
                secondaryAction(R.string.appearance) { showAppearanceDialog() }
            )
        }
    }

    /** Crea una acción de contorno con colores del tema, etiqueta y callback de pulsación. */
    private fun secondaryAction(label: Int, onClick: () -> Unit) =
        MaterialButton(requireContext()).apply {
            setText(label)
            minHeight = context.dp(MIN_TOUCH_HEIGHT_DP)
            cornerRadius = context.dp(12)
            insetTop = 0
            insetBottom = 0
            val accent =
                com.google.android.material.color.MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorOnSurface,
                )
            val surface =
                com.google.android.material.color.MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorSurface,
                )
            backgroundTintList = ColorStateList.valueOf(surface)
            strokeColor = ColorStateList.valueOf(context.getColor(R.color.border_subtle))
            strokeWidth = context.dp(1)
            setTextColor(accent)
            setOnClickListener { onClick() }
            layoutParams =
                android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = context.dp(FIELD_SPACING_DP) }
        }

    /** Muestra las opciones de tema, conserva la elegida y la aplica mediante AppCompat. */
    private fun showAppearanceDialog() {
        val preferences = requireContext().getSharedPreferences("appearance", Context.MODE_PRIVATE)
        val modes =
            intArrayOf(
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                AppCompatDelegate.MODE_NIGHT_NO,
                AppCompatDelegate.MODE_NIGHT_YES,
            )
        val labels =
            arrayOf(
                getString(R.string.theme_system),
                getString(R.string.theme_light),
                getString(R.string.theme_dark),
            )
        val current =
            modes
                .indexOf(preferences.getInt("night_mode", AppCompatDelegate.MODE_NIGHT_YES))
                .coerceAtLeast(0)
        com.google.android.material.dialog
            .MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.appearance)
            .setSingleChoiceItems(labels, current) { dialog, index ->
                preferences.edit().putInt("night_mode", modes[index]).apply()
                dialog.dismiss()
                AppCompatDelegate.setDefaultNightMode(modes[index])
            }
            .show()
    }

    /**
     * Restaura el idioma activo en el desplegable completo y aplica la selección a la configuración local
     * de la app.
     */
    private fun setUpLanguagePicker(ui: FragmentSettingsBinding) {
        val labels = languages.map { getString(it.second) }
        val active =
            AppCompatDelegate.getApplicationLocales()[0]?.language ?: Locale.getDefault().language
        val selected = languages.indexOfFirst { it.first == active }.coerceAtLeast(0)
        ui.language.setAdapter(LanguageAdapter(requireContext(), labels))
        ui.language.setText(labels[selected], false)
        ui.language.setOnItemClickListener { _, _, position, _ ->
            if (position != selected && position in languages.indices) {
                AppCompatDelegate.setApplicationLocales(
                    LocaleListCompat.forLanguageTags(languages[position].first)
                )
            }
        }
    }

    /** Libera el enlace de vistas de configuración para no retener una jerarquía destruida. */
    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    /** Adaptador del selector de idioma que mantiene visibles todas las opciones aunque exista una selección. */
    private class LanguageAdapter(context: Context, items: List<String>) :
        ArrayAdapter<String>(context, R.layout.item_dropdown, items) {
        private val allItems = items
        private val noFilter =
            object : Filter() {
                /** Devuelve todas las etiquetas de idioma sin filtrarlas por el texto seleccionado. */
                override fun performFiltering(constraint: CharSequence?): FilterResults =
                    FilterResults().apply {
                        count = allItems.size
                        values = allItems
                    }

                /** Notifica al desplegable que puede presentar la lista completa de idiomas. */
                override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                    notifyDataSetChanged()
                }
            }

        /** Devuelve el filtro que conserva todas las opciones de idioma. */
        override fun getFilter(): Filter = noFilter
    }
}

private const val MIN_TOUCH_HEIGHT_DP = 48
