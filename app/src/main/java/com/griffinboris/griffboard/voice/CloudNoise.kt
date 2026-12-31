package com.griffinboris.griffboard.voice

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.RuntimeShader
import android.graphics.Shader
import java.util.Random

/** Builds a shader that can call the noise functions in [CLOUD_NOISE]. */
internal fun cloudShader(source: String) = RuntimeShader(CLOUD_NOISE + source).apply {
    val random = Random(1)
    val values = IntArray(TABLE_SIZE * TABLE_SIZE) { random.nextInt(256) }
    val pixels = IntArray(values.size) { Color.rgb(values[it], values[(it + TABLE_SIZE) % values.size], 0) }
    val table = Bitmap.createBitmap(pixels, TABLE_SIZE, TABLE_SIZE, Bitmap.Config.ARGB_8888)
    setInputBuffer("table", BitmapShader(table, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
}

private const val TABLE_SIZE = 64

/**
 * Random numbers come from a table because calculated ones differ between graphics chips. There, one rounding error
 * gives two neighboring cells different values for the edge they share, and the clouds break up into blocks.
 */
private const val CLOUD_NOISE = """
// Random values in 64 rows of 64. Red is the value of a cell and green is the value of the cell below it.
uniform shader table;

vec2 cells(vec2 place) { return table.eval(mod(place, 64.0) + 0.5).rg; }

float random(float seed) { return cells(vec2(seed, floor(seed / 64.0))).r; }

float noise(vec2 point) {
    vec2 cell = floor(point);
    vec2 inside = fract(point);
    inside = inside * inside * (3.0 - 2.0 * inside);
    vec2 edges = mix(cells(cell), cells(cell + vec2(1.0, 0.0)), inside.x);
    return mix(edges.r, edges.g, inside.y);
}

// Three layers of noise. Turning the largest one hides the square grid behind it.
float cloud(vec2 place) {
    return 0.55 * noise(vec2(0.8 * place.x - 0.6 * place.y, 0.6 * place.x + 0.8 * place.y) + 60.0)
        + 0.29 * noise(place * 2.1 + 17.0) + 0.16 * noise(place * 4.3 + 91.0);
}
"""
