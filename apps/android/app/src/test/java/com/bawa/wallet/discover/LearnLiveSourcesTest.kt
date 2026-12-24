package com.bawa.wallet.discover

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mega LIVE Learn test: every allowlisted source is
 * fetched keylessly and parsed; dead/blocked feeds
 * isolate (The Block answered 403 from the VM on
 * 19 Dec 2026) but the merged list must still carry
 * most sources, deduped and capped per source.
 */
class LearnLiveSourcesTest {

    @Test fun liveMergedFeedCarriesMostSources() = runBlocking {
        val result = LearnLive.service.refresh(force = true)
        val articles = LearnLive.service.cachedArticles
        val bySource = articles.groupBy { it.source }
        println("LEARN live: ${articles.size} articles")
        bySource.entries.sortedBy { it.key }.forEach {
            println("  ${it.key}: ${it.value.size}")
        }
        println("LEARN error: ${LearnLive.service.lastError}")
        assertTrue(result.isSuccess)
        assertTrue(articles.isNotEmpty())
        assertTrue(
            "sources represented: ${bySource.keys}",
            bySource.size >= 8,
        )
        assertTrue(
            bySource.values.all {
                it.size <= LearnFeedService.MAX_PER_SOURCE
            },
        )
        assertEqualsDistinct(articles.map { it.url })
        assertTrue(
            articles.all {
                LearnSources.isAllowedArticleUrl(it.url)
            },
        )
    }

    private fun assertEqualsDistinct(values: List<String>) {
        assertTrue(values.size == values.distinct().size)
    }
}
