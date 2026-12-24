package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * MAKEOVER III Step 4 D5 pins (normal-user walkthrough +
 * accessibility): one ack species, headings/live regions in
 * the kit, contrast pairs >= 4.5:1 both themes, colour never
 * alone, Send shortfall blocker, watch selection cleared on
 * create/import, selected segment focusable.
 */
class Makeover3D5Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun ackSpeciesHeadingsAndLiveRegions() {
        val kit = read("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("fun HouseAckRow("))
        assertTrue(kit.contains("toggleable("))
        assertTrue(kit.contains("role = Role.Checkbox"))
        assertTrue(kit.contains("onCheckedChange = null"))
        // Headings: top bar, section label, state block,
        // dialog, sheet title (5 kit sites).
        assertTrue(Regex("heading\\(\\)").findAll(kit).count() >= 5)
        // Banner danger/caution announce; neutral does not.
        assertTrue(kit.contains("LiveRegionMode.Assertive"))
        assertTrue(kit.contains("LiveRegionMode.Polite"))
        // Every former hand-built ack row is HouseAckRow now:
        // 15 call sites across 10 files (+1 swap estimate ack, autoroutes) (kit definition
        // excluded by counting call sites with text =).
        val ackFiles = listOf(
            "Activity", "AddToken", "AllowlistGate", "BatchSend",
            "PoisoningTakeover", "Positions",
            "ScamGate", "Send", "SolanaExtras", "Swap",
        )
        var calls = 0
        for (name in ackFiles) {
            val src = read("ui/screens/$name.kt")
            calls += Regex("HouseAckRow\\(\\s*\\n\\s*text =")
                .findAll(src).count()
            // No detached checkbox remains outside the kit
            // and the onboarding backup model.
            assertFalse(
                "$name still hand-builds a checkbox",
                src.contains("Checkbox("),
            )
        }
        assertEquals(15, calls)
        // Field errors announce.
        val field = read("ui/FieldComposition.kt")
        assertTrue(field.contains("LiveRegionMode.Assertive"))
        // Selected segment stays focusable + selected state.
        val seg = read("ui/SegmentedControl.kt")
        assertTrue(seg.contains("Role.Tab"))
        assertTrue(seg.contains("selected = isSelected"))
        assertFalse(seg.contains("clickable(enabled = !active)"))
        // Quiz: only filled slots tappable, masked spoken.
        val onb = read("ui/screens/Onboarding.kt")
        assertTrue(onb.contains("clickableCells = session.picks.keys.toSet()"))
        assertTrue(onb.contains("R.string.onboarding_hidden_word"))
        assertTrue(onb.contains("R.string.onboarding_missing_word"))
    }

    @Test fun contrastPairsAndColourNotAlone() {
        val theme = read("ui/theme/Theme.kt")
        fun ratio(fg: Int, bg: Int): Double {
            fun lum(rgb: Int): Double {
                fun chan(v: Int): Double {
                    val c = v / 255.0
                    return if (c <= 0.03928) c / 12.92
                    else ((c + 0.055) / 1.055).pow(2.4)
                }
                return 0.2126 * chan((rgb shr 16) and 0xFF) +
                    0.7152 * chan((rgb shr 8) and 0xFF) +
                    0.0722 * chan(rgb and 0xFF)
            }
            val l1 = lum(fg); val l2 = lum(bg)
            val hi = maxOf(l1, l2); val lo = minOf(l1, l2)
            return (hi + 0.05) / (lo + 0.05)
        }
        // (fg, bg) body-text pairs, hexes pinned in Theme.kt.
        val pairs = listOf(
            // Anatomy steer pairs: white/black/grey.
            0x595959 to 0xFFFFFF, 0x595959 to 0xECECEC,
            0x111111 to 0xFFFFFF, 0xFFFFFF to 0x111111,
            0xB3261E to 0xFFFFFF, 0x7C4D03 to 0xFFFFFF,
            0x3A6652 to 0xFFFFFF, 0x157454 to 0xFFFFFF,
            0xC02539 to 0xFFFFFF,
            // Dark mirrors.
            0x9A9A9A to 0x000000, 0x9A9A9A to 0x1E1E1E,
            0xFFFFFF to 0x000000, 0x000000 to 0xFFFFFF,
            0xF2B8B5 to 0x000000, 0xE8A33D to 0x000000,
            0x77B39B to 0x000000, 0x20C080 to 0x000000,
            0xF05060 to 0x000000,
        )
        for ((fg, bg) in pairs) {
            assertTrue(
                "contrast ${fg.toString(16)}/${bg.toString(16)}",
                ratio(fg, bg) >= 4.5,
            )
            // Hex really is a Theme token, not a test invention.
            assertTrue(
                theme.contains(
                    "0xFF" + fg.toString(16).uppercase().padStart(6, '0'),
                ) || fg == 0xFFFFFF,
            )
        }
        // Colour never alone: signed + arrow change figures,
        // denom chip selected = weight + selected semantics.
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("\"▲ \""))
        assertTrue(portfolio.contains("\"▼ \""))
        val keypad = read("ui/screens/AmountKeypad.kt")
        assertTrue(keypad.contains("FontWeight.SemiBold"))
        assertTrue(keypad.contains("R.string.keypad_decimal_point")) // SA-01 batch11: EN copy verbatim in strings.xml
    }

    @Test fun sendShortfallBlockerAndWatchSelectionClear() {
        // Known shortfall blocks on the button, named.
        assertEquals(
            "Not enough ETH",
            MoneyScreensPolicy.sendCtaLabel(
                true, true, true, shortfallSymbol = "ETH",
            ),
        )
        assertFalse(
            MoneyScreensPolicy.sendCtaEnabled(
                true, true, true, busy = false, hasShortfall = true,
            ),
        )
        // No shortfall known: unchanged ready behaviour, and
        // earlier blockers still win in order.
        assertEquals(
            "Review",
            MoneyScreensPolicy.sendCtaLabel(true, true, true),
        )
        assertEquals(
            "Enter amount",
            MoneyScreensPolicy.sendCtaLabel(
                true, true, false, shortfallSymbol = "ETH",
            ),
        )
        assertTrue(
            MoneyScreensPolicy.sendCtaEnabled(
                true, true, true, busy = false,
            ),
        )
        // Create/import clears a stale watch selection before
        // afterUnlock can restore it over the fresh wallet.
        val vm = read("ui/WalletViewModel.kt")
        val clearAt = vm.indexOf("remove(WatchAccounts.KEY_SELECTED)")
        val unlockAt = vm.indexOf("if (!afterUnlock())", clearAt)
        assertTrue(clearAt > 0)
        assertTrue(unlockAt > clearAt)
        assertTrue(vm.contains("_watching.value = null"))
    }
}
