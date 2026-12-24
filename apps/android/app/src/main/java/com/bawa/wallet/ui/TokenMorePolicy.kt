package com.bawa.wallet.ui

/**
 * RECHECK F3 (RSRCH-104): the token page's More sheet — the
 * secondary actions gathered behind one "More" action instead
 * of scattered quiet buttons. Pure policy: which actions exist
 * for a given asset is decided here and JVM-pinned; the sheet
 * renders exactly this list, title-only rows.
 *
 * Rules carried from the surfaces these actions came from:
 * - Copy contract / View on explorer exist only for contract
 *   tokens (a native asset has no contract to copy), and the
 *   explorer row only when the chain names an explorer.
 * - Remove exists only for user-added custom tokens
 *   (DL-020) — bundled tokens and natives never receive it.
 * - Hide/Show mirrors the portfolio row action (G3); the
 *   label states the direction it will take.
 */
object TokenMorePolicy {

    enum class Action(val title: String) {
        TOKEN_DETAILS("Token details"),
        COPY_CONTRACT("Copy contract address"),
        VIEW_ON_EXPLORER("View on explorer"),
        SEE_ALL_ACTIVITY("See all activity"),
        HIDE_FROM_PORTFOLIO("Hide from portfolio"),
        SHOW_IN_PORTFOLIO("Show in portfolio"),
        REMOVE_TOKEN("Remove token"),
    }

    fun actions(
        hasContract: Boolean,
        hasExplorer: Boolean,
        canSetPortfolioHidden: Boolean,
        portfolioHidden: Boolean,
        canRemoveCustomToken: Boolean,
    ): List<Action> = buildList {
        add(Action.TOKEN_DETAILS)
        if (hasContract) add(Action.COPY_CONTRACT)
        if (hasContract && hasExplorer) add(Action.VIEW_ON_EXPLORER)
        add(Action.SEE_ALL_ACTIVITY)
        if (canSetPortfolioHidden) {
            add(
                if (portfolioHidden) Action.SHOW_IN_PORTFOLIO
                else Action.HIDE_FROM_PORTFOLIO,
            )
        }
        if (canRemoveCustomToken) add(Action.REMOVE_TOKEN)
    }
}
