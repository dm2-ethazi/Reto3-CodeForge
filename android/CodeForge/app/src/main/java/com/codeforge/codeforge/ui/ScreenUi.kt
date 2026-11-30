package com.codeforge.codeforge.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

fun Context.dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()

fun Context.form(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(20), dp(12), dp(20), dp(24))
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}

fun Context.scroll(content: LinearLayout): NestedScrollView = NestedScrollView(this).apply {
    isFillViewport = true
    addView(content)
}

fun LinearLayout.label(value: CharSequence, heading: Boolean = false): TextView = TextView(context).also {
    it.text = value
    it.textSize = if (heading) 22f else 16f
    it.setPadding(0, context.dp(8), 0, context.dp(8))
    if (heading) {
        it.typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD)
        androidx.core.view.ViewCompat.setAccessibilityHeading(it, true)
    }
    addView(it)
}

fun LinearLayout.action(title: Int, onClick: () -> Unit): MaterialButton = MaterialButton(context).also {
    it.setText(title)
    it.minHeight = context.dp(48)
    it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    it.setOnClickListener { onClick() }
    addView(it)
}

fun LinearLayout.input(title: Int, type: Int = android.text.InputType.TYPE_CLASS_TEXT): TextInputEditText {
    val box = TextInputLayout(context).apply { setHint(title) }
    val edit = TextInputEditText(context).apply {
        inputType = type
        minHeight = context.dp(56)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    box.addView(edit)
    addView(box)
    return edit
}

fun View.announceStatus(value: CharSequence) {
    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    if (this is TextView && text.toString() != value.toString()) text = value
}
