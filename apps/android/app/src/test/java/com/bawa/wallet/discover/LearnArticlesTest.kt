package com.bawa.wallet.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Learn library regression (15 Dec 2026): Browser Learn
 * placeholder rows replaced with 12 real articles.
 */
class LearnArticlesTest {

    @Test fun twelveArticlesWellFormed() {
        val all = LearnArticles.ALL
        assertEquals(12, all.size)
        assertEquals(12, all.map { it.id }.toSet().size)
        for (a in all) {
            assertTrue(a.title, a.title.split(" ").size <= 5)
            assertTrue(a.id, a.minutes in 1..3)
            assertTrue(
                a.id,
                a.category in setOf("Basics", "Safety", "Trading", "Networks"),
            )
            val words = a.paragraphs.joinToString(" ")
                .split(Regex("\\s+")).count { it.isNotBlank() }
            assertTrue("${a.id} words=$words", words in 150..340)
            assertTrue(a.id, a.paragraphs.size >= 4)
        }
    }

    @Test fun safetyStanceIntact() {
        val text = LearnArticles.ALL.joinToString("\n") {
            it.title + "\n" + it.paragraphs.joinToString("\n")
        }
        assertTrue(text.contains("Never type it into a website"))
        assertTrue(text.contains("never ask for them"))
        assertTrue(text.contains("unlimited"))
        // No hype / advice promises.
        assertTrue(text.contains("not guaranteed to make money"))
        assertFalse(text.contains("guaranteed profit"))
        assertFalse(text.contains("you will profit"))
    }

    @Test fun placeholderRowsGoneFromDiscover() {
        val root = listOf(
            File("src/main/java/com/bawa/wallet"),
            File("app/src/main/java/com/bawa/wallet"),
        ).first { it.exists() }
        val discover = File(root, "ui/screens/Discover.kt").readText()
        assertFalse(discover.contains("Using these links"))
        assertFalse(discover.contains("discover-learn-links"))
        // Learn live (15 Dec 2026): bundled guides remain the
        // offline fallback inside the live Learn block/screen;
        // the discover-learn-all tag moved with the UI.
        assertTrue(discover.contains("LearnLiveBlock"))
        val liveUi = File(root, "ui/screens/LearnLiveUi.kt").readText()
        assertTrue(liveUi.contains("LearnArticles.ALL"))
        assertTrue(liveUi.contains("discover-learn-all"))
        assertTrue(liveUi.contains("learn-search-btn"))
    }
}
