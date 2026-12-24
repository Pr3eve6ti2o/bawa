package com.bawa.wallet.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path

/**
 * MK-3: the app's own icon set — matched outline/solid
 * pairs for the five nav tabs, plus single outline icons
 * for protocol-distinct actions. Drawn on the 24-grid at
 * 1.9 stroke (Makeover IV F0: stronger optical weight),
 * one family. Path data is Heroicons
 * (MIT, Tailwind Labs) converted mechanically from the
 * official SVGs — provenance in app/libs/ICON-
 * PROVENANCE.md, converter + sources in icon-src/ —
 * except WalletOutline, which is bespoke to this app in
 * the same geometry. All paths are painted in black;
 * colour comes from the Icon tint at the call site,
 * exactly like the Material icons they replace.
 */
object AppIcons {

    val WalletOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "WalletOutline",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(4.5f, 5.25f)
                lineTo(19.5f, 5.25f)
                arcTo(2.25f, 2.25f, 0f, false, true, 21.75f, 7.5f)
                lineTo(21.75f, 16.5f)
                arcTo(2.25f, 2.25f, 0f, false, true, 19.5f, 18.75f)
                lineTo(4.5f, 18.75f)
                arcTo(2.25f, 2.25f, 0f, false, true, 2.25f, 16.5f)
                lineTo(2.25f, 7.5f)
                arcTo(2.25f, 2.25f, 0f, false, true, 4.5f, 5.25f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(2.25f, 9.75f)
                lineTo(21.75f, 9.75f)
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(16.125f, 14.25f)
                arcTo(1.125f, 1.125f, 0f, true, false, 18.375f, 14.25f)
                arcTo(1.125f, 1.125f, 0f, true, false, 16.125f, 14.25f)
            }
        }.build()
    }

    val WalletSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "WalletSolid",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(2.273f, 5.625f)
                arcTo(4.483f, 4.483f, 0f, false, true, 5.25f, 4.5f)
                lineTo(18.75f, 4.5f)
                curveTo(19.891f, 4.5f, 20.933f, 4.925f, 21.727f, 5.625f)
                arcTo(3f, 3f, 0f, false, false, 18.75f, 3f)
                lineTo(5.25f, 3f)
                arcTo(3f, 3f, 0f, false, false, 2.273f, 5.625f)
                close()
                moveTo(2.273f, 8.625f)
                arcTo(4.483f, 4.483f, 0f, false, true, 5.25f, 7.5f)
                lineTo(18.75f, 7.5f)
                curveTo(19.891f, 7.5f, 20.933f, 7.925f, 21.727f, 8.625f)
                arcTo(3f, 3f, 0f, false, false, 18.75f, 6f)
                lineTo(5.25f, 6f)
                arcTo(3f, 3f, 0f, false, false, 2.273f, 8.625f)
                close()
                moveTo(5.25f, 9f)
                arcTo(3f, 3f, 0f, false, false, 2.25f, 12f)
                lineTo(2.25f, 18f)
                arcTo(3f, 3f, 0f, false, false, 5.25f, 21f)
                lineTo(18.75f, 21f)
                arcTo(3f, 3f, 0f, false, false, 21.75f, 18f)
                lineTo(21.75f, 12f)
                arcTo(3f, 3f, 0f, false, false, 18.75f, 9f)
                lineTo(15f, 9f)
                arcTo(0.75f, 0.75f, 0f, false, false, 14.25f, 9.75f)
                arcTo(2.25f, 2.25f, 0f, false, true, 9.75f, 9.75f)
                arcTo(0.75f, 0.75f, 0f, false, false, 9f, 9f)
                lineTo(5.25f, 9f)
                close()
            }
        }.build()
    }

    val SendOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "SendOutline",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(4.5f, 10.5f)
                lineTo(12f, 3f)
                moveTo(12f, 3f)
                lineTo(19.5f, 10.5f)
                moveTo(12f, 3f)
                lineTo(12f, 21f)
            }
        }.build()
    }

    val SendSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "SendSolid",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(11.47f, 2.47f)
                arcTo(0.75f, 0.75f, 0f, false, true, 12.53f, 2.47f)
                lineTo(20.03f, 9.97f)
                arcTo(0.75f, 0.75f, 0f, true, true, 18.97f, 11.03f)
                lineTo(12.75f, 4.81f)
                lineTo(12.75f, 21f)
                arcTo(0.75f, 0.75f, 0f, false, true, 11.25f, 21f)
                lineTo(11.25f, 4.81f)
                lineTo(5.03f, 11.03f)
                arcTo(0.75f, 0.75f, 0f, true, true, 3.97f, 9.97f)
                lineTo(11.47f, 2.47f)
                close()
            }
        }.build()
    }

    val SwapOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "SwapOutline",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(7.5f, 21f)
                lineTo(3f, 16.5f)
                moveTo(3f, 16.5f)
                lineTo(7.5f, 12f)
                moveTo(3f, 16.5f)
                lineTo(16.5f, 16.5f)
                moveTo(16.5f, 3f)
                lineTo(21f, 7.5f)
                moveTo(21f, 7.5f)
                lineTo(16.5f, 12f)
                moveTo(21f, 7.5f)
                lineTo(7.5f, 7.5f)
            }
        }.build()
    }

    val SwapSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "SwapSolid",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(15.97f, 2.47f)
                arcTo(0.75f, 0.75f, 0f, false, true, 17.03f, 2.47f)
                lineTo(21.53f, 6.97f)
                arcTo(0.75f, 0.75f, 0f, false, true, 21.53f, 8.03f)
                lineTo(17.03f, 12.53f)
                arcTo(0.75f, 0.75f, 0f, true, true, 15.97f, 11.47f)
                lineTo(19.19f, 8.25f)
                lineTo(7.5f, 8.25f)
                arcTo(0.75f, 0.75f, 0f, false, true, 7.5f, 6.75f)
                lineTo(19.19f, 6.75f)
                lineTo(15.97f, 3.53f)
                arcTo(0.75f, 0.75f, 0f, false, true, 15.97f, 2.47f)
                close()
                moveTo(8.03f, 11.47f)
                arcTo(0.75f, 0.75f, 0f, false, true, 8.03f, 12.53f)
                lineTo(4.81f, 15.75f)
                lineTo(16.5f, 15.75f)
                arcTo(0.75f, 0.75f, 0f, false, true, 16.5f, 17.25f)
                lineTo(4.81f, 17.25f)
                lineTo(8.03f, 20.47f)
                arcTo(0.75f, 0.75f, 0f, true, true, 6.97f, 21.53f)
                lineTo(2.47f, 17.03f)
                arcTo(0.75f, 0.75f, 0f, false, true, 2.47f, 15.97f)
                lineTo(6.97f, 11.47f)
                arcTo(0.75f, 0.75f, 0f, false, true, 8.03f, 11.47f)
                close()
            }
        }.build()
    }

    val ReceiveOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "ReceiveOutline",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(19.5f, 13.5f)
                lineTo(12f, 21f)
                moveTo(12f, 21f)
                lineTo(4.5f, 13.5f)
                moveTo(12f, 21f)
                lineTo(12f, 3f)
            }
        }.build()
    }

    val ReceiveSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "ReceiveSolid",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(12f, 2.25f)
                arcTo(0.75f, 0.75f, 0f, false, true, 12.75f, 3f)
                lineTo(12.75f, 19.19f)
                lineTo(18.97f, 12.97f)
                arcTo(0.75f, 0.75f, 0f, true, true, 20.03f, 14.03f)
                lineTo(12.53f, 21.53f)
                arcTo(0.75f, 0.75f, 0f, false, true, 11.47f, 21.53f)
                lineTo(3.97f, 14.03f)
                arcTo(0.75f, 0.75f, 0f, true, true, 5.03f, 12.97f)
                lineTo(11.25f, 19.19f)
                lineTo(11.25f, 3f)
                arcTo(0.75f, 0.75f, 0f, false, true, 12f, 2.25f)
                close()
            }
        }.build()
    }

    val SettingsOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "SettingsOutline",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(9.594f, 3.94f)
                curveTo(9.684f, 3.398f, 10.154f, 3f, 10.704f, 3f)
                lineTo(13.297f, 3f)
                curveTo(13.847f, 3f, 14.317f, 3.398f, 14.407f, 3.94f)
                lineTo(14.62f, 5.221f)
                curveTo(14.683f, 5.595f, 14.933f, 5.907f, 15.265f, 6.091f)
                curveTo(15.339f, 6.131f, 15.412f, 6.174f, 15.485f, 6.218f)
                curveTo(15.81f, 6.414f, 16.205f, 6.475f, 16.56f, 6.342f)
                lineTo(17.777f, 5.886f)
                arcTo(1.125f, 1.125f, 0f, false, true, 19.147f, 6.376f)
                lineTo(20.443f, 8.623f)
                arcTo(1.125f, 1.125f, 0f, false, true, 20.183f, 10.054f)
                lineTo(19.18f, 10.881f)
                curveTo(18.887f, 11.122f, 18.742f, 11.494f, 18.75f, 11.873f)
                arcTo(7.723f, 7.723f, 0f, false, true, 18.75f, 12.128f)
                curveTo(18.742f, 12.506f, 18.887f, 12.878f, 19.18f, 13.119f)
                lineTo(20.184f, 13.946f)
                curveTo(20.608f, 14.296f, 20.718f, 14.901f, 20.444f, 15.376f)
                lineTo(19.146f, 17.623f)
                arcTo(1.125f, 1.125f, 0f, false, true, 17.777f, 18.114f)
                lineTo(16.56f, 17.658f)
                curveTo(16.205f, 17.525f, 15.81f, 17.586f, 15.484f, 17.782f)
                arcTo(6.47f, 6.47f, 0f, false, true, 15.264f, 17.91f)
                curveTo(14.933f, 18.093f, 14.683f, 18.405f, 14.62f, 18.779f)
                lineTo(14.407f, 20.06f)
                curveTo(14.317f, 20.603f, 13.847f, 21f, 13.297f, 21f)
                lineTo(10.703f, 21f)
                curveTo(10.153f, 21f, 9.684f, 20.602f, 9.593f, 20.06f)
                lineTo(9.38f, 18.779f)
                curveTo(9.318f, 18.405f, 9.068f, 18.093f, 8.736f, 17.909f)
                arcTo(6.52f, 6.52f, 0f, false, true, 8.516f, 17.782f)
                curveTo(8.191f, 17.586f, 7.796f, 17.525f, 7.44f, 17.658f)
                lineTo(6.223f, 18.114f)
                arcTo(1.125f, 1.125f, 0f, false, true, 4.854f, 17.624f)
                lineTo(3.557f, 15.377f)
                arcTo(1.125f, 1.125f, 0f, false, true, 3.817f, 13.946f)
                lineTo(4.821f, 13.119f)
                curveTo(5.113f, 12.879f, 5.258f, 12.506f, 5.251f, 12.128f)
                arcTo(6.932f, 6.932f, 0f, false, true, 5.251f, 11.873f)
                curveTo(5.258f, 11.493f, 5.113f, 11.122f, 4.821f, 10.881f)
                lineTo(3.817f, 10.054f)
                arcTo(1.125f, 1.125f, 0f, false, true, 3.557f, 8.624f)
                lineTo(4.854f, 6.377f)
                arcTo(1.125f, 1.125f, 0f, false, true, 6.224f, 5.886f)
                lineTo(7.44f, 6.342f)
                curveTo(7.796f, 6.475f, 8.191f, 6.414f, 8.516f, 6.218f)
                curveTo(8.588f, 6.174f, 8.662f, 6.132f, 8.736f, 6.09f)
                curveTo(9.068f, 5.907f, 9.318f, 5.595f, 9.38f, 5.221f)
                lineTo(9.594f, 3.941f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(15f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                arcTo(3f, 3f, 0f, false, true, 15f, 12f)
                close()
            }
        }.build()
    }

    val SettingsSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "SettingsSolid",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(11.078f, 2.25f)
                curveTo(10.161f, 2.25f, 9.379f, 2.913f, 9.228f, 3.817f)
                lineTo(9.05f, 4.889f)
                curveTo(9.03f, 5.009f, 8.935f, 5.149f, 8.753f, 5.237f)
                arcTo(7.493f, 7.493f, 0f, false, false, 7.767f, 5.807f)
                curveTo(7.601f, 5.922f, 7.433f, 5.933f, 7.317f, 5.89f)
                lineTo(6.3f, 5.508f)
                arcTo(1.875f, 1.875f, 0f, false, false, 4.018f, 6.327f)
                lineTo(3.096f, 7.924f)
                arcTo(1.875f, 1.875f, 0f, false, false, 3.528f, 10.309f)
                lineTo(4.368f, 11.001f)
                curveTo(4.463f, 11.079f, 4.538f, 11.23f, 4.522f, 11.431f)
                arcTo(7.598f, 7.598f, 0f, false, false, 4.522f, 12.57f)
                curveTo(4.537f, 12.77f, 4.463f, 12.922f, 4.369f, 13f)
                lineTo(3.528f, 13.692f)
                arcTo(1.875f, 1.875f, 0f, false, false, 3.096f, 16.077f)
                lineTo(4.018f, 17.674f)
                arcTo(1.875f, 1.875f, 0f, false, false, 6.3f, 18.492f)
                lineTo(7.319f, 18.11f)
                curveTo(7.434f, 18.067f, 7.602f, 18.079f, 7.769f, 18.192f)
                curveTo(8.081f, 18.406f, 8.41f, 18.597f, 8.754f, 18.762f)
                curveTo(8.936f, 18.85f, 9.031f, 18.99f, 9.051f, 19.112f)
                lineTo(9.229f, 20.183f)
                curveTo(9.38f, 21.087f, 10.162f, 21.75f, 11.079f, 21.75f)
                lineTo(12.923f, 21.75f)
                curveTo(13.839f, 21.75f, 14.622f, 21.087f, 14.773f, 20.183f)
                lineTo(14.951f, 19.111f)
                curveTo(14.971f, 18.991f, 15.065f, 18.851f, 15.248f, 18.762f)
                curveTo(15.592f, 18.597f, 15.921f, 18.406f, 16.233f, 18.192f)
                curveTo(16.4f, 18.078f, 16.568f, 18.067f, 16.683f, 18.11f)
                lineTo(17.703f, 18.492f)
                arcTo(1.875f, 1.875f, 0f, false, false, 19.983f, 17.673f)
                lineTo(20.906f, 16.076f)
                arcTo(1.875f, 1.875f, 0f, false, false, 20.474f, 13.691f)
                lineTo(19.634f, 12.999f)
                curveTo(19.539f, 12.921f, 19.464f, 12.77f, 19.48f, 12.569f)
                arcTo(7.614f, 7.614f, 0f, false, false, 19.48f, 11.43f)
                curveTo(19.464f, 11.23f, 19.539f, 11.078f, 19.633f, 11f)
                lineTo(20.473f, 10.308f)
                curveTo(21.181f, 9.726f, 21.364f, 8.718f, 20.906f, 7.923f)
                lineTo(19.984f, 6.326f)
                arcTo(1.875f, 1.875f, 0f, false, false, 17.702f, 5.508f)
                lineTo(16.682f, 5.89f)
                curveTo(16.568f, 5.933f, 16.4f, 5.921f, 16.233f, 5.807f)
                arcTo(7.49f, 7.49f, 0f, false, false, 15.248f, 5.237f)
                curveTo(15.065f, 5.15f, 14.971f, 5.01f, 14.951f, 4.889f)
                lineTo(14.772f, 3.817f)
                arcTo(1.875f, 1.875f, 0f, false, false, 12.922f, 2.25f)
                lineTo(11.079f, 2.25f)
                close()
                moveTo(12f, 15.75f)
                arcTo(3.75f, 3.75f, 0f, true, false, 12f, 8.25f)
                arcTo(3.75f, 3.75f, 0f, false, false, 12f, 15.75f)
                close()
            }
        }.build()
    }

    val ShieldCheck: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "ShieldCheck",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(9f, 12.75f)
                lineTo(11.25f, 15f)
                lineTo(15f, 9.75f)
                moveTo(12f, 2.714f)
                arcTo(11.959f, 11.959f, 0f, false, true, 3.598f, 6f)
                arcTo(11.99f, 11.99f, 0f, false, false, 3f, 9.749f)
                curveTo(3f, 15.341f, 6.824f, 20.039f, 12f, 21.372f)
                curveTo(17.176f, 20.04f, 21f, 15.342f, 21f, 9.75f)
                curveTo(21f, 8.44f, 20.79f, 7.179f, 20.402f, 5.999f)
                lineTo(20.25f, 5.999f)
                curveTo(17.054f, 5.999f, 14.15f, 4.751f, 12f, 2.714f)
                close()
            }
        }.build()
    }

    val QrCode: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "QrCode",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(3.75f, 4.875f)
                curveTo(3.75f, 4.254f, 4.254f, 3.75f, 4.875f, 3.75f)
                lineTo(9.375f, 3.75f)
                curveTo(9.996f, 3.75f, 10.5f, 4.254f, 10.5f, 4.875f)
                lineTo(10.5f, 9.375f)
                curveTo(10.5f, 9.996f, 9.996f, 10.5f, 9.375f, 10.5f)
                lineTo(4.875f, 10.5f)
                arcTo(1.125f, 1.125f, 0f, false, true, 3.75f, 9.375f)
                lineTo(3.75f, 4.875f)
                close()
                moveTo(3.75f, 14.625f)
                curveTo(3.75f, 14.004f, 4.254f, 13.5f, 4.875f, 13.5f)
                lineTo(9.375f, 13.5f)
                curveTo(9.996f, 13.5f, 10.5f, 14.004f, 10.5f, 14.625f)
                lineTo(10.5f, 19.125f)
                curveTo(10.5f, 19.746f, 9.996f, 20.25f, 9.375f, 20.25f)
                lineTo(4.875f, 20.25f)
                arcTo(1.125f, 1.125f, 0f, false, true, 3.75f, 19.125f)
                lineTo(3.75f, 14.625f)
                close()
                moveTo(13.5f, 4.875f)
                curveTo(13.5f, 4.254f, 14.004f, 3.75f, 14.625f, 3.75f)
                lineTo(19.125f, 3.75f)
                curveTo(19.746f, 3.75f, 20.25f, 4.254f, 20.25f, 4.875f)
                lineTo(20.25f, 9.375f)
                curveTo(20.25f, 9.996f, 19.746f, 10.5f, 19.125f, 10.5f)
                lineTo(14.625f, 10.5f)
                arcTo(1.125f, 1.125f, 0f, false, true, 13.5f, 9.375f)
                lineTo(13.5f, 4.875f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(6.75f, 6.75f)
                lineTo(7.5f, 6.75f)
                lineTo(7.5f, 7.5f)
                lineTo(6.75f, 7.5f)
                lineTo(6.75f, 6.75f)
                close()
                moveTo(6.75f, 16.5f)
                lineTo(7.5f, 16.5f)
                lineTo(7.5f, 17.25f)
                lineTo(6.75f, 17.25f)
                lineTo(6.75f, 16.5f)
                close()
                moveTo(16.5f, 6.75f)
                lineTo(17.25f, 6.75f)
                lineTo(17.25f, 7.5f)
                lineTo(16.5f, 7.5f)
                lineTo(16.5f, 6.75f)
                close()
                moveTo(13.5f, 13.5f)
                lineTo(14.25f, 13.5f)
                lineTo(14.25f, 14.25f)
                lineTo(13.5f, 14.25f)
                lineTo(13.5f, 13.5f)
                close()
                moveTo(13.5f, 19.5f)
                lineTo(14.25f, 19.5f)
                lineTo(14.25f, 20.25f)
                lineTo(13.5f, 20.25f)
                lineTo(13.5f, 19.5f)
                close()
                moveTo(19.5f, 13.5f)
                lineTo(20.25f, 13.5f)
                lineTo(20.25f, 14.25f)
                lineTo(19.5f, 14.25f)
                lineTo(19.5f, 13.5f)
                close()
                moveTo(19.5f, 19.5f)
                lineTo(20.25f, 19.5f)
                lineTo(20.25f, 20.25f)
                lineTo(19.5f, 20.25f)
                lineTo(19.5f, 19.5f)
                close()
                moveTo(16.5f, 16.5f)
                lineTo(17.25f, 16.5f)
                lineTo(17.25f, 17.25f)
                lineTo(16.5f, 17.25f)
                lineTo(16.5f, 16.5f)
                close()
            }
        }.build()
    }

    val Bolt: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "Bolt",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(3.75f, 13.5f)
                lineTo(14.25f, 2.25f)
                lineTo(12f, 10.5f)
                lineTo(20.25f, 10.5f)
                lineTo(9.75f, 21.75f)
                lineTo(12f, 13.5f)
                lineTo(3.75f, 13.5f)
                close()
            }
        }.build()
    }

    val Eye: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "Eye",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(2.036f, 12.322f)
                arcTo(1.012f, 1.012f, 0f, false, true, 2.036f, 11.683f)
                curveTo(3.423f, 7.51f, 7.36f, 4.5f, 12f, 4.5f)
                curveTo(16.638f, 4.5f, 20.573f, 7.507f, 21.963f, 11.678f)
                curveTo(22.033f, 11.885f, 22.033f, 12.109f, 21.963f, 12.317f)
                curveTo(20.577f, 16.49f, 16.64f, 19.5f, 12f, 19.5f)
                curveTo(7.362f, 19.5f, 3.427f, 16.493f, 2.037f, 12.322f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(15f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                arcTo(3f, 3f, 0f, false, true, 15f, 12f)
                close()
            }
        }.build()
    }

    val Key: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "Key",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(15.75f, 5.25f)
                arcTo(3f, 3f, 0f, false, true, 18.75f, 8.25f)
                moveTo(21.75f, 8.25f)
                arcTo(6f, 6f, 0f, false, true, 14.721f, 14.162f)
                curveTo(14.158f, 14.065f, 13.562f, 14.188f, 13.158f, 14.592f)
                lineTo(10.5f, 17.25f)
                lineTo(8.25f, 17.25f)
                lineTo(8.25f, 19.5f)
                lineTo(6f, 19.5f)
                lineTo(6f, 21.75f)
                lineTo(2.25f, 21.75f)
                lineTo(2.25f, 18.932f)
                curveTo(2.25f, 18.335f, 2.487f, 17.762f, 2.909f, 17.341f)
                lineTo(9.408f, 10.842f)
                curveTo(9.812f, 10.438f, 9.935f, 9.842f, 9.838f, 9.279f)
                arcTo(6f, 6f, 0f, true, true, 21.75f, 8.25f)
                close()
            }
        }.build()
    }

    val Clock: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "Clock",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(12f, 6f)
                lineTo(12f, 12f)
                lineTo(16.5f, 12f)
                moveTo(21f, 12f)
                arcTo(9f, 9f, 0f, true, true, 3f, 12f)
                arcTo(9f, 9f, 0f, false, true, 21f, 12f)
                close()
            }
        }.build()
    }

    val Collectibles: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "Collectibles",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(3.75f, 6f)
                arcTo(2.25f, 2.25f, 0f, false, true, 6f, 3.75f)
                lineTo(8.25f, 3.75f)
                arcTo(2.25f, 2.25f, 0f, false, true, 10.5f, 6f)
                lineTo(10.5f, 8.25f)
                arcTo(2.25f, 2.25f, 0f, false, true, 8.25f, 10.5f)
                lineTo(6f, 10.5f)
                arcTo(2.25f, 2.25f, 0f, false, true, 3.75f, 8.25f)
                lineTo(3.75f, 6f)
                close()
                moveTo(3.75f, 15.75f)
                arcTo(2.25f, 2.25f, 0f, false, true, 6f, 13.5f)
                lineTo(8.25f, 13.5f)
                arcTo(2.25f, 2.25f, 0f, false, true, 10.5f, 15.75f)
                lineTo(10.5f, 18f)
                arcTo(2.25f, 2.25f, 0f, false, true, 8.25f, 20.25f)
                lineTo(6f, 20.25f)
                arcTo(2.25f, 2.25f, 0f, false, true, 3.75f, 18f)
                lineTo(3.75f, 15.75f)
                close()
                moveTo(13.5f, 6f)
                arcTo(2.25f, 2.25f, 0f, false, true, 15.75f, 3.75f)
                lineTo(18f, 3.75f)
                arcTo(2.25f, 2.25f, 0f, false, true, 20.25f, 6f)
                lineTo(20.25f, 8.25f)
                arcTo(2.25f, 2.25f, 0f, false, true, 18f, 10.5f)
                lineTo(15.75f, 10.5f)
                arcTo(2.25f, 2.25f, 0f, false, true, 13.5f, 8.25f)
                lineTo(13.5f, 6f)
                close()
                moveTo(13.5f, 15.75f)
                arcTo(2.25f, 2.25f, 0f, false, true, 15.75f, 13.5f)
                lineTo(18f, 13.5f)
                arcTo(2.25f, 2.25f, 0f, false, true, 20.25f, 15.75f)
                lineTo(20.25f, 18f)
                arcTo(2.25f, 2.25f, 0f, false, true, 18f, 20.25f)
                lineTo(15.75f, 20.25f)
                arcTo(2.25f, 2.25f, 0f, false, true, 13.5f, 18f)
                lineTo(13.5f, 15.75f)
                close()
            }
        }.build()
    }

    val ChartBar: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "ChartBar",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(3f, 13.125f)
                curveTo(3f, 12.504f, 3.504f, 12f, 4.125f, 12f)
                lineTo(6.375f, 12f)
                curveTo(6.996f, 12f, 7.5f, 12.504f, 7.5f, 13.125f)
                lineTo(7.5f, 19.875f)
                curveTo(7.5f, 20.496f, 6.996f, 21f, 6.375f, 21f)
                lineTo(4.125f, 21f)
                arcTo(1.125f, 1.125f, 0f, false, true, 3f, 19.875f)
                lineTo(3f, 13.125f)
                close()
                moveTo(9.75f, 8.625f)
                curveTo(9.75f, 8.004f, 10.254f, 7.5f, 10.875f, 7.5f)
                lineTo(13.125f, 7.5f)
                curveTo(13.746f, 7.5f, 14.25f, 8.004f, 14.25f, 8.625f)
                lineTo(14.25f, 19.875f)
                curveTo(14.25f, 20.496f, 13.746f, 21f, 13.125f, 21f)
                lineTo(10.875f, 21f)
                arcTo(1.125f, 1.125f, 0f, false, true, 9.75f, 19.875f)
                lineTo(9.75f, 8.625f)
                close()
                moveTo(16.5f, 4.125f)
                curveTo(16.5f, 3.504f, 17.004f, 3f, 17.625f, 3f)
                lineTo(19.875f, 3f)
                curveTo(20.496f, 3f, 21f, 3.504f, 21f, 4.125f)
                lineTo(21f, 19.875f)
                curveTo(21f, 20.496f, 20.496f, 21f, 19.875f, 21f)
                lineTo(17.625f, 21f)
                arcTo(1.125f, 1.125f, 0f, false, true, 16.5f, 19.875f)
                lineTo(16.5f, 4.125f)
                close()
            }
        }.build()
    }

    val Users: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "Users",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(15f, 19.128f)
                arcTo(9.38f, 9.38f, 0f, false, false, 17.625f, 19.5f)
                arcTo(9.337f, 9.337f, 0f, false, false, 21.746f, 18.548f)
                arcTo(4.125f, 4.125f, 0f, false, false, 14.213f, 16.055f)
                moveTo(15f, 19.128f)
                lineTo(15f, 19.125f)
                curveTo(15f, 18.012f, 14.715f, 16.965f, 14.214f, 16.055f)
                moveTo(15f, 19.128f)
                lineTo(15f, 19.234f)
                arcTo(12.318f, 12.318f, 0f, false, true, 8.624f, 21f)
                curveTo(6.293f, 21f, 4.112f, 20.355f, 2.25f, 19.234f)
                lineTo(2.249f, 19.125f)
                arcTo(6.375f, 6.375f, 0f, false, true, 14.213f, 16.055f)
                moveTo(12f, 6.375f)
                arcTo(3.375f, 3.375f, 0f, true, true, 5.25f, 6.375f)
                arcTo(3.375f, 3.375f, 0f, false, true, 12f, 6.375f)
                close()
                moveTo(20.25f, 8.625f)
                arcTo(2.625f, 2.625f, 0f, true, true, 15f, 8.625f)
                arcTo(2.625f, 2.625f, 0f, false, true, 20.25f, 8.625f)
                close()
            }
        }.build()
    }

    val CheckBadge: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "CheckBadge",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(9f, 12.75f)
                lineTo(11.25f, 15f)
                lineTo(15f, 9.75f)
                moveTo(21f, 12f)
                curveTo(21f, 13.268f, 20.37f, 14.39f, 19.407f, 15.068f)
                arcTo(3.745f, 3.745f, 0f, false, true, 18.364f, 18.364f)
                arcTo(3.745f, 3.745f, 0f, false, true, 15.068f, 19.407f)
                arcTo(3.745f, 3.745f, 0f, false, true, 12f, 21f)
                curveTo(10.732f, 21f, 9.61f, 20.37f, 8.932f, 19.407f)
                arcTo(3.746f, 3.746f, 0f, false, true, 5.636f, 18.364f)
                arcTo(3.745f, 3.745f, 0f, false, true, 4.593f, 15.068f)
                arcTo(3.745f, 3.745f, 0f, false, true, 3f, 12f)
                curveTo(3f, 10.732f, 3.63f, 9.61f, 4.593f, 8.932f)
                arcTo(3.745f, 3.745f, 0f, false, true, 5.636f, 5.636f)
                arcTo(3.746f, 3.746f, 0f, false, true, 8.932f, 4.593f)
                arcTo(3.746f, 3.746f, 0f, false, true, 12f, 3f)
                curveTo(13.268f, 3f, 14.39f, 3.63f, 15.068f, 4.593f)
                arcTo(3.746f, 3.746f, 0f, false, true, 18.364f, 5.636f)
                arcTo(3.746f, 3.746f, 0f, false, true, 19.407f, 8.932f)
                arcTo(3.745f, 3.745f, 0f, false, true, 21f, 12f)
                close()
            }
        }.build()
    }

    // RSRCH-232/239 pair completion (11 Dec 2026): every
    // glyph now has an outline/solid pair. Existing
    // singleton names stay as the outline weight (call
    // sites unchanged); *Solid is the filled weight.
    // Six hub glyphs replace Material icons in Settings.
    private fun solidIcon(
        name: String,
        evenOdd: Boolean = false,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name, defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph, defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
        viewportWidth = 24f, viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
            pathBuilder = block,
        )
    }.build()

    private fun outlineIcon(
        name: String,
        // D2: per-glyph stroke — Refresh read thin at 24dp
        // (B3 remain); it alone takes 2.0, family stays 1.5.
        strokeWidth: Float = 1.9f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name, defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph, defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
        viewportWidth = 24f, viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black), strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero, pathBuilder = block,
        )
    }.build()

    val ShieldCheckSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("ShieldCheckSolid", evenOdd = true) {
            moveTo(12f, 2.7f); curveTo(9f, 4.8f, 6f, 6f, 3.6f, 6f)
            curveTo(3.2f, 7.2f, 3f, 8.4f, 3f, 9.7f)
            curveTo(3f, 15.3f, 6.8f, 20f, 12f, 21.4f)
            curveTo(17.2f, 20f, 21f, 15.3f, 21f, 9.7f)
            curveTo(21f, 8.4f, 20.8f, 7.2f, 20.4f, 6f)
            curveTo(18f, 6f, 15f, 4.8f, 12f, 2.7f); close()
            moveTo(8.6f, 12.4f); lineTo(11f, 14.8f); lineTo(15.4f, 9.4f)
            lineTo(16.6f, 10.6f); lineTo(11f, 17.2f); lineTo(7.4f, 13.6f); close()
        }
    }
    val QrCodeSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("QrCodeSolid") {
            moveTo(3.75f, 3.75f); lineTo(10.5f, 3.75f); lineTo(10.5f, 10.5f); lineTo(3.75f, 10.5f); close()
            moveTo(13.5f, 3.75f); lineTo(20.25f, 3.75f); lineTo(20.25f, 10.5f); lineTo(13.5f, 10.5f); close()
            moveTo(3.75f, 13.5f); lineTo(10.5f, 13.5f); lineTo(10.5f, 20.25f); lineTo(3.75f, 20.25f); close()
            moveTo(13.5f, 13.5f); lineTo(16.5f, 13.5f); lineTo(16.5f, 16.5f); lineTo(13.5f, 16.5f); close()
            moveTo(17.25f, 17.25f); lineTo(20.25f, 17.25f); lineTo(20.25f, 20.25f); lineTo(17.25f, 20.25f); close()
        }
    }
    val BoltSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("BoltSolid") {
            moveTo(3.75f, 13.5f); lineTo(14.25f, 2.25f); lineTo(12f, 10.5f)
            lineTo(20.25f, 10.5f); lineTo(9.75f, 21.75f); lineTo(12f, 13.5f); close()
        }
    }
    val EyeSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("EyeSolid", evenOdd = true) {
            moveTo(2f, 12f); curveTo(4.5f, 7f, 8f, 4.5f, 12f, 4.5f)
            curveTo(16f, 4.5f, 19.5f, 7f, 22f, 12f)
            curveTo(19.5f, 17f, 16f, 19.5f, 12f, 19.5f)
            curveTo(8f, 19.5f, 4.5f, 17f, 2f, 12f); close()
            moveTo(15f, 12f); arcTo(3f, 3f, 0f, true, false, 9f, 12f)
            arcTo(3f, 3f, 0f, true, false, 15f, 12f); close()
        }
    }
    val KeySolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("KeySolid", evenOdd = true) {
            moveTo(14.25f, 9.75f); arcTo(6.75f, 6.75f, 0f, true, false, 0.75f, 9.75f)
            arcTo(6.75f, 6.75f, 0f, true, false, 14.25f, 9.75f); close()
            moveTo(11.25f, 9.75f); arcTo(3.75f, 3.75f, 0f, true, false, 3.75f, 9.75f)
            arcTo(3.75f, 3.75f, 0f, true, false, 11.25f, 9.75f); close()
            moveTo(12.75f, 11.25f); lineTo(21.75f, 20.25f); lineTo(19.5f, 22.5f)
            lineTo(17.25f, 20.25f); lineTo(15f, 22.5f); lineTo(12.75f, 20.25f)
            lineTo(10.5f, 18f); close()
        }
    }
    val ClockSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("ClockSolid", evenOdd = true) {
            moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, false, 3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 21f, 12f); close()
            moveTo(11.25f, 6f); lineTo(12.75f, 6f); lineTo(12.75f, 12.75f)
            lineTo(16.5f, 15f); lineTo(15.75f, 16.5f); lineTo(11.25f, 13.5f); close()
        }
    }
    val CollectiblesSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("CollectiblesSolid") {
            moveTo(3.75f, 4.5f); lineTo(10.5f, 4.5f); lineTo(10.5f, 11.25f); lineTo(3.75f, 11.25f); close()
            moveTo(13.5f, 4.5f); lineTo(20.25f, 4.5f); lineTo(20.25f, 11.25f); lineTo(13.5f, 11.25f); close()
            moveTo(3.75f, 12.75f); lineTo(10.5f, 12.75f); lineTo(10.5f, 19.5f); lineTo(3.75f, 19.5f); close()
            moveTo(13.5f, 12.75f); lineTo(20.25f, 12.75f); lineTo(20.25f, 19.5f); lineTo(13.5f, 19.5f); close()
        }
    }
    val ChartBarSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("ChartBarSolid") {
            moveTo(3f, 13.125f); lineTo(7.5f, 13.125f); lineTo(7.5f, 21f); lineTo(3f, 21f); close()
            moveTo(9.75f, 8.625f); lineTo(14.25f, 8.625f); lineTo(14.25f, 21f); lineTo(9.75f, 21f); close()
            moveTo(16.5f, 4.125f); lineTo(21f, 4.125f); lineTo(21f, 21f); lineTo(16.5f, 21f); close()
        }
    }
    val UsersSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("UsersSolid") {
            moveTo(12f, 3.75f); arcTo(3.75f, 3.75f, 0f, true, false, 12f, 11.25f)
            arcTo(3.75f, 3.75f, 0f, true, false, 12f, 3.75f); close()
            moveTo(4.5f, 20.25f); curveTo(4.5f, 15.75f, 7.9f, 13.5f, 12f, 13.5f)
            curveTo(16.1f, 13.5f, 19.5f, 15.75f, 19.5f, 20.25f); close()
        }
    }
    val CheckBadgeSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("CheckBadgeSolid", evenOdd = true) {
            moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, false, 3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 21f, 12f); close()
            moveTo(8.6f, 12.4f); lineTo(11f, 14.8f); lineTo(15.4f, 9.4f)
            lineTo(16.6f, 10.6f); lineTo(11f, 17.2f); lineTo(7.4f, 13.6f); close()
        }
    }
    val LinkOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        outlineIcon("LinkOutline") {
            moveTo(9.75f, 14.25f); lineTo(14.25f, 9.75f)
            moveTo(11.25f, 6.75f); lineTo(13.5f, 4.5f)
            arcTo(4.24f, 4.24f, 0f, false, true, 19.5f, 10.5f); lineTo(17.25f, 12.75f)
            moveTo(12.75f, 17.25f); lineTo(10.5f, 19.5f)
            arcTo(4.24f, 4.24f, 0f, false, true, 4.5f, 13.5f); lineTo(6.75f, 11.25f)
        }
    }
    val LinkSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("LinkSolid") {
            moveTo(8.7f, 15.3f); lineTo(15.3f, 8.7f); lineTo(16.8f, 10.2f); lineTo(10.2f, 16.8f); close()
            moveTo(12.2f, 5.7f); lineTo(14.6f, 3.3f); arcTo(4.95f, 4.95f, 0f, false, true, 21.6f, 10.3f)
            lineTo(19.2f, 12.7f); lineTo(17.7f, 11.2f); lineTo(19.5f, 9.4f)
            arcTo(2.83f, 2.83f, 0f, false, false, 15.5f, 5.4f); lineTo(13.7f, 7.2f); close()
            moveTo(11.8f, 18.3f); lineTo(9.4f, 20.7f); arcTo(4.95f, 4.95f, 0f, false, true, 2.4f, 13.7f)
            lineTo(4.8f, 11.3f); lineTo(6.3f, 12.8f); lineTo(4.5f, 14.6f)
            arcTo(2.83f, 2.83f, 0f, false, false, 8.5f, 18.6f); lineTo(10.3f, 16.8f); close()
        }
    }
    val ExploreOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        outlineIcon("ExploreOutline") {
            moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, false, 3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 21f, 12f); close()
            moveTo(15.75f, 8.25f); lineTo(13.5f, 13.5f); lineTo(8.25f, 15.75f); lineTo(10.5f, 10.5f); close()
        }
    }
    val ExploreSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("ExploreSolid", evenOdd = true) {
            moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, false, 3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 21f, 12f); close()
            moveTo(15.75f, 8.25f); lineTo(13.5f, 13.5f); lineTo(8.25f, 15.75f); lineTo(10.5f, 10.5f); close()
        }
    }
    // D11: ring at family 1.5, dots at 3.0 (the solid
    // pair's dot size) — one path forced one stroke, so
    // the Appearance dots read as pinpricks (smiley face)
    // in the Settings hub disc.
    val PaletteOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "PaletteOutline",
            defaultWidth = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            defaultHeight = com.bawa.wallet.ui.theme.SizeTokens.IconGlyph,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, false, 3f, 12f)
                arcTo(9f, 9f, 0f, true, false, 21f, 12f); close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 3.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(7.5f, 10.5f); lineTo(7.5f, 10.51f)
                moveTo(12f, 7.5f); lineTo(12f, 7.51f)
                moveTo(16.5f, 10.5f); lineTo(16.5f, 10.51f)
            }
        }.build()
    }
    val PaletteSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("PaletteSolid", evenOdd = true) {
            moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, false, 3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 21f, 12f); close()
            moveTo(9f, 10.5f); arcTo(1.5f, 1.5f, 0f, true, false, 6f, 10.5f)
            arcTo(1.5f, 1.5f, 0f, true, false, 9f, 10.5f); close()
            moveTo(13.5f, 7.5f); arcTo(1.5f, 1.5f, 0f, true, false, 10.5f, 7.5f)
            arcTo(1.5f, 1.5f, 0f, true, false, 13.5f, 7.5f); close()
            moveTo(18f, 10.5f); arcTo(1.5f, 1.5f, 0f, true, false, 15f, 10.5f)
            arcTo(1.5f, 1.5f, 0f, true, false, 18f, 10.5f); close()
        }
    }
    val CurrencyOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        outlineIcon("CurrencyOutline") {
            moveTo(12f, 2.25f); lineTo(12f, 21.75f)
            moveTo(16.5f, 6f); curveTo(15.4f, 4.9f, 13.8f, 4.5f, 12f, 4.5f)
            curveTo(9.2f, 4.5f, 7.5f, 6.1f, 7.5f, 8.25f)
            curveTo(7.5f, 12.75f, 16.5f, 11.25f, 16.5f, 15.75f)
            curveTo(16.5f, 17.9f, 14.8f, 19.5f, 12f, 19.5f)
            curveTo(10.2f, 19.5f, 8.6f, 19.1f, 7.5f, 18f)
        }
    }
    val CurrencySolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("CurrencySolid") {
            moveTo(11.25f, 2.25f); lineTo(12.75f, 2.25f); lineTo(12.75f, 3.75f)
            curveTo(14.4f, 3.9f, 15.9f, 4.5f, 17.1f, 5.6f); lineTo(15.9f, 7.1f)
            curveTo(14.9f, 6.1f, 13.6f, 5.6f, 12f, 5.6f)
            curveTo(10.1f, 5.6f, 8.6f, 6.7f, 8.6f, 8.3f)
            curveTo(8.6f, 11.2f, 17.6f, 10.4f, 17.6f, 15.7f)
            curveTo(17.6f, 18.1f, 15.5f, 20f, 12.75f, 20.3f)
            lineTo(12.75f, 21.75f); lineTo(11.25f, 21.75f); lineTo(11.25f, 20.2f)
            curveTo(9.6f, 20f, 8.1f, 19.3f, 6.9f, 18.2f); lineTo(8.1f, 16.7f)
            curveTo(9.1f, 17.8f, 10.4f, 18.4f, 12f, 18.4f)
            curveTo(14f, 18.4f, 15.4f, 17.3f, 15.4f, 15.7f)
            curveTo(15.4f, 12.6f, 6.4f, 13.6f, 6.4f, 8.3f)
            curveTo(6.4f, 5.9f, 8.5f, 4.1f, 11.25f, 3.8f); close()
        }
    }
    val GlobeOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        outlineIcon("GlobeOutline") {
            moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, false, 3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 21f, 12f); close()
            moveTo(3f, 12f); lineTo(21f, 12f)
            moveTo(12f, 3f); curveTo(14.5f, 6f, 15.75f, 9f, 15.75f, 12f)
            curveTo(15.75f, 15f, 14.5f, 18f, 12f, 21f)
            curveTo(9.5f, 18f, 8.25f, 15f, 8.25f, 12f)
            curveTo(8.25f, 9f, 9.5f, 6f, 12f, 3f)
        }
    }
    val GlobeSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("GlobeSolid", evenOdd = true) {
            moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, false, 3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 21f, 12f); close()
            moveTo(4.1f, 11.25f); lineTo(19.9f, 11.25f); lineTo(19.9f, 12.75f); lineTo(4.1f, 12.75f); close()
            moveTo(12f, 3.75f); curveTo(14.2f, 6.4f, 15.3f, 9.1f, 15.5f, 12f)
            lineTo(14f, 12f); curveTo(13.8f, 9.4f, 12.9f, 6.9f, 12f, 5.2f)
            curveTo(11.1f, 6.9f, 10.2f, 9.4f, 10f, 12f); lineTo(8.5f, 12f)
            curveTo(8.7f, 9.1f, 9.8f, 6.4f, 12f, 3.75f); close()
        }
    }
    val BellOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        outlineIcon("BellOutline") {
            moveTo(6f, 16.5f); lineTo(18f, 16.5f)
            moveTo(7.5f, 16.5f); curveTo(7.5f, 11f, 7.5f, 5.25f, 12f, 5.25f)
            curveTo(16.5f, 5.25f, 16.5f, 11f, 16.5f, 16.5f)
            moveTo(10.5f, 19.5f); curveTo(11f, 20.3f, 13f, 20.3f, 13.5f, 19.5f)
            moveTo(12f, 5.25f); lineTo(12f, 3.75f)
        }
    }
    val BellSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        solidIcon("BellSolid") {
            moveTo(12f, 2.25f); arcTo(1.5f, 1.5f, 0f, true, false, 12f, 5.25f)
            arcTo(1.5f, 1.5f, 0f, true, false, 12f, 2.25f); close()
            moveTo(6f, 17.25f); curveTo(7.5f, 15.5f, 7.5f, 12f, 7.5f, 10.5f)
            curveTo(7.5f, 7f, 9.5f, 4.9f, 12f, 4.9f)
            curveTo(14.5f, 4.9f, 16.5f, 7f, 16.5f, 10.5f)
            curveTo(16.5f, 12f, 16.5f, 15.5f, 18f, 17.25f); close()
            moveTo(9.75f, 18.75f); lineTo(14.25f, 18.75f)
            curveTo(13.9f, 20.4f, 12.9f, 21.4f, 12f, 21.4f)
            curveTo(11.1f, 21.4f, 10.1f, 20.4f, 9.75f, 18.75f); close()
        }
    }

    val ChevronRightOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("ChevronRightOutline") { moveTo(9f,5.25f); lineTo(15.75f,12f); lineTo(9f,18.75f) } }
    val ChevronRightSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("ChevronRightSolid", evenOdd = false) { moveTo(8.25f,4.5f); lineTo(16.5f,12f); lineTo(8.25f,19.5f); lineTo(6.75f,18f); lineTo(13.5f,12f); lineTo(6.75f,6f); close() } }
    val ChevronLeftOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("ChevronLeftOutline") { moveTo(15f,5.25f); lineTo(8.25f,12f); lineTo(15f,18.75f) } }
    val ChevronLeftSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("ChevronLeftSolid", evenOdd = false) { moveTo(15.75f,4.5f); lineTo(7.5f,12f); lineTo(15.75f,19.5f); lineTo(17.25f,18f); lineTo(10.5f,12f); lineTo(17.25f,6f); close() } }
    val ChevronDownOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("ChevronDownOutline") { moveTo(5.25f,9f); lineTo(12f,15.75f); lineTo(18.75f,9f) } }
    val ChevronDownSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("ChevronDownSolid", evenOdd = false) { moveTo(4.5f,8.25f); lineTo(12f,16.5f); lineTo(19.5f,8.25f); lineTo(18f,6.75f); lineTo(12f,13.5f); lineTo(6f,6.75f); close() } }
    val ChevronUpOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("ChevronUpOutline") { moveTo(5.25f,15f); lineTo(12f,8.25f); lineTo(18.75f,15f) } }
    val ChevronUpSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("ChevronUpSolid", evenOdd = false) { moveTo(4.5f,15.75f); lineTo(12f,7.5f); lineTo(19.5f,15.75f); lineTo(18f,17.25f); lineTo(12f,10.5f); lineTo(6f,17.25f); close() } }
    val SearchOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("SearchOutline") { moveTo(16.5f,10.5f); arcTo(6f,6f,0f,true,false,4.5f,10.5f); arcTo(6f,6f,0f,true,false,16.5f,10.5f); close(); moveTo(15f,15f); lineTo(20.25f,20.25f) } }
    val SearchSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("SearchSolid", evenOdd = true) { moveTo(17.25f,10.5f); arcTo(6.75f,6.75f,0f,true,false,3.75f,10.5f); arcTo(6.75f,6.75f,0f,true,false,17.25f,10.5f); close(); moveTo(15.75f,10.5f); arcTo(5.25f,5.25f,0f,true,false,5.25f,10.5f); arcTo(5.25f,5.25f,0f,true,false,15.75f,10.5f); close(); moveTo(15.5f,14.2f); lineTo(21f,19.7f); lineTo(19.7f,21f); lineTo(14.2f,15.5f); close() } }
    val CloseOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("CloseOutline") { moveTo(6f,6f); lineTo(18f,18f); moveTo(18f,6f); lineTo(6f,18f) } }
    val CloseSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("CloseSolid", evenOdd = false) { moveTo(5.25f,6.75f); lineTo(6.75f,5.25f); lineTo(12f,10.5f); lineTo(17.25f,5.25f); lineTo(18.75f,6.75f); lineTo(13.5f,12f); lineTo(18.75f,17.25f); lineTo(17.25f,18.75f); lineTo(12f,13.5f); lineTo(6.75f,18.75f); lineTo(5.25f,17.25f); lineTo(10.5f,12f); close() } }
    val AddOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("AddOutline") { moveTo(12f,5.25f); lineTo(12f,18.75f); moveTo(5.25f,12f); lineTo(18.75f,12f) } }
    val AddSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("AddSolid", evenOdd = false) { moveTo(11.25f,4.5f); lineTo(12.75f,4.5f); lineTo(12.75f,11.25f); lineTo(19.5f,11.25f); lineTo(19.5f,12.75f); lineTo(12.75f,12.75f); lineTo(12.75f,19.5f); lineTo(11.25f,19.5f); lineTo(11.25f,12.75f); lineTo(4.5f,12.75f); lineTo(4.5f,11.25f); lineTo(11.25f,11.25f); close() } }
    val CheckOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("CheckOutline") { moveTo(5.25f,12.75f); lineTo(10.5f,18f); lineTo(18.75f,6.75f) } }
    val CheckSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("CheckSolid", evenOdd = false) { moveTo(4.5f,12.75f); lineTo(6f,11.25f); lineTo(10.5f,15.75f); lineTo(18f,5.25f); lineTo(19.5f,6.75f); lineTo(10.5f,18.75f); close() } }
    val CopyOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("CopyOutline") { moveTo(9f,9f); lineTo(19.5f,9f); lineTo(19.5f,19.5f); lineTo(9f,19.5f); close(); moveTo(5.25f,15f); lineTo(5.25f,5.25f); lineTo(15f,5.25f) } }
    val CopySolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("CopySolid", evenOdd = false) { moveTo(8.25f,8.25f); lineTo(20.25f,8.25f); lineTo(20.25f,20.25f); lineTo(8.25f,20.25f); close(); moveTo(15.75f,3.75f); lineTo(3.75f,3.75f); lineTo(3.75f,15.75f); lineTo(6.75f,15.75f); lineTo(6.75f,6.75f); lineTo(15.75f,6.75f); close() } }
    val PasteOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("PasteOutline") { moveTo(7.5f,5.25f); lineTo(16.5f,5.25f); lineTo(16.5f,20.25f); lineTo(7.5f,20.25f); close(); moveTo(9.75f,5.25f); arcTo(2.25f,2.25f,0f,false,true,14.25f,5.25f) } }
    val PasteSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("PasteSolid", evenOdd = true) { moveTo(6.75f,4.5f); lineTo(17.25f,4.5f); lineTo(17.25f,20.25f); lineTo(6.75f,20.25f); close(); moveTo(9.75f,7.5f); lineTo(14.25f,7.5f); lineTo(14.25f,10.5f); lineTo(9.75f,10.5f); close() } }
    // D11: arrowheads shortened + stroke 2.0 -> 1.75 — at
    // 24dp the full-length heads merged with the arcs into
    // one blob (Positions header, D9 capture).
    val RefreshOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("RefreshOutline", strokeWidth = 1.9f) { moveTo(20.25f,12f); arcTo(8.25f,8.25f,0f,false,true,12f,20.25f); arcTo(8.25f,8.25f,0f,false,true,4.6f,15.75f); moveTo(3.75f,12f); arcTo(8.25f,8.25f,0f,false,true,12f,3.75f); arcTo(8.25f,8.25f,0f,false,true,19.4f,8.25f); moveTo(19.5f,4.5f); lineTo(19.5f,8.25f); lineTo(15.75f,8.25f); moveTo(4.5f,19.5f); lineTo(4.5f,15.75f); lineTo(8.25f,15.75f) } }
    val RefreshSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("RefreshSolid", evenOdd = false) { moveTo(19.5f,3f); lineTo(21f,3f); lineTo(21f,9f); lineTo(15f,9f); lineTo(15f,7.5f); lineTo(18.2f,7.5f); arcTo(7.5f,7.5f,0f,false,false,12f,4.5f); arcTo(7.5f,7.5f,0f,false,false,4.5f,12f); lineTo(3f,12f); arcTo(9f,9f,0f,false,true,12f,3f); arcTo(9f,9f,0f,false,true,19.5f,6.2f); close(); moveTo(4.5f,21f); lineTo(3f,21f); lineTo(3f,15f); lineTo(9f,15f); lineTo(9f,16.5f); lineTo(5.8f,16.5f); arcTo(7.5f,7.5f,0f,false,false,12f,19.5f); arcTo(7.5f,7.5f,0f,false,false,19.5f,12f); lineTo(21f,12f); arcTo(9f,9f,0f,false,true,12f,21f); arcTo(9f,9f,0f,false,true,4.5f,17.8f); close() } }
    val FilterOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("FilterOutline") { moveTo(4.5f,6f); lineTo(19.5f,6f); moveTo(7.5f,12f); lineTo(16.5f,12f); moveTo(10.5f,18f); lineTo(13.5f,18f) } }
    val FilterSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("FilterSolid", evenOdd = false) { moveTo(3.75f,5.25f); lineTo(20.25f,5.25f); lineTo(20.25f,6.75f); lineTo(3.75f,6.75f); close(); moveTo(6.75f,11.25f); lineTo(17.25f,11.25f); lineTo(17.25f,12.75f); lineTo(6.75f,12.75f); close(); moveTo(9.75f,17.25f); lineTo(14.25f,17.25f); lineTo(14.25f,18.75f); lineTo(9.75f,18.75f); close() } }
    // D11: dot glyphs take a 3.0 stroke so each dot is the
    // same 3-unit disc the solid pair draws — at the family
    // 1.5 the Token More dots read half the optical weight
    // of the arrows beside them.
    val MoreVertOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("MoreVertOutline", strokeWidth = 3.0f) { moveTo(12f,5.25f); lineTo(12f,5.26f); moveTo(12f,12f); lineTo(12f,12.01f); moveTo(12f,18.75f); lineTo(12f,18.76f) } }
    val MoreVertSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("MoreVertSolid", evenOdd = false) { moveTo(13.5f,5.25f); arcTo(1.5f,1.5f,0f,true,false,10.5f,5.25f); arcTo(1.5f,1.5f,0f,true,false,13.5f,5.25f); close(); moveTo(13.5f,12f); arcTo(1.5f,1.5f,0f,true,false,10.5f,12f); arcTo(1.5f,1.5f,0f,true,false,13.5f,12f); close(); moveTo(13.5f,18.75f); arcTo(1.5f,1.5f,0f,true,false,10.5f,18.75f); arcTo(1.5f,1.5f,0f,true,false,13.5f,18.75f); close() } }
    val MoreHorizOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("MoreHorizOutline", strokeWidth = 3.0f) { moveTo(5.25f,12f); lineTo(5.26f,12f); moveTo(12f,12f); lineTo(12.01f,12f); moveTo(18.75f,12f); lineTo(18.76f,12f) } }
    val MoreHorizSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("MoreHorizSolid", evenOdd = false) { moveTo(6.75f,12f); arcTo(1.5f,1.5f,0f,true,false,3.75f,12f); arcTo(1.5f,1.5f,0f,true,false,6.75f,12f); close(); moveTo(13.5f,12f); arcTo(1.5f,1.5f,0f,true,false,10.5f,12f); arcTo(1.5f,1.5f,0f,true,false,13.5f,12f); close(); moveTo(20.25f,12f); arcTo(1.5f,1.5f,0f,true,false,17.25f,12f); arcTo(1.5f,1.5f,0f,true,false,20.25f,12f); close() } }
    val AlertOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("AlertOutline") { moveTo(12f,3.75f); lineTo(21f,19.5f); lineTo(3f,19.5f); close(); moveTo(12f,10.5f); lineTo(12f,14.25f); moveTo(12f,16.5f); lineTo(12f,16.51f) } }
    val AlertSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("AlertSolid", evenOdd = true) { moveTo(12f,3f); lineTo(22.5f,20.25f); lineTo(1.5f,20.25f); close(); moveTo(11.25f,9.75f); lineTo(12.75f,9.75f); lineTo(12.75f,14.25f); lineTo(11.25f,14.25f); close(); moveTo(13.5f,16.5f); arcTo(1.5f,1.5f,0f,true,false,10.5f,16.5f); arcTo(1.5f,1.5f,0f,true,false,13.5f,16.5f); close() } }
    val EyeOffOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("EyeOffOutline") { moveTo(4.5f,4.5f); lineTo(19.5f,19.5f); moveTo(6f,8.25f); curveTo(4.1f,9.4f,2.7f,10.9f,2f,12.3f); curveTo(3.4f,16.5f,7.4f,19.5f,12f,19.5f); curveTo(13.6f,19.5f,15.1f,19.1f,16.5f,18.4f); moveTo(9.9f,6.2f); curveTo(10.6f,5.7f,11.3f,5.5f,12f,5.5f); curveTo(16.6f,5.5f,20.6f,8.5f,22f,12.7f); curveTo(21.2f,14.3f,20.1f,15.7f,18.8f,16.9f) } }
    val EyeOffSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("EyeOffSolid", evenOdd = false) { moveTo(3.75f,3.75f); lineTo(5.25f,3.75f); lineTo(20.25f,18.75f); lineTo(20.25f,20.25f); lineTo(18.75f,20.25f); close(); moveTo(6.2f,7.4f); curveTo(4.2f,8.7f,2.7f,10.4f,1.8f,12.4f); curveTo(3.4f,16.8f,7.4f,20f,12f,20f); curveTo(13.8f,20f,15.5f,19.6f,17f,18.8f); lineTo(15.6f,17.2f); curveTo(14.5f,17.8f,13.3f,18.1f,12f,18.1f); curveTo(8.4f,18.1f,5.2f,15.9f,3.8f,12.4f); curveTo(4.5f,11f,5.5f,9.7f,6.9f,8.7f); close(); moveTo(9.6f,5.6f); curveTo(10.4f,5.2f,11.2f,5f,12f,5f); curveTo(16.6f,5f,20.6f,8.2f,22.2f,12.6f); curveTo(21.3f,14.4f,20.1f,15.9f,18.6f,17.1f); lineTo(17.2f,15.7f); curveTo(18.2f,14.9f,19.1f,13.9f,19.8f,12.6f); curveTo(18.4f,9.1f,15.2f,6.9f,12f,6.9f); curveTo(11.5f,6.9f,11f,7f,10.5f,7.2f); close() } }
    val ArrowUpOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("ArrowUpOutline") { moveTo(12f,20.25f); lineTo(12f,5.25f); moveTo(6f,11.25f); lineTo(12f,5.25f); lineTo(18f,11.25f) } }
    val ArrowUpSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("ArrowUpSolid", evenOdd = false) { moveTo(11.25f,20.25f); lineTo(12.75f,20.25f); lineTo(12.75f,7.5f); lineTo(17.25f,12f); lineTo(18.75f,10.5f); lineTo(12f,3.75f); lineTo(5.25f,10.5f); lineTo(6.75f,12f); lineTo(11.25f,7.5f); close() } }
    val ArrowDownOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("ArrowDownOutline") { moveTo(12f,3.75f); lineTo(12f,18.75f); moveTo(6f,12.75f); lineTo(12f,18.75f); lineTo(18f,12.75f) } }
    val ArrowDownSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("ArrowDownSolid", evenOdd = false) { moveTo(11.25f,3.75f); lineTo(12.75f,3.75f); lineTo(12.75f,16.5f); lineTo(17.25f,12f); lineTo(18.75f,13.5f); lineTo(12f,20.25f); lineTo(5.25f,13.5f); lineTo(6.75f,12f); lineTo(11.25f,16.5f); close() } }
    val BackspaceOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("BackspaceOutline") { moveTo(8.25f,5.25f); lineTo(20.25f,5.25f); lineTo(20.25f,18.75f); lineTo(8.25f,18.75f); lineTo(3f,12f); close(); moveTo(11.25f,9.75f); lineTo(15.75f,14.25f); moveTo(15.75f,9.75f); lineTo(11.25f,14.25f) } }
    val BackspaceSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("BackspaceSolid", evenOdd = true) { moveTo(8.25f,4.5f); lineTo(21f,4.5f); lineTo(21f,19.5f); lineTo(8.25f,19.5f); lineTo(2.25f,12f); close(); moveTo(10.5f,9f); lineTo(12f,9f); lineTo(13.5f,10.5f); lineTo(15f,9f); lineTo(16.5f,9f); lineTo(14.25f,12f); lineTo(16.5f,15f); lineTo(15f,15f); lineTo(13.5f,13.5f); lineTo(12f,15f); lineTo(10.5f,15f); lineTo(12.75f,12f); close() } }

    val ShareOutline: ImageVector by lazy(LazyThreadSafetyMode.NONE) { outlineIcon("ShareOutline") { moveTo(12f,15f); lineTo(12f,3.75f); moveTo(7.5f,7.5f); lineTo(12f,3f); lineTo(16.5f,7.5f); moveTo(5.25f,12f); lineTo(5.25f,20.25f); lineTo(18.75f,20.25f); lineTo(18.75f,12f) } }
    val ShareSolid: ImageVector by lazy(LazyThreadSafetyMode.NONE) { solidIcon("ShareSolid", evenOdd = false) { moveTo(11.25f,15f); lineTo(12.75f,15f); lineTo(12.75f,5.25f); lineTo(15.75f,8.25f); lineTo(16.8f,7.2f); lineTo(12f,2.4f); lineTo(7.2f,7.2f); lineTo(8.25f,8.25f); lineTo(11.25f,5.25f); close(); moveTo(4.5f,11.25f); lineTo(6f,11.25f); lineTo(6f,19.5f); lineTo(18f,19.5f); lineTo(18f,11.25f); lineTo(19.5f,11.25f); lineTo(19.5f,21f); lineTo(4.5f,21f); close() } }

    /** RSRCH-239 inventory: name -> (outline, solid). */
    val PAIRS: Map<String, Pair<ImageVector, ImageVector>> by lazy(LazyThreadSafetyMode.NONE) {
        mapOf(
            "wallet" to (WalletOutline to WalletSolid),
            "send" to (SendOutline to SendSolid),
            "swap" to (SwapOutline to SwapSolid),
            "receive" to (ReceiveOutline to ReceiveSolid),
            "settings" to (SettingsOutline to SettingsSolid),
            "shield-check" to (ShieldCheck to ShieldCheckSolid),
            "qr-code" to (QrCode to QrCodeSolid),
            "bolt" to (Bolt to BoltSolid),
            "eye" to (Eye to EyeSolid),
            "key" to (Key to KeySolid),
            "clock" to (Clock to ClockSolid),
            "collectibles" to (Collectibles to CollectiblesSolid),
            "chart-bar" to (ChartBar to ChartBarSolid),
            "users" to (Users to UsersSolid),
            "check-badge" to (CheckBadge to CheckBadgeSolid),
            "link" to (LinkOutline to LinkSolid),
            "explore" to (ExploreOutline to ExploreSolid),
            "palette" to (PaletteOutline to PaletteSolid),
            "currency" to (CurrencyOutline to CurrencySolid),
            "globe" to (GlobeOutline to GlobeSolid),
            "bell" to (BellOutline to BellSolid),
            "chevronright" to (ChevronRightOutline to ChevronRightSolid),
            "chevronleft" to (ChevronLeftOutline to ChevronLeftSolid),
            "chevrondown" to (ChevronDownOutline to ChevronDownSolid),
            "chevronup" to (ChevronUpOutline to ChevronUpSolid),
            "search" to (SearchOutline to SearchSolid),
            "close" to (CloseOutline to CloseSolid),
            "add" to (AddOutline to AddSolid),
            "check" to (CheckOutline to CheckSolid),
            "copy" to (CopyOutline to CopySolid),
            "paste" to (PasteOutline to PasteSolid),
            "refresh" to (RefreshOutline to RefreshSolid),
            "filter" to (FilterOutline to FilterSolid),
            "morevert" to (MoreVertOutline to MoreVertSolid),
            "alert" to (AlertOutline to AlertSolid),
            "eyeoff" to (EyeOffOutline to EyeOffSolid),
            "arrowup" to (ArrowUpOutline to ArrowUpSolid),
            "arrowdown" to (ArrowDownOutline to ArrowDownSolid),
            "backspace" to (BackspaceOutline to BackspaceSolid),
            "share" to (ShareOutline to ShareSolid),
        )
    }
}
