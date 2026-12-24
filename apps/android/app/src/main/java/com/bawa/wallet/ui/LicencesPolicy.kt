package com.bawa.wallet.ui

/**
 * UPSTREAM-DATA Batch 1 — the Licences screen's entries, as
 * pure data (the screen only renders them; the full
 * licence texts live in app/src/main/assets/licences/
 * and are loaded at tap time, never printed on a list
 * row).
 *
 * The Upstream entry is the MIT attribution the licence gate
 * requires (LICENCE-GATE.md §2.3): Gem Wallet's MIT core
 * supplied this app's chain data (57 chains — derivation
 * paths, chain metadata, explorer templates; see
 * chains/ImportedChainData.kt). The other entries are the
 * third-party attributions already recorded in the repo
 * (app/libs/FONT-PROVENANCE.md, ICON-PROVENANCE.md,
 * PROVENANCE.md). No entry carries a Upstream endpoint, Upstream
 * branding, or any Upstream service — the data taken is MIT
 * core data only.
 */
object LicencesPolicy {

    /** One row of the Licences list. */
    data class Entry(
        /** Row title (title-only rows — nothing else
         *  renders on the list). */
        val title: String,
        /** Licence name, shown on the detail sheet. */
        val licenceName: String,
        /** Copyright line, shown on the detail sheet;
         *  null where the upstream LICENCE file carries
         *  no copyright line (WalletCore). */
        val copyright: String?,
        /** Licence text file under assets/licences/. */
        val assetFile: String,
        /** What the component is / what was taken. */
        val note: String,
    )

    val ENTRIES: List<Entry> = listOf(
        Entry(
            title = "Gem Wallet",
            licenceName = "MIT License",
            copyright = "Copyright (c) 2023 Gem Wallet",
            assetFile = "GemWallet-MIT.txt",
            note = "Chain data from Gem Wallet's MIT-licensed core " +
                "(gemwalletcom/wallet, commit cc33f7cd): derivation " +
                "paths, chain metadata and explorer templates for " +
                "57 chains. No Upstream code, branding, endpoints or " +
                "services are used in this app.",
        ),
        Entry(
            title = "Inter",
            licenceName = "SIL Open Font License 1.1",
            copyright = "Copyright (c) 2016 The Inter Project Authors",
            assetFile = "Inter-OFL-1.1.txt",
            note = "The app's typeface.",
        ),
        Entry(
            title = "JetBrains Mono",
            licenceName = "SIL Open Font License 1.1",
            copyright = "Copyright 2020 The JetBrains Mono Project Authors",
            assetFile = "JetBrainsMono-OFL-1.1.txt",
            note = "Monospace face for amounts, addresses and hashes.",
        ),
        Entry(
            title = "Poppins",
            licenceName = "SIL Open Font License 1.1",
            copyright = "Copyright 2020 The Poppins Project Authors",
            assetFile = "Poppins-OFL-1.1.txt",
            note = "Display face for hero and onboarding headlines.",
        ),
        Entry(
            title = "Heroicons",
            licenceName = "MIT License",
            copyright = "Copyright (c) Tailwind Labs, Inc.",
            assetFile = "Heroicons-MIT.txt",
            note = "The app's icon set (ImageVector conversions).",
        ),
        Entry(
            title = "Trust Wallet Core",
            licenceName = "Apache License 2.0",
            copyright = null,
            assetFile = "WalletCore-Apache-2.0.txt",
            note = "Key engine (WalletCore 4.8.4), built from source " +
                "and SHA-256 pinned. " +
                "Its LICENSE file carries no copyright line; the " +
                "Apache 2.0 text is bundled verbatim from " +
                "trustwallet/wallet-core.",
        ),
        Entry(
            title = "Trust Wallet assets",
            licenceName = "MIT License",
            copyright = "Copyright (c) 2019-2023 Trust Wallet",
            assetFile = "trustwallet-assets-LICENSE.txt",
            note = "Token and chain logos (trustwallet/assets, " +
                "pinned commit 04e1900b). Logos are project-" +
                "submitted; trademarks stay with their owners. " +
                "Shown only to identify each asset.",
        ),
        Entry(
            title = "Web3Icons",
            licenceName = "MIT License",
            copyright = "Copyright (c) 2024 0xa3k5",
            assetFile = "web3icons-LICENCE.txt",
            note = "Chain and token logos for networks Trust " +
                "Wallet assets does not cover (0xa3k5/web3icons, " +
                "pinned commit 4087af94), rendered to PNG at " +
                "build time.",
        ),
        Entry(
            title = "qrcode-kotlin",
            licenceName = "MIT License",
            copyright = "Copyright (c) 2021 Rafael Madureira Lins de Araújo",
            assetFile = "qrcode-kotlin-MIT.txt",
            note = "Styled QR renderer for Receive " +
                "(g0dkar/qrcode-kotlin 4.5.0, Maven Central). " +
                "Decode proof stays with ZXing in tests.",
        ),
        Entry(
            title = "SmolDapp tokenAssets",
            licenceName = "MIT License",
            copyright = "Copyright (c) 2024 Smol",
            assetFile = "smoldapp-tokenassets-LICENSE.txt",
            note = "Fallback token logos loaded by contract " +
                "address (smoldapp/tokenAssets, pinned commit " +
                "7a083308).",
        ),
    )

    /** The entry for a list-row title, or null. */
    fun byTitle(title: String): Entry? =
        ENTRIES.firstOrNull { it.title == title }

    /** Test-tag for one list row. */
    fun testTagFor(entry: Entry): String =
        "licences-" + entry.title.lowercase()
            .replace(" ", "-")
}
