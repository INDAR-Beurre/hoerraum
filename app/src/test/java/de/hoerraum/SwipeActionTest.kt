package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeActionTest {
    @Test fun savedActionsSurviveKnownIds() {
        for (action in SwipeAction.entries) {
            assertEquals(action, swipeAction(action.id, SwipeAction.None))
        }
    }

    @Test fun missingOrUnknownSettingsFallBackToTheDefault() {
        assertEquals(defaultSwipeStart, swipeAction(null, defaultSwipeStart))
        assertEquals(defaultSwipeEnd, swipeAction("unknown", defaultSwipeEnd))
        assertEquals(SwipeAction.MarkHeard, defaultSwipeStart)
        assertEquals(SwipeAction.MarkUnheard, defaultSwipeEnd)
    }
}
