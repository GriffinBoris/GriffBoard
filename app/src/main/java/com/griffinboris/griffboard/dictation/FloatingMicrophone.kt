package com.griffinboris.griffboard.dictation

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.view.isVisible
import com.griffinboris.griffboard.R
import com.griffinboris.griffboard.settings.dp
import com.griffinboris.griffboard.voice.RecordingProgress
import com.griffinboris.griffboard.voice.VoiceController
import com.griffinboris.griffboard.voice.VoiceWaveform
import kotlin.math.abs

@SuppressLint("ViewConstructor", "SetTextI18n", "RtlHardcoded")
class FloatingMicrophone(
    context: Context,
    private val windows: WindowManager,
    private val position: WindowManager.LayoutParams,
    start: () -> Unit,
    finish: () -> Unit,
    cancel: () -> Unit,
    keyboardHidden: () -> Unit,
) : FrameLayout(context) {
    private val size = context.dp(SIZE_DP)
    private val keyboardGap = context.dp(KEYBOARD_GAP_DP)
    private val mic = button(R.drawable.ic_microphone, "Start dictation. Drag up or down to move.", start)
    private val dismiss = button(R.drawable.ic_cancel, "Cancel dictation", cancel)
    private val done = button(R.drawable.ic_done, "Done. Insert dictation", finish)
    private val timer = TextView(context).apply {
        textSize = 15f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fontFeatureSettings = "tnum"
        text = "0:00"
    }
    private val waveform = VoiceWaveform(context).apply {
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val controls = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        addView(dismiss, size, size)
        addView(timer)
        addView(waveform, LinearLayout.LayoutParams(0, context.dp(40), 1f))
        addView(done, size, size)
        visibility = GONE
    }
    private val preferences = context.getSharedPreferences("bubblePosition", Context.MODE_PRIVATE)
    private var bottom = preferences.getInt("bottom", keyboardGap)
    var keyboardVisible = false
        private set

    init {
        addView(mic, -1, -1)
        addView(controls, -1, -1)
        applyColors()
        elevation = context.dp(6).toFloat()
        // Keep the window attached for IME insets, but pass every touch through while hidden.
        alpha = 0f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        position.flags = position.flags or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        position.gravity = Gravity.RIGHT or Gravity.BOTTOM
        position.fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.ime()
        setOnApplyWindowInsetsListener { _, insets ->
            val visible = insets.isVisible(WindowInsets.Type.ime())
            if (visible != keyboardVisible) {
                keyboardVisible = visible
                alpha = if (visible) 1f else 0f
                importantForAccessibility = if (visible) IMPORTANT_FOR_ACCESSIBILITY_AUTO else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                position.flags = if (visible) position.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                    else position.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                if (!visible) keyboardHidden()
                place()
            }
            insets
        }
        enableDrag()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyColors()
        place()
    }

    private fun applyColors() {
        val ink = context.getColor(R.color.dictation_ink)
        background = GradientDrawable().apply {
            cornerRadius = size / 2f
            setColor(context.getColor(R.color.dictation_surface))
            setStroke(context.dp(1), context.getColor(R.color.dictation_outline))
        }
        fun actionBackground(inset: Int): RippleDrawable {
            val fill = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                context.getColor(R.color.dictation_action_start), context.getColor(R.color.dictation_action_end)
            )).apply { shape = GradientDrawable.OVAL }
            return RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), InsetDrawable(fill, context.dp(inset)), null)
        }
        mic.background = actionBackground(3)
        done.background = actionBackground(6)
        val cancelFill = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.getColor(R.color.dictation_cancel))
        }
        dismiss.background = RippleDrawable(ColorStateList.valueOf(0x304777EB),
            InsetDrawable(cancelFill, context.dp(9)), null)
        dismiss.setColorFilter(ink)
        timer.setTextColor(ink)
    }

    private fun button(icon: Int, label: String, action: () -> Unit) = ImageButton(context).apply {
        contentDescription = label
        setImageResource(icon)
        setPadding(0, 0, 0, 0)
        setOnClickListener { action() }
    }

    private fun place() {
        val metrics = windows.currentWindowMetrics
        val insets = metrics.windowInsets.getInsets(position.fitInsetsTypes)
        val width = metrics.bounds.width() - insets.left - insets.right
        val height = metrics.bounds.height() - insets.top - insets.bottom
        val compact = mic.isVisible
        position.width = if (compact) size else minOf(context.dp(292), width)
        position.x = if (compact) context.dp(16).coerceAtMost((width - size).coerceAtLeast(0))
            else (width - position.width) / 2
        position.y = bottom.coerceAtLeast(keyboardGap).coerceAtMost((height - size).coerceAtLeast(0))
        windows.updateViewLayout(this, position)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun enableDrag() {
        var startX = 0f
        var startY = 0f
        var originY = 0
        var moved = false
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        mic.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    originY = position.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = startX - event.rawX
                    val dy = startY - event.rawY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        bottom = originY + dy.toInt()
                        place()
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) {
                    bottom = position.y
                    preferences.edit { putInt("bottom", bottom) }
                } else view.performClick()
                MotionEvent.ACTION_CANCEL -> {
                    bottom = originY
                    place()
                }
            }
            true
        }
    }

    fun state(state: VoiceController.State) {
        val recording = state == VoiceController.State.RECORDING
        val idle = state == VoiceController.State.IDLE
        mic.visibility = if (idle) VISIBLE else GONE
        controls.visibility = if (idle) GONE else VISIBLE
        done.isVisible = recording
        timer.isVisible = recording
        dismiss.isEnabled = state != VoiceController.State.CANCELLING
        val busy = !idle && !recording
        waveform.layoutParams = (waveform.layoutParams as LinearLayout.LayoutParams).apply {
            marginStart = context.dp(if (busy) 4 else 12)
            marginEnd = context.dp(if (busy) 22 else 6)
        }
        if (recording) waveform.clear()
        waveform.setTranscribing(busy)
        waveform.contentDescription = when (state) {
            VoiceController.State.TRANSCRIBING -> "Transcribing dictation"
            VoiceController.State.CANCELLING -> "Cancelling dictation"
            else -> null
        }
        timer.text = "0:00"
        place()
    }

    fun progress(value: RecordingProgress) {
        timer.text = "${value.seconds / 60}:${(value.seconds % 60).toString().padStart(2, '0')}"
        waveform.addSamples(value.waveform)
    }

    companion object {
        const val SIZE_DP = 56
        // Apps can draw a 48 dp toolbar above the keyboard, outside the IME insets.
        const val KEYBOARD_GAP_DP = 48 + 8
    }
}
