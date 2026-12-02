package com.myAllVideoBrowser.ui.main.home.browser.webTab

import android.util.Patterns
import com.myAllVideoBrowser.ui.main.home.browser.BrowserViewModel
import java.net.URLEncoder

class WebTabFactory {
    companion object {
        fun createWebTabFromInput(input: String): WebTab {
            if (input.isNotEmpty()) {
                return if (input.startsWith("http://") || input.startsWith("https://")) {
                    WebTab(input, null, null, emptyMap())
                } else if (Patterns.WEB_URL.matcher(input).matches()) {
                    WebTab("https://$input", null, null, emptyMap())
                } else {
                    // 1H-F41 (fix-audit-3 Lane F, 2026-12-02): build the
                    // search URL without String.format — raw user input
                    // containing '%' threw (uncaught, inside a coroutine).
                    // The template's %s slot is filled literally, and the
                    // query is URL-encoded (spaces/& in input no longer
                    // break the URL either).
                    val encodedQuery = URLEncoder.encode(input, "UTF-8")
                    WebTab(
                        BrowserViewModel.SEARCH_URL
                            .replace("%1\$s", encodedQuery)
                            .replace("%s", encodedQuery),
                        null,
                        null,
                        emptyMap())
                }
            }

            return WebTab.HOME_TAB
        }
    }
}
