package moe.antimony.hoshi.features.reader

enum class SasayakiVnBlankTapResult {
    Ignored,
    DismissLookup,
    TogglePlayback,
    AdvanceScreen,
}

fun sasayakiBindsAudioToVisibleVnScreen(
    pauseAtScreenEnd: Boolean,
    viewMode: ReaderViewMode,
    hasPlayer: Boolean,
    paragraphMode: Boolean = true,
): Boolean = pauseAtScreenEnd && viewMode == ReaderViewMode.Paginated && paragraphMode && hasPlayer

fun sasayakiVnBlankTapResult(
    pauseAtScreenEnd: Boolean,
    viewMode: ReaderViewMode,
    hasPlayer: Boolean,
    waitingForContinue: Boolean,
    lookupVisible: Boolean,
    paragraphMode: Boolean = true,
): SasayakiVnBlankTapResult {
    if (lookupVisible) return SasayakiVnBlankTapResult.DismissLookup
    if (!sasayakiBindsAudioToVisibleVnScreen(pauseAtScreenEnd, viewMode, hasPlayer, paragraphMode)) {
        return SasayakiVnBlankTapResult.Ignored
    }
    return if (waitingForContinue) {
        SasayakiVnBlankTapResult.AdvanceScreen
    } else {
        SasayakiVnBlankTapResult.TogglePlayback
    }
}
