package com.griffinboris.griffboard.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import com.griffinboris.griffboard.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.tanh

@SuppressLint("ViewConstructor") // Created by the dictation overlay, never inflated from XML.
class VoiceWaveform(context: Context) : View(context) {
    private val samples = FloatArray(512)
    private val barPeaks = FloatArray(512)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private var transcribing = false
    private var phase = 0f
    private val animation = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1250
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedFraction; invalidate() }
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

    fun setTranscribing(value: Boolean) {
        if (transcribing == value) return
        transcribing = value
        phase = 0f
        if (value && isAttachedToWindow) animation.start() else animation.cancel()
        invalidate()
    }

    fun addSamples(envelope: FloatArray) {
        val count = minOf(envelope.size, samples.size)
        samples.copyInto(samples, 0, count)
        envelope.copyInto(samples, samples.size - count, envelope.size - count)
        invalidate()
    }

    fun clear() { samples.fill(0f); invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val bucketCount = samples.size / 2
        val barCount = (width / (6f * density)).toInt().coerceIn(1, bucketCount)
        val step = width.toFloat() / barCount
        paint.strokeWidth = minOf(3f * density, step / 2f)
        val center = height / 2f
        val amplitude = (center - paint.strokeWidth / 2f).coerceAtLeast(0f)
        for (index in 0 until barCount) {
            val start = index * bucketCount / barCount
            val end = (index + 1) * bucketCount / barCount
            var low = samples[start * 2]
            var high = samples[start * 2 + 1]
            for (bucket in start + 1 until end) {
                low = minOf(low, samples[bucket * 2])
                high = maxOf(high, samples[bucket * 2 + 1])
            }
            barPeaks[index * 2] = low
            barPeaks[index * 2 + 1] = high
        }
        for (index in 0 until barCount) {
            val previous = maxOf(0, index - 1) * 2
            val next = minOf(barCount - 1, index + 1) * 2
            val low = barPeaks[previous] * 0.2f + barPeaks[index * 2] * 0.6f + barPeaks[next] * 0.2f
            val high = barPeaks[previous + 1] * 0.2f + barPeaks[index * 2 + 1] * 0.6f + barPeaks[next + 1] * 0.2f
            val x = (index + 0.5f) * step
            // Lift quiet speech without flattening loud peaks. The sweep also moves through pauses.
            var top = tanh(high * 5f)
            var bottom = tanh(low * 5f)
            if (transcribing) {
                val pulse = 0.5f + 0.5f * cos(2 * PI * (1.6f * x / width - phase)).toFloat()
                val scale = 0.42f + 0.58f * pulse
                val lift = 0.06f + 0.28f * pulse * pulse
                top = maxOf(top * scale, lift)
                bottom = minOf(bottom * scale, -lift)
                paint.alpha = (100 + 155 * pulse).toInt()
            } else paint.alpha = 255
            canvas.drawLine(x, center - top * amplitude, x, center - bottom * amplitude, paint)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (transcribing) animation.start()
    }

    override fun onDetachedFromWindow() {
        animation.cancel()
        super.onDetachedFromWindow()
    }
}
