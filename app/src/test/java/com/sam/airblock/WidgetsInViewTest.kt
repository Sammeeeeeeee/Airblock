package com.sam.airblock

import com.sam.airblock.widget.Widgets.inView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Refreshes pause only when no placed widget can be in view. */
class WidgetsInViewTest {

    @Test fun launchersThatDoNotSayCountAsInView() {
        for (cautley in listOf(true, false)) assertTrue(inView(listOf(null, null), cautley))
    }

    @Test fun oneInViewIsEnough() {
        for (cautley in listOf(true, false)) assertTrue(inView(listOf(false, true, null), cautley))
    }

    @Test fun allOutOfViewPauses() {
        for (cautley in listOf(true, false)) assertFalse(inView(listOf(false, false), cautley))
    }

    @Test fun aWidgetOnAnotherLauncherCountsOnlyWhileThatIsInFront() {
        assertFalse(inView(listOf(false, null), cautleyInFront = true))
        assertTrue(inView(listOf(false, null), cautleyInFront = false))
    }
}
