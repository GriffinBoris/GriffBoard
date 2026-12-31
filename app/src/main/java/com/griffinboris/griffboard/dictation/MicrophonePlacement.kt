package com.griffinboris.griffboard.dictation

/**
 * Space to leave between the keyboard and a mic of the given size. Spans run down the screen in pixels: [area] ends at
 * the keyboard, and [field] is the text box, or null when the app does not report one.
 */
internal fun microphoneGap(field: IntRange?, area: IntRange, size: Int, usual: Int, clearance: Int): Int {
    if (field == null) return usual
    val room = area.last - area.first
    val clearsBelow = field.last + clearance <= area.last - usual - size
    val above = area.last - field.first + clearance
    // A box that fills most of the screen leaves no useful spot above it.
    val fitsAbove = field.last - field.first <= room / 2 && above + size <= room
    return if (clearsBelow || !fitsAbove) usual else maxOf(usual, above)
}
