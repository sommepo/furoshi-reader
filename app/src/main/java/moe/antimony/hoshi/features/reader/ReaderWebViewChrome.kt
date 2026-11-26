package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import java.util.Locale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R

@Composable
internal fun ReaderTopInfo(
    state: ReaderChromeState,
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay,
    colors: ReaderChromeColors,
    onStatisticsToggle: (() -> Unit)?,
    statisticsTracking: Boolean,
    onJumpBack: (() -> Unit)?,
    onJumpForward: (() -> Unit)?,
    onSasayakiToggle: (() -> Unit)?,
    sasayakiPlaying: Boolean,
    visibility: ReaderChromeVisibility,
    metrics: ReaderTopChromeMetrics,
    modifier: Modifier = Modifier,
) {
    val progress = state.progressText(settings, progressDisplay)
    val showProgressInTopInfo = readerShowsProgressInTopBubble(settings)
    val showBackJump = visibility.showBackJump && state.backTargetCharacter != null && onJumpBack != null
    val showForwardJump = visibility.showForwardJump && state.forwardTargetCharacter != null && onJumpForward != null
    val showStatisticsToggle = visibility.showStatisticsToggle && onStatisticsToggle != null
    val showSasayakiToggle = visibility.showSasayakiToggle && onSasayakiToggle != null
    if ((!visibility.showTitleAndProgress || !settings.showTitle) &&
        !showStatisticsToggle &&
        !showBackJump &&
        !showForwardJump &&
        !showSasayakiToggle &&
        (!visibility.showTitleAndProgress || progress.isBlank() || !showProgressInTopInfo)
    ) return
    Box(modifier = modifier.fillMaxWidth()) {
        val showStartControls = showStatisticsToggle || showBackJump
        val showEndControls = showSasayakiToggle || showForwardJump
        var startControlWidth by remember { mutableStateOf(0) }
        var endControlWidth by remember { mutableStateOf(0) }
        val density = LocalDensity.current
        val dynamicTitlePadding = with(density) {
            val maxControlWidth = maxOf(
                if (showStartControls) startControlWidth else 0,
                if (showEndControls) endControlWidth else 0,
            )
            if (maxControlWidth > 0) maxControlWidth.toDp() + 4.dp else 0.dp
        }
        val titlePadding = readerTopTitlePaddingDp(
            hasStartControl = showStartControls,
            hasEndControl = showEndControls,
        )
        val resolvedTitlePadding = maxOf(
            titlePadding.startDp.dp,
            titlePadding.endDp.dp,
            dynamicTitlePadding,
        )
        val showCenterInfo = visibility.showTitleAndProgress &&
            (settings.showTitle || (showProgressInTopInfo && progress.isNotBlank()))
        if (showCenterInfo) {
            val bubbleMetrics = readerInfoBubbleMetrics()
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .readerChromeShadow(
                        elevationDp = colors.bubbleShadowElevationDp,
                        shadowColor = Color(colors.bubbleShadowColor),
                        shape = RoundedCornerShape(bubbleMetrics.cornerRadiusDp.dp),
                    )
                    .readerChromeOutline(
                        outlineColor = Color(colors.bubbleOutline),
                        shape = RoundedCornerShape(bubbleMetrics.cornerRadiusDp.dp),
                    )
                    .readerChromeInnerShadow(
                        shadowColor = Color(colors.bubbleInnerShadowColor),
                        shape = RoundedCornerShape(bubbleMetrics.cornerRadiusDp.dp),
                    ),
                shape = RoundedCornerShape(bubbleMetrics.cornerRadiusDp.dp),
                color = Color(colors.menuContainer),
                border = BorderStroke(readerBubbleBorderWidthDp(colors).dp, Color(colors.menuBorder)),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = bubbleMetrics.horizontalPaddingDp.dp,
                        vertical = bubbleMetrics.verticalPaddingDp.dp,
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    if (settings.showTitle) {
                        Text(
                            text = state.title,
                            color = Color(colors.infoText),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            modifier = Modifier.padding(
                                start = resolvedTitlePadding,
                                end = resolvedTitlePadding,
                            ),
                        )
                    }
                    if (showProgressInTopInfo && progress.isNotBlank()) {
                        Text(
                            text = progress,
                            color = Color(colors.infoText),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
        if (showStartControls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(
                        x = metrics.topButtonHorizontalInsetDp.dp,
                        y = metrics.topButtonOffsetYDp.dp,
                    )
                    .onSizeChanged { startControlWidth = it.width },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (showStatisticsToggle) {
                    ReaderRoundButton(
                        colors = colors,
                        sizeDp = metrics.topStatisticsButtonSizeDp,
                        containerColor = Color(readerTopButtonContainerColor()),
                        border = null,
                        shadowElevationDp = 0,
                        onClick = requireNotNull(onStatisticsToggle),
                    ) {
                        Icon(
                            imageVector = readerStatisticsTopToggleIcon(statisticsTracking),
                            contentDescription = if (statisticsTracking) {
                                stringResource(R.string.reader_statistics_pause)
                            } else {
                                stringResource(R.string.reader_statistics_start)
                            },
                            modifier = Modifier.size(metrics.topStatisticsIconSizeDp.dp),
                            tint = Color(colors.buttonContent),
                        )
                    }
                }
                if (showBackJump) {
                    ReaderJumpHistoryButton(
                        character = requireNotNull(state.backTargetCharacter),
                        progressDisplay = progressDisplay,
                        icon = readerJumpBackIcon(),
                        iconFirst = true,
                        contentDescription = stringResource(R.string.reader_jump_back),
                        colors = colors,
                        heightDp = metrics.topStatisticsButtonSizeDp,
                        iconSizeDp = metrics.topJumpHistoryIconSizeDp,
                        onClick = requireNotNull(onJumpBack),
                    )
                }
            }
        }
        if (showEndControls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(
                        x = (-metrics.topButtonHorizontalInsetDp).dp,
                        y = metrics.topButtonOffsetYDp.dp,
                    )
                    .onSizeChanged { endControlWidth = it.width },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (showForwardJump) {
                    ReaderJumpHistoryButton(
                        character = requireNotNull(state.forwardTargetCharacter),
                        progressDisplay = progressDisplay,
                        icon = readerJumpForwardIcon(),
                        iconFirst = false,
                        contentDescription = stringResource(R.string.reader_jump_forward),
                        colors = colors,
                        heightDp = metrics.topSasayakiButtonSizeDp,
                        iconSizeDp = metrics.topJumpHistoryIconSizeDp,
                        onClick = requireNotNull(onJumpForward),
                    )
                }
                if (showSasayakiToggle) {
                    ReaderRoundButton(
                        colors = colors,
                        sizeDp = metrics.topSasayakiButtonSizeDp,
                        containerColor = Color(readerTopButtonContainerColor()),
                        border = null,
                        shadowElevationDp = 0,
                        onClick = requireNotNull(onSasayakiToggle),
                    ) {
                        Icon(
                            imageVector = readerSasayakiTopToggleIcon(sasayakiPlaying),
                            contentDescription = if (sasayakiPlaying) {
                                stringResource(R.string.sasayaki_pause)
                            } else {
                                stringResource(R.string.sasayaki_play)
                            },
                            modifier = Modifier.size(metrics.topSasayakiIconSizeDp.dp),
                            tint = Color(colors.buttonContent),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderJumpHistoryButton(
    character: Int,
    progressDisplay: ReaderProgressDisplay,
    icon: ImageVector,
    iconFirst: Boolean,
    contentDescription: String,
    colors: ReaderChromeColors,
    heightDp: Int,
    iconSizeDp: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(heightDp.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (iconFirst) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSizeDp.dp),
                tint = Color(colors.infoText),
            )
        }
        Text(
            text = readerJumpTargetText(character, progressDisplay),
            color = Color(colors.infoText),
            style = MaterialTheme.typography.labelSmall,
        )
        if (!iconFirst) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSizeDp.dp),
                tint = Color(colors.infoText),
            )
        }
    }
}

internal fun readerStatisticsTopToggleIcon(isTracking: Boolean): ImageVector =
    if (isTracking) Icons.Rounded.Timer else Icons.AutoMirrored.Rounded.ShowChart

internal fun readerSasayakiTopToggleIcon(isPlaying: Boolean): ImageVector =
    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.GraphicEq

@Composable
internal fun ReaderFocusModeToggleArea(
    metrics: ReaderBottomChromeMetrics,
    focusMode: Boolean,
    onToggleFocusMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val toggleArea = readerFocusModeToggleArea(
        metrics = metrics,
        focusMode = focusMode,
    )
    if (!toggleArea.visible) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = toggleArea.horizontalPaddingDp.dp)
            .height((metrics.buttonSizeDp + metrics.bottomPaddingDp + 8).dp)
            .clickable(onClick = onToggleFocusMode),
    )
}

@Composable
internal fun rememberCurrentStatusBarPadding(): Dp {
    val density = LocalDensity.current
    return with(density) { WindowInsets.statusBars.getTop(this).toDp() }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun rememberStableStatusBarPadding(): Dp {
    val density = LocalDensity.current
    return with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() }
}

@Composable
internal fun rememberStableNavigationBarPadding(): Dp {
    val density = LocalDensity.current
    val currentBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    var stableBottom by remember { mutableStateOf(0.dp) }
    LaunchedEffect(currentBottom) {
        if (currentBottom > stableBottom) {
            stableBottom = currentBottom
        }
    }
    return if (currentBottom > 0.dp) currentBottom else stableBottom
}

internal data class ReaderQuickToggles(
    val paragraphMode: Boolean,
    val onParagraphModeChange: (Boolean) -> Unit,
    val instantText: Boolean,
    val onInstantTextChange: (Boolean) -> Unit,
    val hasAudio: Boolean,
    val showAudioBar: Boolean,
    val onShowAudioBarChange: (Boolean) -> Unit,
    val pauseAtScreenEnd: Boolean,
    val onPauseAtScreenEndChange: (Boolean) -> Unit,
    val fontSize: Int,
    val onFontSizeStep: (Int) -> Unit,
    val onCloseBook: () -> Unit,
)

@Composable
internal fun ReaderBottomLeftMenuTrigger(
    colors: ReaderChromeColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(start = 6.dp, bottom = 6.dp)
            .size(56.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = Color(colors.menuContainer).copy(alpha = 0.30f),
            border = BorderStroke(1.dp, Color(colors.infoText).copy(alpha = 0.25f)),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = stringResource(R.string.reader_bottom_left_menu_description),
                    tint = Color(colors.infoText),
                    modifier = Modifier
                        .size(24.dp)
                        .alpha(0.36f),
                )
            }
        }
    }
}

@Composable
internal fun BoxScope.ReaderBottomChrome(
    state: ReaderChromeState,
    settings: ReaderSettings,
    layout: ReaderChromeLayout,
    progressDisplay: ReaderProgressDisplay,
    colors: ReaderChromeColors,
    onClose: () -> Unit,
    onMenu: () -> Unit,
    menuExpanded: Boolean,
    onDismissMenu: () -> Unit,
    onGoTo: () -> Unit,
    onDisplaySettings: () -> Unit,
    onReadingSettings: () -> Unit,
    onStatistics: (() -> Unit)?,
    onSasayaki: (() -> Unit)?,
    onTts: (() -> Unit)? = null,
    quickToggles: ReaderQuickToggles? = null,
    metrics: ReaderBottomChromeMetrics,
    modifier: Modifier = Modifier,
) {
    val bubbleMetrics = readerInfoBubbleMetrics()
    val progressLineHeight = with(LocalDensity.current) {
        MaterialTheme.typography.labelMedium.lineHeight.toDp()
    }
    val controlsHeight = maxOf(
        metrics.buttonSizeDp.dp,
        progressLineHeight * layout.bottomCenterLineCount +
            bubbleMetrics.verticalPaddingDp.dp * 2 +
            2.dp,
    )
    val bottomChromeHeight =
        8.dp + controlsHeight + metrics.bottomPaddingDp.dp + metrics.bottomSafeAreaDp.dp
    if (menuExpanded) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize()
                .clickable(onClick = onDismissMenu),
        )
        ReaderMenuCard(
            colors = colors,
            metrics = metrics,
            onGoTo = onGoTo,
            onDisplaySettings = onDisplaySettings,
            onReadingSettings = onReadingSettings,
            onStatistics = onStatistics,
            onSasayaki = onSasayaki,
            onTts = onTts,
            quickToggles = quickToggles,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = metrics.horizontalPaddingDp.dp, bottom = metrics.menuBottomOffsetDp.dp),
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(bottomChromeHeight)
            .padding(
                start = metrics.horizontalPaddingDp.dp,
                end = metrics.horizontalPaddingDp.dp,
            ),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
                .height(controlsHeight)
                .fillMaxWidth(),
        ) {
            if (layout.bottomCenterLineCount > 0) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .readerChromeShadow(
                            elevationDp = colors.bubbleShadowElevationDp,
                            shadowColor = Color(colors.bubbleShadowColor),
                            shape = RoundedCornerShape(bubbleMetrics.cornerRadiusDp.dp),
                        )
                        .readerChromeOutline(
                            outlineColor = Color(colors.bubbleOutline),
                            shape = RoundedCornerShape(bubbleMetrics.cornerRadiusDp.dp),
                        )
                        .readerChromeInnerShadow(
                            shadowColor = Color(colors.bubbleInnerShadowColor),
                            shape = RoundedCornerShape(bubbleMetrics.cornerRadiusDp.dp),
                        ),
                    shape = RoundedCornerShape(bubbleMetrics.cornerRadiusDp.dp),
                    color = Color(colors.menuContainer),
                    border = BorderStroke(readerBubbleBorderWidthDp(colors).dp, Color(colors.menuBorder)),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = bubbleMetrics.horizontalPaddingDp.dp,
                            vertical = bubbleMetrics.verticalPaddingDp.dp,
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (layout.showStatisticsInBottomBar) {
                            Text(
                                text = state.statisticsText(settings, progressDisplay),
                                color = Color(colors.infoText),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                        if (layout.showProgressInBottomBar) {
                            Text(
                                text = state.progressText(settings, progressDisplay),
                                color = Color(colors.infoText),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                softWrap = false,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (settings.showReaderBackButton) {
                    ReaderGlassButton(colors = colors, metrics = metrics, onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            modifier = Modifier.size(metrics.primaryIconSizeDp.dp),
                            tint = Color(colors.buttonContent),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                ReaderGlassButton(colors = colors, metrics = metrics, onClick = onMenu) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.reader_menu),
                        modifier = Modifier.size(metrics.secondaryIconSizeDp.dp),
                        tint = Color(colors.buttonContent),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ReaderBottomSafeProgress(
    state: ReaderChromeState,
    settings: ReaderSettings,
    progressDisplay: ReaderProgressDisplay,
    colors: ReaderChromeColors,
    metrics: ReaderBottomChromeMetrics,
    focusMode: Boolean,
    sasayakiPlaybackControls: ReaderSasayakiBottomPlaybackControls,
    sasayakiPlaying: Boolean,
    sasayakiSpeed: Float = 1f,
    sasayakiPauseAtScreenEnd: Boolean = false,
    onTogglePauseAtScreenEnd: (() -> Unit)? = null,
    onOpenSasayakiSettings: (() -> Unit)? = null,
    onTapSafeArea: () -> Unit,
    onSasayakiSkipBackward: () -> Unit,
    onSasayakiTogglePlayback: () -> Unit,
    onSasayakiSkipForward: () -> Unit,
    onRestartSentence: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = readerBottomSafeProgressText(
        state = state,
        settings = settings,
        focusMode = focusMode,
        progressDisplay = progressDisplay,
    )
    val dockHeightDp = if (sasayakiPlaybackControls.visible) {
        maxOf(metrics.bottomSafeAreaDp, sasayakiPlaybackControls.rowHeightDp + 16)
    } else {
        metrics.bottomSafeAreaDp
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(dockHeightDp.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onTapSafeArea),
        )
        if (sasayakiPlaybackControls.visible) {
            val buttonSize = sasayakiPlaybackControls.rowHeightDp.coerceIn(48, 64)
            val playButtonSize = (buttonSize + 6).coerceAtMost(68)
            val iconSize = sasayakiPlaybackControls.iconSizeDp.coerceIn(22, 32)
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(start = 66.dp, end = 12.dp, bottom = 8.dp)
                    .widthIn(max = 420.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color(colors.menuContainer),
                border = BorderStroke(readerBubbleBorderWidthDp(colors).dp, Color(colors.menuBorder)),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (sasayakiPlaybackControls.showRestartSentenceButton) {
                        ReaderDockIconButton(
                            sizeDp = buttonSize,
                            iconSizeDp = iconSize,
                            colors = colors,
                            icon = Icons.Rounded.Replay,
                            contentDescription = stringResource(R.string.reader_restart_sentence),
                            onClick = onRestartSentence,
                        )
                    }
                    ReaderDockIconButton(
                        sizeDp = buttonSize,
                        iconSizeDp = iconSize,
                        colors = colors,
                        icon = if (sasayakiPlaybackControls.bindAudioToVisibleScreen && !sasayakiPlaybackControls.showRestartSentenceButton) {
                            Icons.Rounded.Replay
                        } else {
                            Icons.Rounded.FastRewind
                        },
                        contentDescription = stringResource(
                            if (sasayakiPlaybackControls.bindAudioToVisibleScreen) {
                                R.string.sasayaki_replay_current_screen
                            } else {
                                R.string.sasayaki_rewind
                            },
                        ),
                        onClick = onSasayakiSkipBackward,
                    )
                    Surface(
                        shape = CircleShape,
                        color = Color(colors.buttonContent).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color(colors.menuBorder)),
                        modifier = Modifier
                            .size(playButtonSize.dp)
                            .clickable(onClick = onSasayakiTogglePlayback),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (sasayakiPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (sasayakiPlaying) {
                                    stringResource(R.string.sasayaki_pause)
                                } else {
                                    stringResource(R.string.sasayaki_play)
                                },
                                tint = Color(colors.buttonContent),
                                modifier = Modifier.size((iconSize + 4).dp),
                            )
                        }
                    }
                    ReaderDockIconButton(
                        sizeDp = buttonSize,
                        iconSizeDp = iconSize,
                        colors = colors,
                        icon = Icons.Rounded.FastForward,
                        contentDescription = stringResource(
                            if (sasayakiPlaybackControls.bindAudioToVisibleScreen) {
                                R.string.sasayaki_next_screen
                            } else {
                                R.string.sasayaki_fast_forward
                            },
                        ),
                        onClick = onSasayakiSkipForward,
                    )
                    if (onTogglePauseAtScreenEnd != null && settings.viewMode == ReaderViewMode.Paginated && settings.paragraphMode) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (sasayakiPauseAtScreenEnd) {
                                Color(colors.buttonContent).copy(alpha = 0.14f)
                            } else {
                                Color.Transparent
                            },
                            border = BorderStroke(1.dp, Color(colors.menuBorder)),
                            modifier = Modifier
                                .height(36.dp)
                                .clickable(onClick = onTogglePauseAtScreenEnd),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(
                                        if (sasayakiPauseAtScreenEnd) {
                                            R.string.sasayaki_dock_pause_mode
                                        } else {
                                            R.string.sasayaki_dock_auto_mode
                                        },
                                    ),
                                    color = Color(colors.menuContent),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (sasayakiPauseAtScreenEnd) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    if (onOpenSasayakiSettings != null) {
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clickable(onClick = onOpenSasayakiSettings)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.1fx", sasayakiSpeed),
                                color = Color(colors.infoText),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        } else if (progress.isNotBlank()) {
            Text(
                text = progress,
                color = Color(colors.infoText),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
private fun ReaderDockIconButton(
    sizeDp: Int,
    iconSizeDp: Int,
    colors: ReaderChromeColors,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color(colors.buttonContent),
            modifier = Modifier.size(iconSizeDp.dp),
        )
    }
}

@Composable
private fun ReaderMenuCard(
    colors: ReaderChromeColors,
    metrics: ReaderBottomChromeMetrics,
    onGoTo: () -> Unit,
    onDisplaySettings: () -> Unit,
    onReadingSettings: () -> Unit,
    onStatistics: (() -> Unit)?,
    onSasayaki: (() -> Unit)?,
    onTts: (() -> Unit)? = null,
    quickToggles: ReaderQuickToggles? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .width(maxOf(metrics.menuWidthDp, 268).dp)
            .readerChromeShadow(
                elevationDp = colors.bubbleShadowElevationDp,
                shadowColor = Color(colors.bubbleShadowColor),
                shape = RoundedCornerShape(28.dp),
            )
            .readerChromeOutline(
                outlineColor = Color(colors.bubbleOutline),
                shape = RoundedCornerShape(28.dp),
            )
            .readerChromeInnerShadow(
                shadowColor = Color(colors.bubbleInnerShadowColor),
                shape = RoundedCornerShape(28.dp),
            ),
        shape = RoundedCornerShape(28.dp),
        color = Color(colors.menuContainer),
        border = BorderStroke(readerBubbleBorderWidthDp(colors).dp, Color(colors.menuBorder)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(vertical = metrics.menuVerticalPaddingDp.dp),
        ) {
            if (quickToggles != null) {
                ReaderQuickToggleSwitchRow(
                    label = stringResource(R.string.reader_quick_vn_mode),
                    checked = quickToggles.paragraphMode,
                    colors = colors,
                    metrics = metrics,
                    onCheckedChange = quickToggles.onParagraphModeChange,
                )
                if (quickToggles.paragraphMode) {
                    ReaderQuickToggleSwitchRow(
                        label = stringResource(R.string.reader_quick_instant_text),
                        checked = quickToggles.instantText,
                        colors = colors,
                        metrics = metrics,
                        onCheckedChange = quickToggles.onInstantTextChange,
                    )
                }
                if (quickToggles.hasAudio) {
                    ReaderQuickToggleSwitchRow(
                        label = stringResource(R.string.reader_quick_audio_bar),
                        checked = quickToggles.showAudioBar,
                        colors = colors,
                        metrics = metrics,
                        onCheckedChange = quickToggles.onShowAudioBarChange,
                    )
                    if (quickToggles.paragraphMode) {
                        ReaderQuickToggleSwitchRow(
                            label = stringResource(R.string.reader_quick_push_to_continue),
                            checked = quickToggles.pauseAtScreenEnd,
                            colors = colors,
                            metrics = metrics,
                            onCheckedChange = quickToggles.onPauseAtScreenEndChange,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = metrics.menuItemHorizontalPaddingDp.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.reader_appearance_font_size),
                        color = Color(colors.menuContent),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(colors.buttonContent).copy(alpha = 0.1f),
                            modifier = Modifier
                                .size(34.dp)
                                .clickable { quickToggles.onFontSizeStep(-2) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = null,
                                    tint = Color(colors.menuContent),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Text(
                            text = "${quickToggles.fontSize}",
                            color = Color(colors.menuContent),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Surface(
                            shape = CircleShape,
                            color = Color(colors.buttonContent).copy(alpha = 0.1f),
                            modifier = Modifier
                                .size(34.dp)
                                .clickable { quickToggles.onFontSizeStep(2) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = Color(colors.menuContent),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = metrics.menuItemHorizontalPaddingDp.dp, vertical = 4.dp),
                    color = Color(colors.menuBorder),
                )
            }
            readerBottomMenuVisualOrder(
                showStatistics = onStatistics != null,
                showSasayaki = onSasayaki != null,
                showTts = onTts != null,
            ).forEachIndexed { index, destination ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = metrics.menuItemHorizontalPaddingDp.dp),
                        color = Color(colors.menuBorder),
                    )
                }
                when (destination) {
                    ReaderMenuDestination.Display -> ReaderMenuItem(
                        text = stringResource(R.string.settings_display),
                        icon = {
                            Icon(
                                imageVector = readerBottomMenuIcon(ReaderMenuDestination.Display),
                                contentDescription = null,
                                tint = Color(colors.menuContent),
                            )
                        },
                        colors = colors,
                        metrics = metrics,
                        onClick = onDisplaySettings,
                    )

                    ReaderMenuDestination.ReadingSettings -> ReaderMenuItem(
                        text = stringResource(R.string.settings_appearance),
                        icon = {
                            Icon(
                                imageVector = readerBottomMenuIcon(ReaderMenuDestination.ReadingSettings),
                                contentDescription = null,
                                tint = Color(colors.menuContent),
                            )
                        },
                        colors = colors,
                        metrics = metrics,
                        onClick = onReadingSettings,
                    )

                    ReaderMenuDestination.GoTo -> ReaderMenuItem(
                        text = stringResource(R.string.reader_go_to),
                        icon = {
                            Icon(
                                imageVector = readerBottomMenuIcon(ReaderMenuDestination.GoTo),
                                contentDescription = null,
                                tint = Color(colors.menuContent),
                            )
                        },
                        colors = colors,
                        metrics = metrics,
                        onClick = onGoTo,
                    )

                    ReaderMenuDestination.Statistics -> ReaderMenuItem(
                        text = stringResource(R.string.reader_statistics),
                        icon = {
                            Icon(
                                imageVector = readerBottomMenuIcon(ReaderMenuDestination.Statistics),
                                contentDescription = null,
                                tint = Color(colors.menuContent),
                            )
                        },
                        colors = colors,
                        metrics = metrics,
                        onClick = onStatistics ?: return@forEachIndexed,
                    )

                    ReaderMenuDestination.Tts -> ReaderMenuItem(
                        text = stringResource(R.string.tts_title),
                        icon = { Icon(readerBottomMenuIcon(ReaderMenuDestination.Tts), contentDescription = null, tint = Color(colors.menuContent)) },
                        colors = colors, metrics = metrics, onClick = onTts ?: return@forEachIndexed,
                    )
                    ReaderMenuDestination.Sasayaki -> ReaderMenuItem(
                        text = stringResource(R.string.sasayaki_title),
                        icon = {
                            Icon(
                                imageVector = readerBottomMenuIcon(ReaderMenuDestination.Sasayaki),
                                contentDescription = null,
                                tint = Color(colors.menuContent),
                            )
                        },
                        colors = colors,
                        metrics = metrics,
                        onClick = onSasayaki ?: return@forEachIndexed,
                    )
                }
            }
            if (quickToggles != null) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = metrics.menuItemHorizontalPaddingDp.dp),
                    color = Color(colors.menuBorder),
                )
                ReaderMenuItem(
                    text = stringResource(R.string.reader_quick_close_book),
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = Color(colors.menuContent),
                        )
                    },
                    colors = colors,
                    metrics = metrics,
                    onClick = quickToggles.onCloseBook,
                )
            }
        }
    }
}

@Composable
private fun ReaderQuickToggleSwitchRow(
    label: String,
    checked: Boolean,
    colors: ReaderChromeColors,
    metrics: ReaderBottomChromeMetrics,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = metrics.menuItemHorizontalPaddingDp.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            color = Color(colors.menuContent),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

internal fun readerBottomMenuIcon(destination: ReaderMenuDestination): ImageVector =
    when (destination) {
        ReaderMenuDestination.Display -> Icons.Rounded.Palette
        ReaderMenuDestination.ReadingSettings -> Icons.Rounded.FormatSize
        ReaderMenuDestination.GoTo -> Icons.Rounded.TravelExplore
        ReaderMenuDestination.Statistics -> Icons.AutoMirrored.Rounded.ShowChart
        ReaderMenuDestination.Tts -> Icons.Rounded.GraphicEq
        ReaderMenuDestination.Sasayaki -> Icons.Rounded.GraphicEq
    }

@Composable
private fun ReaderMenuItem(
    text: String,
    icon: @Composable () -> Unit,
    colors: ReaderChromeColors,
    metrics: ReaderBottomChromeMetrics,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                horizontal = metrics.menuItemHorizontalPaddingDp.dp,
                vertical = metrics.menuItemVerticalPaddingDp.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(metrics.menuItemSpacingDp.dp),
    ) {
        Box(
            modifier = Modifier.size(metrics.menuItemIconBoxSizeDp.dp),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Text(
            text = text,
            color = Color(colors.menuContent),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun ReaderGlassButton(
    colors: ReaderChromeColors,
    metrics: ReaderBottomChromeMetrics,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    ReaderRoundButton(
        colors = colors,
        sizeDp = metrics.buttonSizeDp,
        onClick = onClick,
        content = content,
    )
}

@Composable
private fun ReaderRoundButton(
    colors: ReaderChromeColors,
    sizeDp: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(colors.buttonContainer),
    border: BorderStroke? = BorderStroke(readerButtonBorderWidthDp(colors).dp, Color(colors.buttonBorder)),
    shadowElevationDp: Int = colors.buttonShadowElevationDp,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .size(sizeDp.dp)
            .readerChromeShadow(
                elevationDp = shadowElevationDp,
                shadowColor = Color(colors.buttonShadowColor),
                shape = CircleShape,
            )
            .readerChromeOutline(
                outlineColor = Color(colors.buttonOutline),
                shape = CircleShape,
            )
            .readerChromeInnerShadow(
                shadowColor = Color(colors.buttonInnerShadowColor),
                shape = CircleShape,
            ),
        shape = CircleShape,
        color = containerColor,
        border = border,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

private fun Modifier.readerChromeShadow(
    elevationDp: Int,
    shadowColor: Color,
    shape: Shape,
): Modifier =
    if (elevationDp <= 0) {
        this
    } else {
        dropShadow(
            shape = shape,
            shadow = Shadow(
                radius = (elevationDp * 5).dp,
                spread = 0.dp,
                color = shadowColor,
                offset = DpOffset.Zero,
            ),
        )
    }

private fun Modifier.readerChromeOutline(
    outlineColor: Color,
    shape: Shape,
): Modifier =
    if (outlineColor.alpha <= 0f) {
        this
    } else {
        border(
            width = 0.5.dp,
            color = outlineColor,
            shape = shape,
        )
    }

private fun Modifier.readerChromeInnerShadow(
    shadowColor: Color,
    shape: Shape,
): Modifier =
    if (shadowColor.alpha <= 0f) {
        this
    } else {
        innerShadow(
            shape = shape,
            shadow = Shadow(
                radius = 3.dp,
                spread = 0.dp,
                color = shadowColor,
                offset = DpOffset.Zero,
            ),
        )
    }
