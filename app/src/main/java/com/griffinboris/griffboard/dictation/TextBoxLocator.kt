package com.griffinboris.griffboard.dictation

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** Finds where the focused text box is on screen. It must never read the text of any item it visits. */
class TextBoxLocator(private val focusedItem: () -> AccessibilityNodeInfo?) {
    private var textBox: AccessibilityNodeInfo? = null

    /** Top and bottom on screen, or null when the app does not report a text box. Blocks while the app answers. */
    fun locate(): IntRange? {
        val found = textBox?.takeIf { it.refresh() && it.isFocusedTextBox() } ?: focusedItem()?.let(::search)
        textBox = found
        val bounds = Rect().also { found?.getBoundsInScreen(it) ?: return null }
        return bounds.top..bounds.bottom
    }

    /** Web pages report the whole page as focused, so look inside it for the text box. */
    private fun search(focused: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val waiting = ArrayDeque(listOf(focused))
        repeat(MAX_VISITS) {
            val item = waiting.removeFirstOrNull() ?: return null
            if (item.isFocusedTextBox()) return item
            for (index in 0 until item.childCount) item.getChild(index)?.takeIf { it.isVisibleToUser }?.let(waiting::add)
        }
        return null
    }

    private fun AccessibilityNodeInfo.isFocusedTextBox() = isEditable && isFocused

    private companion object {
        /** Each visit is a call into the other app. */
        const val MAX_VISITS = 250
    }
}
