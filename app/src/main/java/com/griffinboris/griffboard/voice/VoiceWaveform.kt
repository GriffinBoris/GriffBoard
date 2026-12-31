package com.griffinboris.griffboard.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.AnimationUtils
import com.griffinboris.griffboard.R
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** One ribbon per voice band. Each swells with its own part of speech; a shared pulse runs while Whisper works. */
@SuppressLint("ViewConstructor") // Created by the dictation overlay, never inflated from XML.
class VoiceWaveform(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbon = Path()
    private val centers = FloatArray(POINTS + 1)
    private val thicknesses = FloatArray(POINTS + 1)
    private var state = VoiceController.State.IDLE
    private val voice = FloatArray(VoiceBands.COUNT)
    private val levels = FloatArray(VoiceBands.COUNT)
    private val flows = DoubleArray(VoiceBands.COUNT)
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
            flows[band] += seconds * RIBBONS[band].speed * (0.4 + levels[band])
        }
        pulse = (pulse + seconds * 0.55) % 1.0
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        // The capsule has no useful room for a ribbon at the very start and end of its animation.
        if (width < 6 * density) return
        for (band in RIBBONS.indices) {
            paint.color = context.getColor(RIBBONS[band].color)
            paint.alpha = RIBBONS[band].alpha
            shape(band, density)
            canvas.drawPath(ribbon, paint)
        }
    }

    private fun shape(band: Int, density: Float) {
        val style = RIBBONS[band]
        val working = state != VoiceController.State.RECORDING
        for (point in 0..POINTS) {
            val across = point.toDouble() / POINTS
            val taper = sin(PI * across).coerceAtLeast(0.0).pow(0.8)
            val swell = if (working) {
                val distance = (across - pulse + band * 0.07 + 1.0) % 1.0 - 0.5
                0.45 + 0.55 * exp(-distance * distance / 0.03)
            } else 1.0
            val reach = height * levels[band] * swell * taper
            val wave = sin(across * style.waves * 2 * PI - flows[band] + band * 2.1)
            centers[point] = (height / 2f + wave * reach * style.reach).toFloat()
            thicknesses[point] = ((0.3 + 0.9 * taper) * density + reach * style.thickness).toFloat()
        }
        ribbon.rewind()
        ribbon.moveTo(0f, centers[0] - thicknesses[0])
        for (point in 1..POINTS) ribbon.lineTo(width * point / POINTS.toFloat(), centers[point] - thicknesses[point])
        for (point in POINTS downTo 0) ribbon.lineTo(width * point / POINTS.toFloat(), centers[point] + thicknesses[point])
        ribbon.close()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (state != VoiceController.State.IDLE) startAnimation()
    }

    override fun onDetachedFromWindow() {
        animation.cancel()
        super.onDetachedFromWindow()
    }

    private class Ribbon(val color: Int, val alpha: Int, val waves: Double, val speed: Double,
        val reach: Double, val thickness: Double)

    private companion object {
        const val POINTS = 64
        const val WORKING_LEVEL = 0.8f
        /** Low voices make long, slow, broad waves. Crisp consonants make short, quick, thin ones. */
        val RIBBONS = listOf(
            Ribbon(R.color.waveform_end, 115, waves = 1.1, speed = 3.0, reach = 0.33, thickness = 0.14),
            Ribbon(R.color.waveform_middle, 170, waves = 1.9, speed = 5.0, reach = 0.34, thickness = 0.07),
            Ribbon(R.color.waveform_start, 235, waves = 3.2, speed = 8.0, reach = 0.30, thickness = 0.015),
        )
    }
}
