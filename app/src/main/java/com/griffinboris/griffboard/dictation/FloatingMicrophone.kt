package com.griffinboris.griffboard.dictation

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Animatable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.view.isInvisible
import androidx.core.view.updateLayoutParams
import com.griffinboris.griffboard.R
import com.griffinboris.griffboard.settings.dp
import com.griffinboris.griffboard.voice.RecordingProgress
import com.griffinboris.griffboard.voice.VoiceController
import com.griffinboris.griffboard.voice.VoiceWaveform
import com.griffinboris.griffboard.voice.WritingProgress
import kotlin.math.abs
import kotlin.math.ceil

/** One capsule, anchored on the right, that stretches from the microphone into the dictation controls. */
@SuppressLint("ViewConstructor", "SetTextI18n", "RtlHardcoded")
class FloatingMicrophone(
    context: Context,
    private val windows: WindowManager,
    private val position: WindowManager.LayoutParams,
    private val start: () -> Unit,
    private val finish: () -> Unit,
    cancel: () -> Unit,
    keyboardChanged: (visible: Boolean) -> Unit,
) : FrameLayout(context) {
    /** Capsule width, space reserved right of the ribbons, action button scale, and control opacities. */
    private class Shape(val width: Float, val tail: Float, val action: Float, val controls: Float, val timer: Float) {
        fun towards(target: Shape, fraction: Float) = Shape(
            // The closing spring must not squeeze the capsule narrower than its button.
            (width + (target.width - width) * fraction).coerceAtLeast(minOf(width, target.width)),
            tail + (target.tail - tail) * fraction,
            action + (target.action - action) * fraction,
            controls + (target.controls - controls) * fraction,
            timer + (target.timer - timer) * fraction,
        )
    }

    private val size = context.dp(SIZE_DP)
    private val margin = context.dp(16)
    private val keyboardGap = context.dp(KEYBOARD_GAP_DP)
    private val action = ImageButton(context).apply {
        setPadding(0, 0, 0, 0)
        setOnClickListener { act() }
    }
    private val dismiss = ImageButton(context).apply {
        contentDescription = "Cancel dictation"
        setImageResource(R.drawable.ic_cancel)
        setPadding(0, 0, 0, 0)
        setOnClickListener { cancel() }
    }
    private val timer = TextView(context).apply {
        textSize = 14f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fontFeatureSettings = "tnum"
        text = "0:00"
        setTextColor(context.getColor(R.color.dictation_timer))
        // Bright clouds drift behind the digits.
        setShadowLayer(context.dp(4).toFloat(), 0f, 0f, context.getColor(R.color.dictation_timer_shadow))
    }
    private val waveform = VoiceWaveform(context).apply {
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        leftButton = 1f
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
    }
    private var draggedGap: Int? = null
    private var textBox: IntRange? = null
    private var state = VoiceController.State.IDLE
    private var icon = 0
    private var inserted = false
    private var shape = shapeFor(state)
    private var windowWidth = size
    private var morph: ValueAnimator? = null
    private val showMicrophone = Runnable { showIcon(R.drawable.ic_microphone) }
    var keyboardVisible = false
        private set

    init {
        setWillNotDraw(false)
        val right = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        addView(waveform, LayoutParams(size, size, right))
        addView(timer, LayoutParams(-2, -2, right).apply { rightMargin = size + context.dp(TIMER_GAP_DP) })
        addView(dismiss, LayoutParams(size, size, right))
        addView(action, LayoutParams(size, size, right))
        applyColors()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect((width - shape.width).toInt(), 0, width, height, height / 2f)
        }
        clipToOutline = true
        elevation = context.dp(6).toFloat()
        describe()
        showIcon(R.drawable.ic_microphone)
        show(shape)
        settle()
        // Keep the window attached for IME insets, but pass every touch through while hidden.
        alpha = 0f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        position.flags = position.flags or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        position.gravity = Gravity.RIGHT or Gravity.BOTTOM
        position.fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.ime()
        // Android slides resized windows from their old left edge, which pulls the capsule off its right anchor.
        // Android 13 has no public switch for that slide.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) position.setCanPlayMoveAnimation(false)
        setOnApplyWindowInsetsListener { _, insets ->
            val visible = insets.isVisible(WindowInsets.Type.ime())
            if (visible != keyboardVisible) {
                keyboardVisible = visible
                alpha = if (visible) 1f else 0f
                importantForAccessibility = if (visible) IMPORTANT_FOR_ACCESSIBILITY_AUTO else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                position.flags = if (visible) position.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                    else position.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                // A drag lasts only while this keyboard is open. The next one may differ in height or belong to another app.
                if (visible) draggedGap = null
                keyboardChanged(visible)
                place()
            }
            insets
        }
        enableDrag()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyColors()
        morphTo(shapeFor(state))
    }

    private fun applyColors() {
        fill.color = context.getColor(R.color.dictation_surface)
        outline.color = context.getColor(R.color.dictation_outline)
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.getColor(R.color.dictation_action))
        }
        val onAction = context.getColor(R.color.dictation_on_action)
        action.background = RippleDrawable(ColorStateList.valueOf(onAction and 0x40FFFFFF),
            InsetDrawable(circle, context.dp(5)), null)
        action.setColorFilter(onAction)
        val ink = context.getColor(R.color.dictation_ink)
        dismiss.background = RippleDrawable(ColorStateList.valueOf(ink and 0x40FFFFFF), null, null)
        dismiss.setColorFilter(ink)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRoundRect(width - shape.width, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, fill)
    }

    override fun onDrawForeground(canvas: Canvas) {
        super.onDrawForeground(canvas)
        val inset = outline.strokeWidth / 2
        val radius = height / 2f - inset
        canvas.drawRoundRect(width - shape.width + inset, inset, width - inset, height - inset, radius, radius, outline)
    }

    private fun shapeFor(state: VoiceController.State): Shape {
        val available = windows.currentWindowMetrics.bounds.width() - 2 * margin
        return when (state) {
            VoiceController.State.IDLE -> Shape(size.toFloat(), context.dp(RIBBON_END_DP).toFloat(), 1f, 0f, 0f)
            VoiceController.State.RECORDING -> Shape(minOf(context.dp(280), available).toFloat(),
                size + context.dp(TIMER_GAP_DP) + ceil(timer.paint.measureText(timer.text.toString())), 1f, 1f, 1f)
            else -> Shape(minOf(context.dp(204), available).toFloat(), context.dp(RIBBON_END_DP).toFloat(), 0f, 1f, 0f)
        }
    }

    private fun morphTo(target: Shape) {
        stopMorph()
        val from = shape
        listOf(waveform, dismiss).forEach { it.isInvisible = from.controls == 0f && target.controls == 0f }
        timer.isInvisible = from.timer == 0f && target.timer == 0f
        action.isInvisible = from.action == 0f && target.action == 0f
        // Resize the window once, with room for the overshoot, and move only the capsule inside it.
        windowWidth = maxOf(from.width, target.width).toInt() + context.dp(12)
        place()
        val animation = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380
            interpolator = OvershootInterpolator(1f)
            addUpdateListener { show(from.towards(target, it.animatedValue as Float)) }
            doOnEnd { if (morph === it) { settle(); place() } }
        }
        morph = animation
        animation.start()
    }

    private fun stopMorph() {
        val running = morph
        morph = null
        running?.cancel()
    }

    private fun show(value: Shape) {
        shape = value
        waveform.updateLayoutParams { width = ceil(value.width).toInt() }
        waveform.tail = value.tail
        waveform.rightButton = value.action.coerceIn(0f, 1f)
        // The galaxy fills the capsule, so it must arrive first. Otherwise a blank capsule flashes by.
        waveform.alpha = (value.controls * 4).coerceIn(0f, 1f)
        // Controls appear only once the capsule is wide enough to hold them side by side.
        fun fade(amount: Float) = ((amount - 0.6f) / 0.4f).coerceIn(0f, 1f)
        dismiss.alpha = fade(value.controls)
        dismiss.translationX = size - value.width
        timer.alpha = fade(value.timer)
        action.scaleX = value.action.coerceAtLeast(0f)
        action.scaleY = action.scaleX
        invalidateOutline()
        invalidate()
    }

    private fun settle() {
        morph = null
        windowWidth = shape.width.toInt()
        waveform.isInvisible = shape.controls == 0f
        dismiss.isInvisible = shape.controls == 0f
        timer.isInvisible = shape.timer == 0f
        action.isInvisible = shape.action == 0f
        if (state == VoiceController.State.IDLE) waveform.show(state)
    }

    private fun showIcon(resource: Int) {
        if (icon == resource) return
        icon = resource
        action.setImageResource(resource)
        val drawing = action.drawable as? Animatable
        if (drawing != null) drawing.start() else ObjectAnimator.ofInt(action, "imageAlpha", 0, 255).setDuration(180).start()
    }

    private fun place() {
        val metrics = windows.currentWindowMetrics
        val insets = metrics.windowInsets.getInsets(position.fitInsetsTypes)
        val width = metrics.bounds.width() - insets.left - insets.right
        val height = metrics.bounds.height() - insets.top - insets.bottom
        position.width = minOf(windowWidth, width)
        position.x = margin.coerceAtMost(width - position.width)
        val gap = draggedGap ?: microphoneGap(textBox, insets.top..insets.top + height, size, keyboardGap, margin)
        position.y = gap.coerceAtLeast(keyboardGap).coerceAtMost((height - size).coerceAtLeast(0))
        windows.updateViewLayout(this, position)
    }

    private fun act() {
        if (state == VoiceController.State.IDLE) {
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            start()
        } else if (state == VoiceController.State.RECORDING) {
            performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            finish()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun enableDrag() {
        var startX = 0f
        var startY = 0f
        var originY = 0
        var moved = false
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        action.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    originY = position.y
                    moved = false
                    view.isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = startX - event.rawX
                    val dy = startY - event.rawY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved && state == VoiceController.State.IDLE) {
                        draggedGap = originY + dy.toInt()
                        place()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    if (!moved) view.performClick()
                    else if (state == VoiceController.State.IDLE) draggedGap = position.y
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    draggedGap = originY
                    place()
                }
            }
            true
        }
    }

    private fun describe() {
        action.isEnabled = state == VoiceController.State.IDLE || state == VoiceController.State.RECORDING
        action.contentDescription = when (state) {
            VoiceController.State.IDLE -> "Start dictation. Drag up or down to move."
            VoiceController.State.RECORDING -> "Done. Insert dictation"
            else -> null
        }
        dismiss.isEnabled = state == VoiceController.State.RECORDING || state == VoiceController.State.TRANSCRIBING
        waveform.contentDescription = when (state) {
            VoiceController.State.TRANSCRIBING -> "Transcribing dictation"
            VoiceController.State.CANCELLING -> "Cancelling dictation"
            else -> null
        }
    }

    /** Keep clear of the text box, given as its top and bottom on screen. The capsule stays put while dictating. */
    fun avoid(textBox: IntRange) {
        if (state != VoiceController.State.IDLE || textBox == this.textBox) return
        this.textBox = textBox
        place()
    }

    /** Close the next transition to idle with a checkmark because the text reached its field. */
    fun inserted() {
        inserted = true
        waveform.finish()
    }

    fun state(value: VoiceController.State) {
        state = value
        removeCallbacks(showMicrophone)
        if (value == VoiceController.State.RECORDING) {
            timer.text = "0:00"
            inserted = false
        }
        // Keep the ribbon moving until the capsule has closed around it.
        if (value != VoiceController.State.IDLE) waveform.show(value)
        describe()
        if (value != VoiceController.State.IDLE) showIcon(R.drawable.ic_done)
        else if (inserted) {
            // The text landed: the button returns with a new checkmark.
            icon = 0
            showIcon(R.drawable.ic_done)
            postDelayed(showMicrophone, 1100)
        }
        else showIcon(R.drawable.ic_microphone)
        morphTo(shapeFor(value))
    }

    fun progress(value: RecordingProgress) {
        val text = "${value.seconds / 60}:${(value.seconds % 60).toString().padStart(2, '0')}"
        if (timer.text.toString() != text) {
            val widened = text.length != timer.text.length
            timer.text = text
            if (widened) morphTo(shapeFor(state))
        }
        waveform.follow(value)
    }

    fun progress(value: WritingProgress) = waveform.follow(value)

    override fun onDetachedFromWindow() {
        stopMorph()
        removeCallbacks(showMicrophone)
        super.onDetachedFromWindow()
    }

    companion object {
        const val SIZE_DP = 56
        // Apps can draw a 48 dp toolbar above the keyboard, outside the IME insets.
        const val KEYBOARD_GAP_DP = 48 + 8
        private const val RIBBON_END_DP = 10
        private const val TIMER_GAP_DP = 14
    }
}
