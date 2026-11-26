package moe.antimony.hoshi.features.reader

enum class ReaderSideTapZone {
    Left,
    Center,
    Right,
}

internal const val ReaderSideTapZoneFraction = 0.35f
internal const val ReaderBackZoneDoubleTapWindowMs = 350L

internal fun readerSideTapZone(x: Float, width: Float): ReaderSideTapZone {
    if (width <= 0f) return ReaderSideTapZone.Center
    val fraction = (x / width).coerceIn(0f, 1f)
    return when {
        fraction < ReaderSideTapZoneFraction -> ReaderSideTapZone.Left
        fraction > 1f - ReaderSideTapZoneFraction -> ReaderSideTapZone.Right
        else -> ReaderSideTapZone.Center
    }
}

internal fun readerTapNavigationDirection(
    zone: ReaderSideTapZone,
    isVerticalWriting: Boolean,
): ReaderNavigationDirection? = when (zone) {
    ReaderSideTapZone.Left -> if (isVerticalWriting) {
        ReaderNavigationDirection.Forward
    } else {
        ReaderNavigationDirection.Backward
    }
    ReaderSideTapZone.Right -> if (isVerticalWriting) {
        ReaderNavigationDirection.Backward
    } else {
        ReaderNavigationDirection.Forward
    }
    ReaderSideTapZone.Center -> null
}

internal class ReaderBackZoneDoubleTapTracker(
    private val windowMs: Long = ReaderBackZoneDoubleTapWindowMs,
) {
    private var lastBackTapAtMs: Long = Long.MIN_VALUE

    fun recordBackTap(nowMs: Long): Boolean {
        val isDoubleTap = lastBackTapAtMs != Long.MIN_VALUE && (nowMs - lastBackTapAtMs) in 0..windowMs
        lastBackTapAtMs = if (isDoubleTap) Long.MIN_VALUE else nowMs
        return isDoubleTap
    }

    fun reset() {
        lastBackTapAtMs = Long.MIN_VALUE
    }
}
