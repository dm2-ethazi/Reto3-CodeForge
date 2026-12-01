package com.codeforge.codeforge.ui

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Filter
import android.widget.TextView
import android.widget.Toast
import android.content.res.ColorStateList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.codeforge.codeforge.R
import com.codeforge.codeforge.databinding.FragmentSettingsBinding
import com.google.android.material.button.MaterialButton
import java.util.Locale
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {
    private var binding: FragmentSettingsBinding? = null
    private val model: SettingsViewModel by viewModels()
    private val languages =
        listOf(
            "es" to R.string.language_es,
            "en" to R.string.language_en,
            "eu" to R.string.language_eu,
        )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View = FragmentSettingsBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = requireNotNull(binding)
        setUpLanguagePicker(ui)
        setUpAppearance(ui)
        val status =
            TextView(requireContext()).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        val check = secondaryAction(R.string.check_server) { model.checkHealth() }
        (ui.save.parent as ViewGroup).apply {
            addView(check)
            addView(status)
        }
        viewLifecycleOwner.lifecycleScope.launch { model.health.collect { status.text = it } }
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

    private fun setUpAppearance(ui: FragmentSettingsBinding) {
        (ui.save.parent as ViewGroup).let { parent ->
            parent.addView(
                secondaryAction(R.string.appearance) { showAppearanceDialog() }
            )
        }
    }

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
                    com.google.android.material.R.attr.colorSecondary,
                )
            val surface =
                com.google.android.material.color.MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorSurface,
                )
            backgroundTintList = ColorStateList.valueOf(surface)
            strokeColor = ColorStateList.valueOf(accent)
            strokeWidth = context.dp(1)
            setTextColor(accent)
            setOnClickListener { onClick() }
            layoutParams =
                android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = context.dp(FIELD_SPACING_DP) }
        }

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

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private class LanguageAdapter(context: Context, items: List<String>) :
        ArrayAdapter<String>(context, R.layout.item_dropdown, items) {
        private val allItems = items
        private val noFilter =
            object : Filter() {
                override fun performFiltering(constraint: CharSequence?): FilterResults =
                    FilterResults().apply {
                        count = allItems.size
                        values = allItems
                    }

                override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                    notifyDataSetChanged()
                }
            }

        override fun getFilter(): Filter = noFilter
    }
}

private const val MIN_TOUCH_HEIGHT_DP = 48
