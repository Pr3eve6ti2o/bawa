package com.bawa.wallet.ui
import com.bawa.wallet.ui.theme.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
class RedoDensityPressedTest {
 private fun read(rel:String):String{val a=File("src/main");val b=File("app/src/main");val r=if(a.exists())a else b;return File(r,"java/com/bawa/wallet/$rel").readText()}
 @Test fun button54(){assertEquals(54f,SizeTokens.ButtonHeight.value)}
 @Test fun row64(){assertEquals(64f,SizeTokens.RowMinHeight.value)}
 @Test fun thumb68(){assertEquals(68f,SizeTokens.ThumbRowHeight.value)}
 @Test fun tokenDisc44(){assertEquals(44f,SizeTokens.TokenDisc.value)}
 @Test fun iconDisc44(){assertEquals(44f,SizeTokens.IconDisc.value)}
 @Test fun discSmall36(){assertEquals(36f,SizeTokens.DiscSmall.value)}
 @Test fun glyph26(){assertEquals(26f,SizeTokens.IconGlyph.value)}
 @Test fun glyphSmall23(){assertEquals(23f,SizeTokens.GlyphSmall.value)}
 @Test fun actionTile52(){assertEquals(52f,SizeTokens.ActionTile.value)}
 @Test fun navGlyph26(){assertEquals(26f,SizeTokens.NavGlyph.value)} // Anatomy W7a
 @Test fun segment40(){assertEquals(40f,SizeTokens.SegmentPillHeight.value)}
 @Test fun chart200(){assertEquals(200f,SizeTokens.ChartHeight.value)}
 @Test fun skeletonChart200(){assertEquals(200f,SizeTokens.SkeletonChartHeight.value)}
 @Test fun spacingSm8(){assertEquals(8f,Spacing.sm.value)}
 @Test fun spacingMd12(){assertEquals(12f,Spacing.md.value)}
 @Test fun marginHeld16(){assertEquals(16f,SizeTokens.PageMargin.value)}
 @Test fun keypadHeld48(){assertEquals(48f,SizeTokens.KeypadKeyHeight.value)}
 @Test fun gateHeld52(){assertEquals(52f,SizeTokens.GateButtonHeight.value)}
 @Test fun swapDisc52(){assertEquals(52f,SizeTokens.SwapDisc.value)}
 @Test fun swapFlip48(){assertEquals(48f,SizeTokens.SwapFlip.value)}
 @Test fun swapRadius24(){assertEquals(24f,SizeTokens.SwapCardRadius.value)}
 @Test fun headline36(){assertTrue(read("ui/theme/Theme.kt").contains("fontSize = 36.sp, lineHeight = 42.sp"))}
 @Test fun body16(){assertTrue(read("ui/theme/Theme.kt").contains("bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp"))}
 @Test fun titleMedium18(){assertTrue(read("ui/theme/Theme.kt").contains("fontSize = 18.sp, lineHeight = 24.sp"))}
 @Test fun groundLightContrast(){assertTrue(DiscColors.contrast(HomePressedColors.RestLight,androidx.compose.ui.graphics.Color.White)>=1.3)}
 @Test fun pressedStepLight(){assertTrue(DiscColors.contrast(HomePressedColors.Light,HomePressedColors.RestLight)>=1.25)}
 @Test fun pressedInkLight(){assertTrue(DiscColors.contrast(androidx.compose.ui.graphics.Color(0xFF0A0A0A),HomePressedColors.Light)>=4.5)}
 @Test fun swapGreenContrast(){assertTrue(DiscColors.contrast(androidx.compose.ui.graphics.Color.White,SwapColors.ContinueLight)>=4.5)}
 @Test fun buyTextContrast(){assertTrue(DiscColors.contrast(SwapColors.BuyTextLight,SwapColors.BuyGroundLight)>=4.5)}
 @Test fun homePressedOnlyPortfolio(){val hk=read("ui/screens/HouseKit.kt");assertTrue(hk.contains("homePressed: Boolean = false"))}
 @Test fun quickActionHomePressed(){assertTrue(read("ui/screens/Portfolio.kt").contains("homePressed = true"))}
 @Test fun tabPressed(){assertTrue(read("ui/screens/Portfolio.kt").contains("tabPressed"))}
 @Test fun defenseUntouchedMarker(){assertFalse(read("ui/screens/Portfolio.kt").contains("Defense.kt"))}
}
