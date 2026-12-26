package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Classifies the currently available window space (not hardcoded device model)
 * so the app adapts smoothly across phones, rotated phones, foldables, and tablets.
 */
enum class DeviceFormFactor {
    /** Compact phones, narrow split-screen panes, and compact-height landscape phones. */
    PHONE,

    /** Foldables, 7–8" tablets, and medium-width multi-window panes (600dp..839dp). */
    MEDIUM_TABLET,

    /** Full tablets, unfolded large displays, and desktop/DeX windows (>= 840dp). */
    TABLET
}

/**
 * Single source of truth for responsive dimensions, spacing, corner radii, grid sizing,
 * and typography scaling tailored to phones vs. tablets.
 */
@Immutable
data class AdaptiveSpec(
    val formFactor: DeviceFormFactor,
    val windowWidth: Dp,
    val windowHeight: Dp,
    val isLandscape: Boolean,
    val isCompactHeight: Boolean,
    val isTablet: Boolean,
    val textScale: Float,
    // Global spacing & cards
    val screenHorizontalPadding: Dp,
    val screenVerticalPadding: Dp,
    val sectionSpacing: Dp,
    val cardCornerRadius: Dp,
    val cardPadding: Dp,
    val headerCornerRadius: Dp,
    val headerEmblemSize: Dp,
    val headerEmblemIconSize: Dp,
    val headerIconVisualSize: Dp,
    val canvasHeaderIconVisualSize: Dp,
    // Board list screen
    val boardListMaxWidth: Dp,
    val boardGridMinCardWidth: Dp,
    val boardGridSpacing: Dp,
    val boardCoverHeight: Dp,
    val boardSearchBarHeight: Dp,
    val boardCardActionVisualSize: Dp,
    val emptyCardMaxWidth: Dp,
    // Welcome screen
    val welcomeCardMaxWidth: Dp,
    val welcomeIconSize: Dp,
    val welcomeHorizontalPadding: Dp,
    val welcomeVerticalPadding: Dp,
    // Settings screen
    val settingsMaxWidth: Dp,
    val settingsUseTwoColumns: Boolean,
    val settingsSectionPadding: Dp,
    // Canvas chrome
    val useCompactCanvasChrome: Boolean,
    val canvasHeaderMaxWidth: Dp,
    val canvasHeaderPaddingH: Dp,
    val canvasHeaderPaddingV: Dp,
    val canvasSearchWidth: Dp,
    val canvasDockCornerRadius: Dp,
    val canvasDockHorizontalPadding: Dp,
    val canvasDockVerticalPadding: Dp,
    val canvasDockItemSpacing: Dp,
    val canvasDockMinItemWidth: Dp,
    val canvasDockMinItemHeight: Dp,
    val canvasDockPrimaryTile: Dp,
    val canvasDockTile: Dp,
    val canvasDockPrimaryIcon: Dp,
    val canvasDockIcon: Dp,
    val autoFocusAvailWidthFraction: Float,
    val autoFocusAvailHeightFraction: Float,
    val autoFocusMaxScale: Float,
    // Floating music pills, dialogs & toasts
    val musicButtonVisualSize: Dp,
    val musicMuteButtonVisualSize: Dp,
    val musicButtonIconSize: Dp,
    val musicMuteIconSize: Dp,
    val musicEndMargin: Dp,
    val musicBottomMarginCompactCanvas: Dp,
    val musicBottomMarginWideCanvas: Dp,
    val dialogMaxWidth: Dp,
    val toastMaxWidth: Dp
)

/**
 * Computes responsive layout tokens strictly from available container dimensions ([widthDp] x [heightDp]).
 * Landscape phones (height < 480dp) intentionally stay in compact chrome mode so bars never crowd content.
 */
fun computeAdaptiveSpec(widthDp: Dp, heightDp: Dp): AdaptiveSpec {
    val isLandscape = widthDp > heightDp
    val isCompactHeight = heightDp < 480.dp
    val smallestDim = if (widthDp < heightDp) widthDp else heightDp
    val isTablet = smallestDim >= 600.dp

    val formFactor = when {
        widthDp >= 840.dp && !isCompactHeight -> DeviceFormFactor.TABLET
        widthDp >= 600.dp && !isCompactHeight -> DeviceFormFactor.MEDIUM_TABLET
        else -> DeviceFormFactor.PHONE
    }

    return when (formFactor) {
        DeviceFormFactor.PHONE -> AdaptiveSpec(
            formFactor = formFactor,
            windowWidth = widthDp,
            windowHeight = heightDp,
            isLandscape = isLandscape,
            isCompactHeight = isCompactHeight,
            isTablet = isTablet,
            textScale = 1.0f,
            screenHorizontalPadding = 16.dp,
            screenVerticalPadding = if (isCompactHeight) 8.dp else 10.dp,
            sectionSpacing = if (isCompactHeight) 10.dp else 14.dp,
            cardCornerRadius = 24.dp,
            cardPadding = 14.dp,
            headerCornerRadius = 26.dp,
            headerEmblemSize = 44.dp,
            headerEmblemIconSize = 24.dp,
            headerIconVisualSize = 40.dp,
            canvasHeaderIconVisualSize = 36.dp,
            boardListMaxWidth = 1080.dp,
            boardGridMinCardWidth = 270.dp,
            boardGridSpacing = 16.dp,
            boardCoverHeight = 126.dp,
            boardSearchBarHeight = 52.dp,
            boardCardActionVisualSize = 38.dp,
            emptyCardMaxWidth = 420.dp,
            welcomeCardMaxWidth = 460.dp,
            welcomeIconSize = 92.dp,
            welcomeHorizontalPadding = 28.dp,
            welcomeVerticalPadding = 34.dp,
            settingsMaxWidth = 720.dp,
            settingsUseTwoColumns = false,
            settingsSectionPadding = 18.dp,
            useCompactCanvasChrome = true,
            canvasHeaderMaxWidth = 1120.dp,
            canvasHeaderPaddingH = 12.dp,
            canvasHeaderPaddingV = if (isCompactHeight) 6.dp else 10.dp,
            canvasSearchWidth = 210.dp,
            canvasDockCornerRadius = 28.dp,
            canvasDockHorizontalPadding = 10.dp,
            canvasDockVerticalPadding = 7.dp,
            canvasDockItemSpacing = 4.dp,
            canvasDockMinItemWidth = 54.dp,
            canvasDockMinItemHeight = 58.dp,
            canvasDockPrimaryTile = 42.dp,
            canvasDockTile = 38.dp,
            canvasDockPrimaryIcon = 21.dp,
            canvasDockIcon = 19.dp,
            autoFocusAvailWidthFraction = 0.84f,
            autoFocusAvailHeightFraction = 0.64f,
            autoFocusMaxScale = 1.05f,
            musicButtonVisualSize = 44.dp,
            musicMuteButtonVisualSize = 36.dp,
            musicButtonIconSize = 21.dp,
            musicMuteIconSize = 18.dp,
            musicEndMargin = 14.dp,
            musicBottomMarginCompactCanvas = if (isCompactHeight) 12.dp else 94.dp,
            musicBottomMarginWideCanvas = 16.dp,
            dialogMaxWidth = 520.dp,
            toastMaxWidth = 320.dp
        )

        DeviceFormFactor.MEDIUM_TABLET -> AdaptiveSpec(
            formFactor = formFactor,
            windowWidth = widthDp,
            windowHeight = heightDp,
            isLandscape = isLandscape,
            isCompactHeight = isCompactHeight,
            isTablet = isTablet,
            textScale = 1.02f,
            screenHorizontalPadding = 24.dp,
            screenVerticalPadding = 14.dp,
            sectionSpacing = 18.dp,
            cardCornerRadius = 28.dp,
            cardPadding = 18.dp,
            headerCornerRadius = 28.dp,
            headerEmblemSize = 48.dp,
            headerEmblemIconSize = 26.dp,
            headerIconVisualSize = 42.dp,
            canvasHeaderIconVisualSize = 40.dp,
            boardListMaxWidth = 980.dp,
            boardGridMinCardWidth = 250.dp,
            boardGridSpacing = 18.dp,
            boardCoverHeight = 148.dp,
            boardSearchBarHeight = 54.dp,
            boardCardActionVisualSize = 40.dp,
            emptyCardMaxWidth = 480.dp,
            welcomeCardMaxWidth = 560.dp,
            welcomeIconSize = 110.dp,
            welcomeHorizontalPadding = 36.dp,
            welcomeVerticalPadding = 42.dp,
            settingsMaxWidth = 820.dp,
            settingsUseTwoColumns = false,
            settingsSectionPadding = 22.dp,
            useCompactCanvasChrome = false,
            canvasHeaderMaxWidth = 980.dp,
            canvasHeaderPaddingH = 18.dp,
            canvasHeaderPaddingV = 12.dp,
            canvasSearchWidth = 240.dp,
            canvasDockCornerRadius = 30.dp,
            canvasDockHorizontalPadding = 14.dp,
            canvasDockVerticalPadding = 9.dp,
            canvasDockItemSpacing = 8.dp,
            canvasDockMinItemWidth = 62.dp,
            canvasDockMinItemHeight = 64.dp,
            canvasDockPrimaryTile = 46.dp,
            canvasDockTile = 42.dp,
            canvasDockPrimaryIcon = 23.dp,
            canvasDockIcon = 21.dp,
            autoFocusAvailWidthFraction = 0.80f,
            autoFocusAvailHeightFraction = 0.70f,
            autoFocusMaxScale = 1.15f,
            musicButtonVisualSize = 46.dp,
            musicMuteButtonVisualSize = 40.dp,
            musicButtonIconSize = 22.dp,
            musicMuteIconSize = 19.dp,
            musicEndMargin = 20.dp,
            musicBottomMarginCompactCanvas = 96.dp,
            musicBottomMarginWideCanvas = 20.dp,
            dialogMaxWidth = 580.dp,
            toastMaxWidth = 400.dp
        )

        DeviceFormFactor.TABLET -> AdaptiveSpec(
            formFactor = formFactor,
            windowWidth = widthDp,
            windowHeight = heightDp,
            isLandscape = isLandscape,
            isCompactHeight = isCompactHeight,
            isTablet = isTablet,
            textScale = 1.05f,
            screenHorizontalPadding = 32.dp,
            screenVerticalPadding = 18.dp,
            sectionSpacing = 22.dp,
            cardCornerRadius = 32.dp,
            cardPadding = 22.dp,
            headerCornerRadius = 32.dp,
            headerEmblemSize = 54.dp,
            headerEmblemIconSize = 30.dp,
            headerIconVisualSize = 46.dp,
            canvasHeaderIconVisualSize = 42.dp,
            boardListMaxWidth = 1320.dp,
            boardGridMinCardWidth = 290.dp,
            boardGridSpacing = 22.dp,
            boardCoverHeight = 168.dp,
            boardSearchBarHeight = 58.dp,
            boardCardActionVisualSize = 42.dp,
            emptyCardMaxWidth = 540.dp,
            welcomeCardMaxWidth = 640.dp,
            welcomeIconSize = 128.dp,
            welcomeHorizontalPadding = 46.dp,
            welcomeVerticalPadding = 52.dp,
            settingsMaxWidth = 1120.dp,
            settingsUseTwoColumns = true,
            settingsSectionPadding = 24.dp,
            useCompactCanvasChrome = false,
            canvasHeaderMaxWidth = 1280.dp,
            canvasHeaderPaddingH = 24.dp,
            canvasHeaderPaddingV = 14.dp,
            canvasSearchWidth = 250.dp,
            canvasDockCornerRadius = 34.dp,
            canvasDockHorizontalPadding = 18.dp,
            canvasDockVerticalPadding = 11.dp,
            canvasDockItemSpacing = 12.dp,
            canvasDockMinItemWidth = 72.dp,
            canvasDockMinItemHeight = 72.dp,
            canvasDockPrimaryTile = 50.dp,
            canvasDockTile = 46.dp,
            canvasDockPrimaryIcon = 25.dp,
            canvasDockIcon = 23.dp,
            autoFocusAvailWidthFraction = 0.76f,
            autoFocusAvailHeightFraction = 0.74f,
            autoFocusMaxScale = 1.25f,
            musicButtonVisualSize = 50.dp,
            musicMuteButtonVisualSize = 42.dp,
            musicButtonIconSize = 24.dp,
            musicMuteIconSize = 20.dp,
            musicEndMargin = 26.dp,
            musicBottomMarginCompactCanvas = 104.dp,
            musicBottomMarginWideCanvas = 24.dp,
            dialogMaxWidth = 640.dp,
            toastMaxWidth = 460.dp
        )
    }
}

fun scaledTypography(base: Typography, scale: Float): Typography {
    if (scale == 1.0f) return base
    fun TextStyle.scaleSize(): TextStyle = copy(
        fontSize = fontSize * scale,
        lineHeight = lineHeight * scale
    )
    return base.copy(
        displaySmall = base.displaySmall.scaleSize(),
        headlineMedium = base.headlineMedium.scaleSize(),
        titleLarge = base.titleLarge.scaleSize(),
        titleMedium = base.titleMedium.scaleSize(),
        bodyLarge = base.bodyLarge.scaleSize(),
        bodyMedium = base.bodyMedium.scaleSize(),
        labelLarge = base.labelLarge.scaleSize(),
        labelMedium = base.labelMedium.scaleSize(),
        labelSmall = base.labelSmall.scaleSize()
    )
}

val LocalAdaptiveSpec = staticCompositionLocalOf {
    computeAdaptiveSpec(412.dp, 915.dp)
}
