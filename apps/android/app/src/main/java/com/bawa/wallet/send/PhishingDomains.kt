package com.bawa.wallet.send

/**
 * BUGFIX B4b (WB-3): bundled, keyless phishing-domain check.
 *
 * No network, no API key, no backend: a small bundled list of
 * known-bad hosts plus lookalike rules against the canonical
 * dapp hosts this app itself ships (DiscoverCatalog) and the
 * major wallet brands a phish impersonates. Checked at scan
 * (web-link QR) and Discover launch. The bundled data below
 * deliberately keeps the pairing brand's hosts/token: users
 * still meet that brand in phishing links.
 *
 * Posture is fail-open-LABELLED (triage WB-3): a host that is
 * not listed is [Verdict.NotListed] — the UI may say it is not
 * on the bundled list, never that it is safe. A listed or
 * lookalike host is named plainly and the existing gates
 * (acknowledgements) still run on top.
 */
object PhishingDomains {

    sealed interface Verdict {
        /** Exact bundled-list match (or a subdomain of one). */
        data class Listed(val host: String) : Verdict

        /** Impersonates a canonical host/brand; [reason] is plain. */
        data class Lookalike(val host: String, val reason: String) : Verdict

        /** Not on the bundled list — NOT a safety claim. */
        data class NotListed(val host: String?) : Verdict
    }

    const val NOT_LISTED_LINE: String =
        "Not on this wallet's bundled scam-site list — that list is small, " +
            "so this is not a safety guarantee. Check the address yourself."

    /**
     * Known-bad hosts bundled at build time. Deliberately
     * conservative: only hosts whose sole purpose is wallet
     * phishing (seed-phrase harvesters / fake support). The
     * lookalike rules below carry the general case; this list
     * is the exact-match floor, reviewed with the Discover
     * catalogue.
     */
    val BUNDLED_BAD_HOSTS: Set<String> = setOf(
        "metamask-wallet-verify.com",
        "metamask-secure-login.com",
        "trustwallet-verify-seed.com",
        "ledger-live-secure-verify.com",
        "phantom-wallet-recovery.com",
        "coinbase-wallet-verify-seed.com",
        "walletconnect-verify-session.com",
        "uniswap-airdrop-claim.com",
        "aave-claim-rewards-verify.com",
        "lido-staking-claim-bonus.com",
    )

    /** Canonical hosts (DiscoverCatalog's, plus wallet brands). */
    val CANONICAL_HOSTS: Set<String> = setOf(
        "app.uniswap.org", "jumper.xyz", "app.aave.com",
        "app.compound.xyz", "stake.lido.fi", "www.curve.finance",
        "curve.finance", "1inch.com", "opensea.io",
        "app.ens.domains", "pancake.xyz", "swap.cow.fi",
        "www.sushi.com", "sushi.com", "aerodrome.finance",
        "app.gmx.io", "app.morpho.org", "app.spark.finance",
        "venus.io", "across.to", "stargate.finance",
        "app.rocketpool.net", "app.safe.global", "snapshot.box",
        "app.pendle.finance", "app.ethena.fi", "yearn.fi",
        "polymarket.com", "revoke.cash",
        "metamask.io", "trustwallet.com", "phantom.app",
        "ledger.com", "coinbase.com", "walletconnect.com",
        "reown.com", "uniswap.org", "aave.com", "lido.fi",
    )

    /** Brand tokens a lookalike embeds in a non-canonical host. */
    private val BRAND_TOKENS: List<String> = listOf(
        "metamask", "trustwallet", "phantomwallet", "ledgerlive",
        "coinbasewallet", "walletconnect", "uniswap", "opensea",
        "pancakeswap", "aave", "lido", "snapshot",
    )

    /** Bait words that, with a brand token, mark a phish shape. */
    private val BAIT_WORDS: List<String> = listOf(
        "claim", "airdrop", "verify", "recovery", "restore",
        "seed", "bonus", "reward", "secure-login", "validate",
        "sync-wallet", "unlock-wallet",
    )

    /** Host of a URL-ish string, lowercased, port/userinfo stripped. */
    fun hostOf(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val afterScheme = trimmed.substringAfter("://", trimmed)
        val authority = afterScheme.substringBefore("/").substringBefore("?")
            .substringBefore("#")
        val host = authority.substringAfterLast("@").substringBefore(":")
            .trim().trimEnd('.').lowercase()
        return host.takeIf { it.contains('.') && it.none { c -> c.isWhitespace() } }
    }

    fun check(url: String): Verdict {
        val host = hostOf(url) ?: return Verdict.NotListed(null)
        // Exact / subdomain match on the bundled list.
        for (bad in BUNDLED_BAD_HOSTS) {
            if (host == bad || host.endsWith(".$bad")) return Verdict.Listed(host)
        }
        if (host in CANONICAL_HOSTS) return Verdict.NotListed(host)
        // A subdomain of a canonical host is the canonical site.
        for (canonical in CANONICAL_HOSTS) {
            if (host.endsWith(".$canonical")) return Verdict.NotListed(host)
        }
        // Punycode impersonation shape.
        if (host.split('.').any { it.startsWith("xn--") }) {
            val brand = BRAND_TOKENS.firstOrNull { host.contains(it) }
            if (brand != null) {
                return Verdict.Lookalike(
                    host,
                    "This address uses lookalike characters and names $brand — " +
                        "a common phishing shape.",
                )
            }
        }
        // Brand token in a non-canonical host, with bait or as a
        // subdomain label of someone else's domain.
        val labels = host.split('.')
        for (brand in BRAND_TOKENS) {
            if (!host.contains(brand)) continue
            val bait = BAIT_WORDS.firstOrNull { host.contains(it) }
            val brandAsSubdomain = labels.dropLast(2).any { it.contains(brand) }
            if (bait != null || brandAsSubdomain) {
                return Verdict.Lookalike(
                    host,
                    "This address names $brand but is not the real $brand site" +
                        (if (bait != null) " — \"$bait\" pages are a common scam shape." else "."),
                )
            }
        }
        return Verdict.NotListed(host)
    }

    /** True when the verdict must warn/block at an entry point. */
    fun isFlagged(verdict: Verdict): Boolean = verdict !is Verdict.NotListed

    /** The plain warning line for a flagged verdict, else null. */
    fun warningLine(verdict: Verdict): String? = when (verdict) {
        is Verdict.Listed ->
            "${verdict.host} is on this wallet's bundled scam-site list. Do not connect."
        is Verdict.Lookalike -> verdict.reason + " Do not connect unless you are certain."
        is Verdict.NotListed -> null
    }
}
