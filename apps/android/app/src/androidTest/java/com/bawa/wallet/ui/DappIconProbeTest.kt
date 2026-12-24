package com.bawa.wallet.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.bawa.wallet.discover.DappIcons
import com.bawa.wallet.discover.DiscoverCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * On-device proof that every catalogue entry's website
 * icon actually loads: walks DappIcons.candidates in the
 * same order the UI does and requires a decodable image
 * for all 27. Writes dapp-icon-probe.txt (chosen URL per
 * entry) to the external files dir. Network test — run
 * explicitly, not part of the unit suite.
 */
@RunWith(AndroidJUnit4::class)
class DappIconProbeTest {
    @Test
    fun everyEntryIconLoads() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val out = File(ctx.getExternalFilesDir(null), "dapp-icon-probe.txt")
        out.writeText("")
        fun log(s: String) { out.appendText(s + "\n") }
        val loader = ImageLoader(ctx)
        var ok = 0
        for (entry in DiscoverCatalog.ENTRIES) {
            var chosen: String? = null
            for (url in DappIcons.candidates(entry)) {
                val result = runBlocking {
                    runCatching {
                        loader.execute(
                            ImageRequest.Builder(ctx).data(url)
                                .size(192, 192).build()
                        )
                    }.getOrNull()
                }
                if (result is SuccessResult) {
                    chosen = url
                    break
                }
            }
            if (chosen != null) ok++
            log("${entry.id} ${if (chosen != null) "OK" else "FAIL"} ${chosen ?: "-"}")
        }
        log("ICONS_OK=$ok/${DiscoverCatalog.ENTRIES.size}")
        assertEquals(DiscoverCatalog.ENTRIES.size, ok)
    }
}
