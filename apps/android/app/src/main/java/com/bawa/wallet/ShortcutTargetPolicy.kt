package com.bawa.wallet

/**
 * MFT-02 (DEEP-LEVEL Job 5, Wave 3B): the validation policy for
 * the `shortcut_target` intent extra.
 *
 * MainActivity is exported, so ANY installed app can launch it
 * with an explicit intent carrying this extra. The extra is
 * therefore untrusted input: only the closed set of targets the
 * app's own static shortcuts (res/xml/shortcuts.xml) can carry
 * is honoured, matched exactly — no trimming, no case folding,
 * no prefix matching. Anything else validates to null, which
 * MainActivity stores as "no shortcut pending": the launch
 * proceeds exactly as a plain launcher launch, with no
 * navigation. Known values pass through unchanged, so every
 * legitimate shortcut behaves identically to before.
 *
 * The set must stay in sync with shortcuts.xml's four extras
 * and with AppRoot's consumption of `pendingShortcut`
 * (send / receive / swap tabs, scan overlay) — AppRoot's `when`
 * has no branch for any other value, and this policy is what
 * guarantees none can arrive.
 */
object ShortcutTargetPolicy {

    const val SEND = "send"
    const val RECEIVE = "receive"
    const val SWAP = "swap"
    const val SCAN = "scan"

    /** The closed set of honoured targets — exactly the four
     *  values res/xml/shortcuts.xml declares, nothing else. */
    val KNOWN_TARGETS: Set<String> = setOf(SEND, RECEIVE, SWAP, SCAN)

    /**
     * Returns [raw] unchanged when it is a known target, and
     * null otherwise (null, blank, unknown, case/whitespace
     * variants and garbage all validate to null = ignored).
     */
    fun validated(raw: String?): String? = raw?.takeIf { it in KNOWN_TARGETS }
}
