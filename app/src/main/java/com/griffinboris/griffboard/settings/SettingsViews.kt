package com.griffinboris.griffboard.settings

import android.content.Context
import android.app.Activity
import android.graphics.Rect
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.graphics.Typeface
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.griffinboris.griffboard.dictation.FloatingMicrophone

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

class SettingsViews(private val context: Context) {
    fun page(activity: Activity, title: String): LinearLayout {
        val content = column().apply { setPadding(context.dp(22), context.dp(22), context.dp(22), context.dp(28)) }
        val scroll = ScrollView(context).apply { isFillViewport = true; addView(content) }
        val root = FrameLayout(context).apply { addView(scroll, FrameLayout.LayoutParams(-1, -1)) }
        activity.setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            view.post {
                view.findFocus()?.takeIf { it is android.widget.EditText }?.let { focused ->
                    val clearance = context.dp(FloatingMicrophone.SIZE_DP + FloatingMicrophone.KEYBOARD_GAP_DP + 12)
                    focused.requestRectangleOnScreen(Rect(0, 0, focused.width, focused.height + clearance), true)
                }
            }
            insets
        }
        content.addView(label(title, 30f, true).apply { isAccessibilityHeading = true })
        return content
    }
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun label(value: String, size: Float = 16f, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(0, context.dp(4), 0, context.dp(4))
    }
    fun button(value: String, secondary: Boolean = false, action: () -> Unit) = MaterialButton(
        context, null, if (secondary) com.google.android.material.R.attr.materialButtonOutlinedStyle
        else com.google.android.material.R.attr.materialButtonStyle,
    ).apply {
        text = value
        isAllCaps = false
        minHeight = context.dp(48)
        setOnClickListener { action() }
    }
    fun card(content: View) = MaterialCardView(context).apply {
        radius = context.dp(20).toFloat()
        cardElevation = 0f
        strokeWidth = context.dp(1)
        setContentPadding(context.dp(18), context.dp(12), context.dp(18), context.dp(12))
        addView(content)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = context.dp(12) }
    }
    fun section(title: String) = label(title, 21f, true).apply {
        setPadding(0, context.dp(22), 0, context.dp(12))
        isAccessibilityHeading = true
    }
}
