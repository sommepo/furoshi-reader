package moe.antimony.hoshi.features.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTapZonesTest {
    @Test
    fun horizontalTapZonesAdvanceOnRightAndGoBackOnLeft() {
        assertEquals(ReaderSideTapZone.Left, readerSideTapZone(100f, 1000f))
        assertEquals(ReaderSideTapZone.Center, readerSideTapZone(500f, 1000f))
        assertEquals(ReaderSideTapZone.Right, readerSideTapZone(900f, 1000f))

        assertEquals(
            ReaderNavigationDirection.Forward,
            readerTapNavigationDirection(ReaderSideTapZone.Right, isVerticalWriting = false),
        )
        assertEquals(
            ReaderNavigationDirection.Backward,
            readerTapNavigationDirection(ReaderSideTapZone.Left, isVerticalWriting = false),
        )
        assertNull(readerTapNavigationDirection(ReaderSideTapZone.Center, isVerticalWriting = false))
    }

    @Test
    fun verticalTapZonesFlipDirectionForRtlReading() {
        assertEquals(
            ReaderNavigationDirection.Forward,
            readerTapNavigationDirection(ReaderSideTapZone.Left, isVerticalWriting = true),
        )
        assertEquals(
            ReaderNavigationDirection.Backward,
            readerTapNavigationDirection(ReaderSideTapZone.Right, isVerticalWriting = true),
        )
        assertNull(readerTapNavigationDirection(ReaderSideTapZone.Center, isVerticalWriting = true))
    }

    @Test
    fun backZoneDoubleTapTrackerDetectsRapidDoubleTapAndResets() {
        val tracker = ReaderBackZoneDoubleTapTracker(windowMs = 350L)
        assertFalse(tracker.recordBackTap(1000L))
        assertTrue(tracker.recordBackTap(1250L))
        assertFalse(tracker.recordBackTap(1400L))
        assertFalse(tracker.recordBackTap(1900L))
    }
}
