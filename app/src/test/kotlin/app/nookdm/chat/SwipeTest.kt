package app.nookdm.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** However a finger leaves a message, the message goes back to where it was. */
@RunWith(RobolectricTestRunner::class)
class SwipeTest : Shots("signal") {
    override fun main() {
        start(); go { closeAll(); open("maya") }
        val text = "send the video"
        fun left() = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.left
        val home = left()
        fun drag(what: String, answers: Boolean, by: Float, steps: Int, end: TouchInjectionScope.() -> Unit) {
            rule.onNodeWithText(text, useUnmergedTree = true).performTouchInput { down(center); repeat(steps) { moveBy(Offset(by / steps, 0f), 16) } }
            rule.mainClock.advanceTimeByFrame()
            if (steps > 1) assertNotEquals("$what moves the message", home, left())
            assertTrue("$what stays within reach", kotlin.math.abs(left() - home) < 90 * rule.activity.resources.displayMetrics.density)
            rule.onNodeWithText(text, useUnmergedTree = true).performTouchInput(end); settle(1200)
            assertEquals("$what lets go", home, left(), .5f)
            // The composer shows who you answer, with their words under it.
            assertEquals(what, answers, rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size > 1)
        }
        drag("A cancelled swipe", false, -400f, 20) { cancel() }
        drag("A short swipe", false, -60f, 6) { up() }
        drag("A short swipe the other way", false, 60f, 6) { up() }
        drag("A flick", false, -30f, 1) { up() }
        drag("A long swipe", true, -500f, 20) { up() }
    }
}
