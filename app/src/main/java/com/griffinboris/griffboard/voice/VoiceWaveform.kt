package com.griffinboris.griffboard.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.animation.AnimationUtils
import com.griffinboris.griffboard.R

/**
 * One ribbon per voice band and one for the whole voice, over a drifting sky that is opaque in both themes.
 * Each ribbon swells with its own part of speech; a shared pulse runs while Whisper works.
 */
@SuppressLint("ViewConstructor") // Created by the dictation overlay, never inflated from XML.
class VoiceWaveform(context: Context) : View(context) {
    private val shader = cloudShader(RIBBON_SHADER)
    private val paint = Paint().apply { shader = this@VoiceWaveform.shader }
    private var state = VoiceController.State.IDLE
    private val voice = FloatArray(VoiceBands.COUNT)
    private val levels = FloatArray(VoiceBands.COUNT)
    private val flows = FloatArray(VoiceBands.COUNT)
    private var time = 0f
    private var pulse = 0f
    private var lastFrame = 0L
    /** Pixels at the right that the ribbons leave free for controls. The sky still fills them. */
    var tail = 0f
    /** Receives the seconds on the animation clock, once per frame. */
    var onFrame: (Float) -> Unit = {}
    private val animation = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { advance(); invalidate() }
    }

    init { applyColors() }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyColors()
        invalidate()
    }

    private fun applyColors() {
        COLORS.forEach { (uniform, resource) ->
            val color = context.getColor(resource)
            shader.setFloatUniform(uniform, Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
        }
        shader.setFloatUniform("dark", if (resources.configuration.isNightModeActive) 1f else 0f)
    }

    fun show(value: VoiceController.State) {
        if (state == value) return
        state = value
        voice.fill(0f)
        if (value == VoiceController.State.IDLE || value == VoiceController.State.RECORDING) levels.fill(0f)
        if (value == VoiceController.State.IDLE) animation.cancel() else startAnimation()
        invalidate()
    }

    fun follow(bands: FloatArray) {
        bands.copyInto(voice)
        // With system animations off, the ribbons step to each new level instead of easing to it.
        if (!animation.isRunning) voice.copyInto(levels)
        invalidate()
    }

    private fun startAnimation() {
        if (!isAttachedToWindow || animation.isRunning) return
        lastFrame = AnimationUtils.currentAnimationTimeMillis()
        animation.start()
    }

    private fun advance() {
        val now = AnimationUtils.currentAnimationTimeMillis()
        val seconds = (now - lastFrame).coerceAtMost(50) / 1000f
        lastFrame = now
        for (band in levels.indices) {
            val target = if (state == VoiceController.State.RECORDING) voice[band] else WORKING_LEVEL
            val speed = if (target > levels[band]) 32f else 12f
            levels[band] += (target - levels[band]) * (seconds * speed).coerceAtMost(1f)
            flows[band] += seconds * SPEEDS[band] * (0.4f + levels[band])
        }
        pulse = (pulse + seconds * 0.55f) % 1f
        time += seconds
        onFrame(time)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Android can draw one last software frame while it closes the window. Shaders throw there.
        if (!canvas.isHardwareAccelerated) return
        shader.setFloatUniform("size", width.toFloat(), height.toFloat())
        shader.setFloatUniform("unit", height / DESIGN_HEIGHT_DP)
        shader.setFloatUniform("end", 1f - tail / width)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("pulse", if (state == VoiceController.State.RECORDING) -1f else pulse)
        shader.setFloatUniform("levels", levels)
        shader.setFloatUniform("flows", flows)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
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
        const val WORKING_LEVEL = 0.8f
        const val DESIGN_HEIGHT_DP = 56f
        /** Low voices make slow waves. Crisp consonants make quick ones. */
        val SPEEDS = floatArrayOf(3f, 5f, 8f)
        val COLORS = mapOf(
            "bodyFrom" to R.color.ribbon_body_from, "bodyTo" to R.color.ribbon_body_to,
            "vowelFrom" to R.color.ribbon_vowel_from, "vowelTo" to R.color.ribbon_vowel_to,
            "consonantFrom" to R.color.ribbon_consonant_from, "consonantTo" to R.color.ribbon_consonant_to,
            "wholeFrom" to R.color.ribbon_whole_from, "wholeTo" to R.color.ribbon_whole_to,
        )
    }
}
