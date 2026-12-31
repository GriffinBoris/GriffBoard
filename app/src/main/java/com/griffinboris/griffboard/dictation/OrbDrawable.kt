package com.griffinboris.griffboard.dictation

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import com.griffinboris.griffboard.voice.cloudShader

/** The raised surface of a round capsule button: a blue-white star or a golden sun. It dips while pressed. */
internal class OrbDrawable(star: Boolean, radiusDp: Float, private val density: Float) : Drawable() {
    private val shader = cloudShader(ORB_SHADER).apply { setFloatUniform("star", if (star) 1f else 0f) }
    private val paint = Paint().apply { shader = this@OrbDrawable.shader }
    private val press = ValueAnimator().apply {
        duration = 120
        addUpdateListener { dip = it.animatedValue as Float }
    }
    private var pressed = false
    private var dip = 0f
        set(value) { field = value; invalidateSelf() }
    var radius = radiusDp
        set(value) { field = value; invalidateSelf() }
    /** Seconds on the clock that moves the surface. */
    var time = 0f
        set(value) { field = value; invalidateSelf() }
    /** Extra brightness, from 0 to 1. */
    var flare = 0f
        set(value) { field = value; invalidateSelf() }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        val value = android.R.attr.state_pressed in state
        if (value == pressed) return false
        pressed = value
        press.setFloatValues(dip, if (value) 1f else 0f)
        press.start()
        return true
    }

    override fun draw(canvas: Canvas) {
        // Android can draw one last software frame while it closes the window. Shaders throw there.
        if (!canvas.isHardwareAccelerated) return
        val centerX = bounds.exactCenterX()
        val centerY = bounds.exactCenterY()
        shader.setFloatUniform("center", centerX, centerY)
        shader.setFloatUniform("unit", density)
        shader.setFloatUniform("radius", radius * (1f - 0.09f * dip))
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("flare", flare)
        canvas.drawCircle(centerX, centerY, (radius + GLOW_DP) * density, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        /** The shader fades the glow to nothing at this distance. */
        const val GLOW_DP = 12
    }
}

private const val ORB_SHADER = """
uniform vec2 center;
// Pixels per dp. Radius and all distances are in dp.
uniform float unit;
uniform float radius;
// 1 for the star, 0 for the sun.
uniform float star;
uniform float time;
uniform float flare;

vec4 main(vec2 point) {
    vec2 place = (point - center) / unit / radius;
    float far = length(place);
    float pixel = 0.7 / (radius * unit);
    float inside = 1.0 - smoothstep(1.0 - pixel, 1.0 + pixel, far);
    float outside = max(far - 1.0, 0.0) * radius;

    vec3 core = mix(vec3(1.0, 0.95, 0.74), vec3(1.0), star);
    vec3 middle = mix(vec3(1.0, 0.8, 0.4), vec3(0.8, 0.88, 1.0), star);
    vec3 edge = mix(vec3(1.0, 0.5, 0.24), vec3(0.45, 0.46, 1.0), star);
    vec3 deep = mix(vec3(0.93, 0.36, 0.1), vec3(0.3, 0.3, 0.86), star);

    // The surface: hot in the middle, with clouds that boil slowly and a colored edge.
    vec2 boil = place * 2.6 + vec2(time * 0.1, -time * 0.07) + 40.0;
    vec2 swirl = vec2(noise(boil + 11.0), noise(boil + 71.0)) - 0.5;
    float vein = pow(1.0 - abs(2.0 * noise(boil * 1.2 + 2.6 * swirl + 150.0) - 1.0), 3.0);
    float heat = far + mix(0.5, 0.36, star) * (cloud(boil * 0.8 + 2.2 * swirl) - 0.5) - mix(0.16, 0.07, star) * vein
        - 0.3 * flare * (1.0 - 0.6 * far);
    vec3 color = mix(mix(core, middle, smoothstep(0.12, 0.7, heat)), edge, smoothstep(0.58, 1.08, heat));
    color = mix(color, edge * mix(vec3(1.0, 0.86, 0.8), vec3(0.8, 0.72, 1.0), star), 0.45 * smoothstep(0.86, 1.0, far));
    // The middle stays calm and bright behind the icon.
    color = mix(color, core, 0.7 * (1.0 - smoothstep(0.0, 0.55, far)));

    // Raised like a button and lit from above: a deeper lower half, a soft shine, a fine groove and a rim.
    color = mix(color, deep, 0.42 * smoothstep(0.05, 1.0, place.y) * smoothstep(0.4, 1.0, far));
    float shine = 1.0 - smoothstep(0.5, 1.0, length((place + vec2(0.0, 0.5)) / vec2(0.66, 0.36)));
    color = mix(color, vec3(1.0), mix(0.3, 0.42, star) * shine * smoothstep(0.12, 0.75, -place.y));
    float into = (1.0 - far) * radius;
    color = mix(color, deep, 0.5 * exp(-(into - 2.6) * (into - 2.6) / 0.45));
    vec3 rim = mix(deep, mix(vec3(1.0, 0.9, 0.62), vec3(0.82, 0.85, 1.0), star), smoothstep(-0.9, 0.9, -place.y / max(far, 0.01)));
    color = mix(color, rim, 0.9 * (1.0 - smoothstep(1.2, 1.8, into)));

    // Around it: an uneven glow over a small shadow.
    float ray = 0.35 + 1.3 * noise(place / max(far, 0.01) * 3.2 + vec2(30.0, 30.0 + time * 0.5));
    float glow = 0.55 * (0.7 * exp(-outside / (1.6 + 1.6 * ray)) + 0.3 * exp(-outside / 5.0)) * (0.45 + 0.55 * ray)
        * (1.0 - smoothstep(5.0, 12.0, outside)) * (1.0 + flare);
    float below = max(length(place * radius - vec2(0.0, 2.2)) - radius + 0.6, 0.0);
    float shadow = 0.5 * exp(-below * below / 7.0) * (1.0 - glow);
    vec3 around = mix(vec3(1.0, 0.6, 0.28), vec3(0.62, 0.68, 1.0), star) * glow + mix(vec3(0.36, 0.13, 0.05), vec3(0.03, 0.03, 0.2), star) * shadow;
    return mix(vec4(around, glow + shadow), vec4(color, 1.0), inside);
}
"""
