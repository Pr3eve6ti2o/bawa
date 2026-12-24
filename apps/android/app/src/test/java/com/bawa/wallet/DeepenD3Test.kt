package com.bawa.wallet

import com.bawa.wallet.ui.MnemonicDiagnoser
import com.bawa.wallet.ui.MnemonicDiagnosis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEEPENING D3: import phrase lengths / wrong inputs. */
class DeepenD3Test {
    private val phrase24 = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test fun normalizeCapsTabsNewlines() {
        val raw = phrase24.uppercase().replace(" ", "\t\n  ")
        assertEquals(phrase24, MnemonicDiagnoser.normalize(raw))
    }

    @Test fun normalizeNumberedVariants() {
        val numbered = phrase24.split(" ").mapIndexed { i, w ->
            when (i % 4) {
                0 -> "${i + 1}. $w"
                1 -> "${i + 1}) $w"
                2 -> "(${i + 1}) $w"
                else -> "${i + 1}:$w"
            }
        }.joinToString(", ")
        assertEquals(phrase24, MnemonicDiagnoser.normalize(numbered))
    }

    @Test fun wrongLengthsDiagnosed() {
        for (n in listOf(0, 1, 11, 13, 23, 25)) {
            val p = List(n) { "abandon" }.joinToString(" ")
            val d = MnemonicDiagnoser.diagnose(p) { true }
            assertTrue("$n -> $d", d is MnemonicDiagnosis.WrongLength)
            assertEquals(n, (d as MnemonicDiagnosis.WrongLength).count)
        }
    }

    @Test fun validLengthsAccepted() {
        for (n in listOf(12, 15, 18, 21, 24)) {
            val p = List(n) { "abandon" }.joinToString(" ")
            val d = MnemonicDiagnoser.diagnose(p) { true }
            assertTrue("$n -> $d", d !is MnemonicDiagnosis.WrongLength)
        }
    }

    @Test fun unknownWordLocated() {
        val words = phrase24.split(" ").toMutableList()
        words[5] = "notaword"
        val d = MnemonicDiagnoser.diagnose(words.joinToString(" ")) { true }
        assertTrue("$d", d.toString().contains("5") || d is MnemonicDiagnosis.UnknownWords)
    }

    @Test fun checksumFailureDiagnosed() {
        val d = MnemonicDiagnoser.diagnose(phrase24) { false }
        assertTrue("$d", d !is MnemonicDiagnosis.Valid)
    }
}
