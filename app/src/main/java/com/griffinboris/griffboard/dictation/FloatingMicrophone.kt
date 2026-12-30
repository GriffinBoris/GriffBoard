package com.griffinboris.griffboard.dictation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
    private val mic = button(R.drawable.ic_microphone, "Start dictation. Drag to move.", start)
    private val done = button(R.drawable.ic_done, "Done. Insert dictation", finish)
    private val timer = TextView(context).apply { textSize = 15f; setTextColor(Color.WHITE); text = "0:00" }
    private val waveform = VoiceWaveform(context, 0xFF98E5D7.toInt())
    private val controls = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        addView(button(R.drawable.ic_cancel, "Cancel dictation", cancel), size, size)
        addView(timer)
        addView(waveform, LinearLayout.LayoutParams(0, context.dp(34), 1f).apply {
            marginStart = context.dp(12)
            marginEnd = context.dp(8)
        })
        addView(done, size, size)
        visibility = GONE
    }
    private val preferences = context.getSharedPreferences("bubblePosition", Context.MODE_PRIVATE)
    private var right = preferences.getInt("right", context.dp(16))
    private var bottom = preferences.getInt("bottom", keyboardGap)
    var keyboardVisible = false
        private set

    init {
        background = GradientDrawable().apply {
            cornerRadius = size / 2f
            setColor(0xFF18233D.toInt())
            setStroke(context.dp(1), 0xFF6986B8.toInt())
        }
        addView(mic, -1, -1)
        addView(controls, -1, -1)
        done.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFF356AE6.toInt())
        }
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

    private fun button(icon: Int, label: String, action: () -> Unit) = ImageButton(context).apply {
        contentDescription = label
        setImageResource(icon)
        setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { action() }
    }

    private fun place() {
        val metrics = windows.currentWindowMetrics
        val insets = metrics.windowInsets.getInsets(position.fitInsetsTypes)
        val width = metrics.bounds.width() - insets.left - insets.right
        val height = metrics.bounds.height() - insets.top - insets.bottom
        val compact = mic.isVisible
        position.width = if (compact) size else minOf(context.dp(276), width)
        position.x = if (compact) right.coerceIn(0, (width - size).coerceAtLeast(0)) else (width - position.width) / 2
        position.y = bottom.coerceAtLeast(keyboardGap).coerceAtMost((height - size).coerceAtLeast(0))
        windows.updateViewLayout(this, position)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun enableDrag() {
        var startX = 0f
        var startY = 0f
        var originX = 0
        var originY = 0
        var moved = false
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        mic.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    originX = position.x
                    originY = position.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = startX - event.rawX
                    val dy = startY - event.rawY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        right = originX + dx.toInt()
                        bottom = originY + dy.toInt()
                        place()
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) {
                    preferences.edit { putInt("right", position.x); putInt("bottom", position.y) }
                } else view.performClick()
            }
            true
        }
    }

    fun state(state: VoiceController.State) {
        val recording = state == VoiceController.State.RECORDING
        val idle = state == VoiceController.State.IDLE
        mic.visibility = if (idle) VISIBLE else GONE
        controls.visibility = if (idle) GONE else VISIBLE
        done.visibility = if (recording) VISIBLE else GONE
        if (recording) waveform.clear()
        waveform.setTranscribing(state == VoiceController.State.TRANSCRIBING)
        timer.text = when (state) {
            VoiceController.State.TRANSCRIBING -> "Transcribing…"
            VoiceController.State.CANCELLING -> "Cancelling…"
            else -> "0:00"
        }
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
