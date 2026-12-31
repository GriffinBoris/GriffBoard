package com.griffinboris.griffboard.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import android.view.animation.AnimationUtils
import com.griffinboris.griffboard.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/** A ribbon that swells with speech, flattens in pauses, and carries a moving pulse while Whisper works. */
@SuppressLint("ViewConstructor") // Created by the dictation overlay, never inflated from XML.
class VoiceWaveform(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbon = Path()
    private val centers = FloatArray(POINTS + 1)
    private val thicknesses = FloatArray(POINTS + 1)
    private var state = VoiceController.State.IDLE
    private var voiceLevel = 0f
    private var level = 0f
    private var flow = 0.0
    private var pulse = 0.0
    private var lastFrame = 0L
    private val animation = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { advance(); invalidate() }
    }

    fun show(value: VoiceController.State) {
        if (state == value) return
        state = value
        voiceLevel = 0f
        if (value == VoiceController.State.IDLE || value == VoiceController.State.RECORDING) level = 0f
        if (value == VoiceController.State.IDLE) animation.cancel() else startAnimation()
        invalidate()
    }

    fun addSamples(envelope: FloatArray) {
        // Lift quiet speech without flattening the difference between normal and loud speech.
        voiceLevel = tanh(envelope.maxOf(::abs) * 7f)
        // With system animations off, the ribbon steps to each new level instead of easing to it.
        if (!animation.isRunning) level = voiceLevel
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
        val target = if (state == VoiceController.State.RECORDING) voiceLevel else WORKING_LEVEL
        val speed = if (target > level) 14f else 7f
        level += (target - level) * (seconds * speed).coerceAtMost(1f)
        flow += seconds * (0.8 + level * 2.2)
        pulse = (pulse + seconds * 0.55) % 1.0
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        // The capsule has no useful room for a ribbon at the very start and end of its animation.
        if (width < 6 * density) return
        for (layer in LAYER_ALPHA.indices) {
            paint.alpha = LAYER_ALPHA[layer]
            shapeLayer(layer, density)
            canvas.drawPath(ribbon, paint)
        }
    }

    private fun shapeLayer(layer: Int, density: Float) {
        val front = layer == LAYER_ALPHA.lastIndex
        val working = state != VoiceController.State.RECORDING
        for (point in 0..POINTS) {
            val across = point.toDouble() / POINTS
            val taper = sin(PI * across).coerceAtLeast(0.0).pow(0.8)
            val swell = if (working) {
                val distance = (across - pulse + layer * 0.07 + 1.0) % 1.0 - 0.5
                0.45 + 0.55 * exp(-distance * distance / 0.03)
            } else 0.7 + 0.3 * sin(across * 6 - flow * 2 + layer)
            val reach = height * level * swell * taper
            val wave = sin(across * (6.4 + layer * 1.6) - flow * (2 + layer * 0.5) + layer * 2.1)
            centers[point] = (height / 2f + wave * reach * 0.34).toFloat()
            thicknesses[point] = if (front) (1.3 * density * taper + 0.3 * density).toFloat()
                else (0.9 * density * taper + reach * 0.13 + 0.3 * density).toFloat()
        }
        ribbon.rewind()
        ribbon.moveTo(0f, centers[0] - thicknesses[0])
        for (point in 1..POINTS) ribbon.lineTo(width * point / POINTS.toFloat(), centers[point] - thicknesses[point])
        for (point in POINTS downTo 0) ribbon.lineTo(width * point / POINTS.toFloat(), centers[point] + thicknesses[point])
        ribbon.close()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateGradient()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateGradient()
    }

    private fun updateGradient() {
        if (width == 0) return
        paint.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, intArrayOf(
            context.getColor(R.color.waveform_start),
            context.getColor(R.color.waveform_middle),
            context.getColor(R.color.waveform_end),
        ), null, Shader.TileMode.CLAMP)
        invalidate()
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
        const val POINTS = 48
        const val WORKING_LEVEL = 0.8f
        val LAYER_ALPHA = intArrayOf(61, 102, 242)
    }
}
