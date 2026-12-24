package com.bawa.wallet.ui

/**
 * R1 (rebuild, gap #3): copy lint for the glued-words defect
 * class — the shipped "Network feeStandard" line, where two
 * adjacent text nodes rendered as one word because nothing
 * owned the space between them. The fix at the surface is a
 * single built string (MoneyScreensPolicy.feeLine); this
 * policy is the guard so the class cannot return in any
 * string the app builds or ships in resources.
 *
 * What it flags, in user-visible copy only:
 *  - a lowercase letter immediately followed by an uppercase
 *    letter inside one token ("feeStandard") — brand names
 *    that legitimately camel-case are allowlisted whole;
 *  - sentence punctuation glued to the next word
 *    ("done.Next");
 *  - double spaces and leading/trailing space in a built
 *    line (the join-separator mistakes).
 * Figures, addresses and hashes are not copy and are never
 * passed here.
 */
object CopyLintPolicy {

    /** Whole tokens whose camel-case is the brand itself. */
    val ALLOWLIST: Set<String> = setOf(
        "stETH", "wstETH", "rETH", "cbETH",
        "eBTC", "iPhone", "iOS", "macOS", "JetBrains", "GoPlus", "microAlgos", "mSOL", "DexScreener",
    )

    private val GLUED = Regex("""[a-z][A-Z]""")
    private val GLUED_PUNCT = Regex("""[.!?][A-Z]""")

    /** Every violation in [text], empty when the copy is clean. */
    fun violations(text: String): List<String> {
        val found = mutableListOf<String>()
        if (text != text.trim()) found += "leading/trailing space: '$text'"
        if ("  " in text) found += "double space: '$text'"
        // Integration2: LI.FI is a brand whose dot is not
        // sentence punctuation ("One LI.FI route." flagged
        // .F); neutralise the brand before the punct scan
        // so real glued sentences still flag.
        GLUED_PUNCT.findAll(text.replace("LI.FI", "LIFI")).forEach {
            found += "missing space after punctuation at '${it.value}' in '$text'"
        }
        // Batch9: a resource's literal \n escape is a line
        // break, not glued copy ("%1$s\nAmount" tokenised as
        // one word flagged the nA seam).
        text.split(Regex("""[\s·—–:;,()\[\]/]+|\\n"""))
            .map { it.trim('.', '!', '?', '"', '\'', '…') }
            .filter { it.isNotEmpty() && it !in ALLOWLIST }
            .forEach { token ->
                if (GLUED.containsMatchIn(token)) {
                    found += "glued words '$token' in '$text'"
                }
            }
        return found
    }

    fun isClean(text: String): Boolean = violations(text).isEmpty()
}
