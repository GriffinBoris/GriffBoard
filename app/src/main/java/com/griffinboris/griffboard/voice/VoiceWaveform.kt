package com.griffinboris.griffboard.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.animation.AnimationUtils

/**
 * Draws what the speaker has said so far as ribbons in front of a dark galaxy. The newest words come in at the right, and
 * older ones leave at the left. When recording stops, the whole message moves into view and lights up as
 * Whisper writes it.
 */
@SuppressLint("ViewConstructor") // Created by the dictation overlay, never inflated from XML.
class VoiceWaveform(context: Context) : View(context) {
    private val shader = cloudShader(RIBBON_SHADER)
    private val paint = Paint().apply { shader = this@VoiceWaveform.shader }
    private val trail = VoiceTrail()
    private val pixels = IntArray(3 * COLUMNS)
    private var state = VoiceController.State.IDLE
    private var time = 0f
    private var pulse = 0f
    private var lastFrame = 0L
    /** The latest moment that the ribbons show. It runs smoothly between microphone reads. */
    private var now = 0f
    private var voice = 0f
    /** How much the voice speeds up the picture. It follows [voice] slowly, so single syllables do not jerk the waves. */
    private var haste = 0f
    /** 0 shows the latest words and 1 the whole message. */
    private var zoom = 0f
    private var written = 0f
    private var writtenGoal = 0f
    /** Pixels at the right that the ribbons leave free for controls. The galaxy still fills them. */
    var tail = 0f
    /** Room for a button at the left end, and for one at the right end, from 0 to 1. */
    var leftButton = 0f
    var rightButton = 0f
    private val animation = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { advance(); invalidate() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        invalidate()
    }

    fun show(value: VoiceController.State) {
        if (state == value) return
        state = value
        if (value == VoiceController.State.IDLE || value == VoiceController.State.RECORDING) {
            trail.clear()
            now = 0f
            voice = 0f
            haste = 0f
            zoom = 0f
            written = 0f
            writtenGoal = 0f
        }
        if (value == VoiceController.State.IDLE) animation.cancel() else startAnimation()
        if (!animation.isRunning && value == VoiceController.State.TRANSCRIBING) zoom = 1f
        invalidate()
    }

    fun follow(progress: RecordingProgress) {
        trail.add(progress.levels, progress.hertz)
        // With system animations off, the picture steps to each new reading instead of gliding.
        if (!animation.isRunning) {
            now = trail.seconds
            voice = loudness()
        }
        invalidate()
    }

    fun follow(progress: WritingProgress) = light(trail.written(progress))

    /** Lights up the whole message because its text is complete. */
    fun finish() = light(trail.seconds)

    private fun light(moment: Float) {
        writtenGoal = maxOf(writtenGoal, moment)
        if (!animation.isRunning) written = writtenGoal
        invalidate()
    }

    private fun startAnimation() {
        // With system animations off, an animation still counts as running for one frame. Never start it, so the picture steps.
        if (!isAttachedToWindow || animation.isRunning || !ValueAnimator.areAnimatorsEnabled()) return
        lastFrame = AnimationUtils.currentAnimationTimeMillis()
        animation.start()
    }

    private fun advance() {
        val clock = AnimationUtils.currentAnimationTimeMillis()
        val seconds = (clock - lastFrame).coerceAtMost(50) / 1000f
        lastFrame = clock
        pulse = (pulse + seconds * 0.55f) % 1f
        if (state == VoiceController.State.RECORDING) {
            now += seconds
            now += (trail.seconds - now) * (seconds * 5).coerceAtMost(1f)
            val loudness = loudness()
            voice += (loudness - voice) * (seconds * if (loudness > voice) 32f else 12f).coerceAtMost(1f)
        } else {
            zoom = (zoom + seconds / ZOOM_SECONDS).coerceAtMost(1f)
            voice += (WORKING_VOICE - voice) * (seconds * 6).coerceAtMost(1f)
            written += (writtenGoal - written) * (seconds * 7).coerceAtMost(1f)
        }
        haste += ((if (state == VoiceController.State.RECORDING) voice else 0f) - haste) * (seconds * 5).coerceAtMost(1f)
        time += seconds * (1 + VOICE_HASTE * haste)
    }

    /** How loud the voice is at the moment, all bands together. */
    private fun loudness() = 0.45f * trail.level(0, now, NOW_REACH) + 0.35f * trail.level(1, now, NOW_REACH) + 0.2f * trail.level(2, now, NOW_REACH)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Android can draw one last software frame while it closes the window. Shaders throw there.
        if (!canvas.isHardwareAccelerated) return
        val message = trail.message()
        val whole = zoom * zoom * (3 - 2 * zoom)
        val recent = now + LEAD_SECONDS
        val from = recent - WINDOW_SECONDS + (message.start - recent + WINDOW_SECONDS) * whole
        val to = recent + (message.endInclusive - recent) * whole

        drawTrail(from, to)
        shader.setFloatUniform("size", width.toFloat(), height.toFloat())
        shader.setFloatUniform("unit", height / DESIGN_HEIGHT_DP)
        shader.setFloatUniform("dark", if (resources.configuration.isNightModeActive) 1f else 0f)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("voice", voice)
        shader.setFloatUniform("end", 1f - tail / width)
        shader.setFloatUniform("buttons", leftButton, rightButton)
        shader.setFloatUniform("working", whole)
        shader.setFloatUniform("written", ((written - from) / (to - from)).coerceIn(0f, 1f))
        shader.setFloatUniform("pulse", pulse)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    /** Hands the voice between two moments to the shader as a small picture. */
    private fun drawTrail(from: Float, to: Float) {
        // In a long message, words are narrower than the ribbons. Blend them with their neighbors.
        val word = maxOf(0.24f, 0.03f * (to - from))
        val phrase = 0.14f * (to - from)
        for (column in 0 until COLUMNS) {
            val moment = (from + (to - from) * column / (COLUMNS - 1)).coerceAtMost(now)
            fun levels(reach: Float, gain: Float): Int {
                fun level(band: Int) = (trail.level(band, moment, reach) * gain).coerceAtMost(1f)
                return Color.rgb(level(0), level(1), level(2))
            }
            pixels[column] = levels(word, 1.12f)
            pixels[COLUMNS + column] = Color.rgb(trail.pitch(moment, 1.8f * word), 0f, 0f)
            pixels[2 * COLUMNS + column] = levels(phrase, 1.25f)
        }
        val picture = Bitmap.createBitmap(pixels, COLUMNS, 3, Bitmap.Config.ARGB_8888)
        shader.setInputBuffer("trail", BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (state != VoiceController.State.IDLE) startAnimation()
    }

    override fun onDetachedFromWindow() {
        animation.cancel()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val DESIGN_HEIGHT_DP = 56f
        const val COLUMNS = 256
        /** Speech that fits between the buttons while recording. */
        const val WINDOW_SECONDS = 3.6f
        /** The ribbons narrow at their right end. New words come in just before that, where they show at once. */
        const val LEAD_SECONDS = 0.43f
        const val ZOOM_SECONDS = 0.7f
        const val NOW_REACH = 0.06f
        const val WORKING_VOICE = 0.4f
        const val VOICE_HASTE = 2.2f
    }
}
