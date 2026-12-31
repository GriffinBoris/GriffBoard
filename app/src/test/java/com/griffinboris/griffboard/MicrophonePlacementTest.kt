package com.griffinboris.griffboard

import com.griffinboris.griffboard.dictation.microphoneGap
import org.junit.Assert.assertEquals
import org.junit.Test

class MicrophonePlacementTest {
    private fun gap(field: IntRange?) = microphoneGap(field, area = 100..1500, size = 150, usual = 150, clearance = 20)

    @Test fun keepsTheUsualGapWhenTheTextBoxIsOutOfTheWay() {
        assertEquals(150, gap(null))
        assertEquals("A search bar at the top", 150, gap(120..220))
        assertEquals("One line directly above the keyboard", 150, gap(1380..1490))
        assertEquals("A box behind the keyboard", 150, gap(1600..1700))
    }
    @Test fun movesAboveATextBoxAndFollowsItsGrowth() {
        assertEquals("A box above a row of buttons", 420, gap(1100..1300))
        assertEquals("The same box with more lines", 620, gap(900..1300))
    }
    @Test fun staysByTheKeyboardWhenTheTextBoxFillsTheScreen() {
        assertEquals(150, gap(200..1500))
        assertEquals("No room between the box and the top of the screen", 150, microphoneGap(180..400, 100..500, 150, 150, 20))
    }
}
