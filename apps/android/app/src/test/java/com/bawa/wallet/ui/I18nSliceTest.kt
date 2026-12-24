package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SA-01 slices (continuation batches 3-13): Unlock +
 * Onboarding, then Settings + Swap, then Send + Positions,
 * then NonEvm (the largest file; its per-family receive
 * warnings are shared with Receive), then SolanaExtras +
 * NonEvmHistory (batch 7, solana_/history_ keys), then
 * Portfolio (batch 7, portfolio_ keys), then ScamGate +
 * WatchOnly (batch 8, B7-05 safety surfaces) + Accounts +
 * Activity + BatchSend (batch 8), then ResultScreen +
 * SwapPickerSheet + Collectibles + Discover +
 * GlobalSearch + More + Receive (batch 9; BatchSend was
 * already done in batch 8), then LearnLiveUi + AddToken +
 * ReplacementReview + Contacts (batch 10), then
 * AmountKeypad + Approvals + AddressBlock + InAppBrowser +
 * PoisoningTakeover + SimulationCard (batch 11), then
 * XpubAddresses + Scan + StepUpChallenge + Widgets +
 * AllowlistGate + ChainDirectoryPicker + HouseKit + About +
 * PullToRefresh (batch 12), then the policy-fed
 * SendErrorPresentation / CleanErrors / ImpactPolicy lines
 * (batch 13, returned as LocalizedLine resources and
 * resolved by callers; classification keys — AUTHORED_PREFIXES,
 * transport/rejected markers, throw copy — stay verbatim in
 * code), user strings live in EN/ES resources. Pins: exact EN/ES key
 * parity, no hardcoded user-string literals left in the
 * forty-one
 * files (the AnimatedContent debug label, Settings'
 * address-preview subtitle template, Send's asset-menu
 * template, Portfolio's allocation-segment debug label
 * and its verb+symbol history template, ResultScreen's
 * step-label/status template, SwapPickerSheet's
 * name/symbol template, Collectibles' trait template,
 * Discover's dapp-icon debug label, GlobalSearch's
 * pool/verb/chain templates, AmountKeypad's digit/dot key
 * labels and animation debug labels, InAppBrowser's
 * title/host semantics template, and HouseKit's/Widgets'
 * animation debug labels aside — no words
 * in any of them), and the
 * shipped English safety copy verbatim in values/.
 * Remaining English-only copy feeding these screens from
 * outside the forty-one files (CopyToastPolicy toast lines and
 * the ClipboardGuard labels feeding NonEvm, (PassphrasePolicy, QuizPolicy,
 * StepUpPolicy, BackupStatusPolicy, DeviceTrustPolicy,
 * DataRecipientsPolicy, AboutPolicy values, SlippagePolicy,
 * MoneyScreensPolicy fee-line/shortfall/CTA lines,
 * QuoteDiffPolicy field names, ImpactPolicy banner,
 * SendErrorPresentation lines, FeeTierLabels tier names,
 * PositionsPolicy disclosure/health/exit lines,
 * SimulationChanges lines, screen level/flag words, and
 * the Swap/Send/Positions throw classification keys plus
 * Positions' PositionExit labelKey, plus batch 7's
 * SendErrorPresentation lines, ImpactPolicy.UNKNOWN_BANNER,
 * the stake review's activation/cooldown text from the
 * ViewModel, CleanErrors lines, the step-up message and
 * provider status words in history rows, plus Portfolio's
 * policy-fed lines: HeroPolicy freshness/caption,
 * BackupReminderPolicy, RestoreEmptyPolicy,
 * MoneyScreensPolicy strip/approvals/fees status and
 * chart labels, HomeStripPolicy, TokenMorePolicy titles,
 * SendAvailability reasons, TokenIdentityPolicy status/
 * source/safety note, TokenSecurityPolicy signal labels,
 * SectionFreshness badges, ChartScrubPolicy timestamps/
 * description, ActivityFeed date label, ClipboardGuard
 * labels, and liveStaleText's English default for its
 * NonEvm callers, plus batch 8's policy-fed lines:
 * ManageWalletPolicy display names/totals and the
 * WatchAccountRules form message feeding Accounts;
 * ActivityFeed verbs/day labels/notices/dust label,
 * ActivitySafety badges (incl. the "Unknown token" match
 * in activityBadgeToShow), PendingStuckPolicy cause/word,
 * TxLifecycleSpinePolicy step words, RevertedFeePolicy,
 * TxNotes categories and LI.FI status labels feeding
 * Activity; BatchScreenPresentation/AllowlistGateBlock/
 * Poisoning banners, FeeTierLabels, DeviceTrustPolicy
 * banner, SendErrorPresentation and name-service/chain-
 * qualified blocked reasons feeding BatchSend, whose
 * "Wallet locked." throws stay classification keys, plus
 * batch 9's policy/catalogue-fed lines: TxFinalityPolicy
 * headline/supporting lines (frozen TxFinality.kt) and
 * RevertedFeePolicy.LINE feeding ResultScreen;
 * DiscoverCatalog category labels, entry task/handoff
 * and reviewed label, LearnArticles content and
 * PhishingDomains warning feeding Discover;
 * SectionStatesPolicy scope line, ActivityFeed verbs,
 * GlobalSearchPolicy action titles and MoneyScreensPolicy
 * receive-row subtitle feeding GlobalSearch;
 * NftMediaPolicy fallback label, SectionStatesPolicy
 * copies line, DeviceTrustPolicy banner, AllowlistGate
 * and WatchOnly copy and transfer-failure reasons
 * feeding Collectibles; ReceiveIndexPolicy
 * label/warning/options, ReceiveAssets account label,
 * ManageWalletPolicy display names, MoneyScreensPolicy
 * group headings/receive-row subtitle, CopyToastPolicy
 * and ClipboardGuard labels and nonEvmReceiveWarning
 * feeding Receive; plus batch 10's policy-fed lines:
 * LearnArticles/LiveArticle content, source names and
 * category/minutes data feeding LearnLiveUi; the
 * SOLANA_PREVIEW_AUTHORED allowlist lines authored in the
 * ViewModel, CleanErrors lines, ScreenLevel/flag words
 * and chain names feeding AddToken; DeviceTrustPolicy
 * banner, sufficiencyError and SendErrorPresentation
 * lines feeding ReplacementReview; ActivityFeed verbs
 * and UNKNOWN_DATE_LABEL feeding Contacts; plus batch
 * 11's policy-fed lines: ApprovalsPolicy scan/partial/
 * window/discovery/all-clear/amount/revoke-warning lines,
 * SectionStatesPolicy approval gloss, SendErrorPresentation
 * lines, WatchOnly notice and the "Wallet locked." throw
 * classification key feeding Approvals; PhishingDomains
 * warning, caller title and view-only note feeding
 * InAppBrowser; SimulationChanges lines and the predicted-
 * failure reason feeding SimulationCard, plus batch
 * 12's policy-fed lines: XpubAddressPolicy failure
 * reason feeding XpubAddresses; ScanRouting refusal
 * reasons and PhishingDomains warning feeding Scan;
 * StepUpPolicy title/lines/wrong-password feeding
 * StepUpChallenge; AboutPolicy entry titles/subtitles
 * feeding About; batch 13 then moved the
 * SendErrorPresentation, CleanErrors and ImpactPolicy
 * lines named above into resources) is
 * the next SA-01 slice, not hidden by this one.
 */
class I18nSliceTest {

    private fun resDir(): File {
        val a = File("src/main/res")
        val b = File("app/src/main/res")
        return if (a.exists()) a else b
    }

    private fun screensDir(): File {
        val a = File("src/main/java/com/bawa/wallet/ui/screens")
        val b = File("app/src/main/java/com/bawa/wallet/ui/screens")
        return if (a.exists()) a else b
    }

    private fun keys(file: File): Set<String> =
        Regex("""<(?:string|plurals) name="([^"]+)"""")
            .findAll(file.readText()).map { it.groupValues[1] }.toSet()

    @Test
    fun enEsKeyParityIsExact() {
        // BH-S15: English-only; ES catalogue removed.
        val en = keys(File(resDir(), "values/strings.xml"))
        assertFalse(File(resDir(), "values-es/strings.xml").exists())
        // The slices: batch3 92 strings + 1 plurals,
        // batch4 136 strings + 1 plurals, batch5 146
        // strings + 1 plurals (665 keys), batch6 NonEvm
        // 106 strings (771 keys), batch7 SolanaExtras +
        // NonEvmHistory 134 strings (905 keys), batch7
        // Portfolio 98 strings + 5 plurals (1008 keys total),
        // batch8 ScamGate/WatchOnly/Accounts/Activity/
        // BatchSend 143 strings + 4 plurals (1155 keys),
        // batch9 Result/SwapPicker/Collectibles/Discover/
        // GlobalSearch/More/Receive 159 strings + 4 plurals
        // (1318 keys), batch10 LearnLiveUi/AddToken/
        // ReplacementReview/Contacts 90 strings
        // (1408 keys), batch11 AmountKeypad/Approvals/
        // AddressBlock/InAppBrowser/PoisoningTakeover/
        // SimulationCard 57 strings + 1 plurals (1466 keys),
        // batch12 XpubAddresses/Scan/StepUpChallenge/
        // Widgets/AllowlistGate/ChainDirectoryPicker/
        // HouseKit/About/PullToRefresh 43 strings
        // (1509 keys), batch13 policy-fed
        // SendErrorPresentation/CleanErrors/ImpactPolicy
        // 27 strings (1542 keys).
        assertTrue(en.contains("unlock_welcome_back"))
        assertTrue(en.contains("onboarding_word_count"))
        assertTrue(en.contains("settings_lock_after_inactivity"))
        assertTrue(en.contains("settings_auto_lock_minutes"))
        assertTrue(en.contains("swap_confirm_swap"))
        assertTrue(en.contains("send_swipe_to_send"))
        assertTrue(en.contains("send_sent_to_address_before"))
        assertTrue(en.contains("positions_unbonding_locked"))
        assertTrue(en.contains("nonevm_warn_btc"))
        assertTrue(en.contains("nonevm_confirm_broadcast"))
        assertTrue(en.contains("solana_native_staking_note"))
        assertTrue(en.contains("solana_impact_severe_ack"))
        assertTrue(en.contains("history_unverified_jetton"))
        assertTrue(en.contains("history_swipe_to_sign"))
        assertTrue(en.contains("portfolio_remove_token_text"))
        assertTrue(en.contains("portfolio_unpriced_holdings"))
        assertTrue(en.contains("scam_gate_bullet_irreversible"))
        assertTrue(en.contains("watch_only_heading"))
        assertTrue(en.contains("accounts_excludes_unpriced"))
        assertTrue(en.contains("activity_similar_to_saved"))
        assertTrue(en.contains("batch_separate_transactions_detail"))
        assertTrue(en.contains("batch_send_transactions"))
        assertTrue(en.contains("result_guidance_dont_send_again_compare"))
        assertTrue(en.contains("result_included_confirmations"))
        assertTrue(en.contains("swappicker_unverified_warning"))
        assertTrue(en.contains("collectibles_notice_hidden_spam"))
        assertTrue(en.contains("collectibles_transfer_pipeline_banner"))
        assertTrue(en.contains("discover_about_list_body"))
        assertTrue(en.contains("globalsearch_no_results_for"))
        assertTrue(en.contains("more_password_off_body"))
        assertTrue(en.contains("receive_network_warning"))
        assertTrue(en.contains("learn_couldnt_update"))
        assertTrue(en.contains("addtoken_names_faked_contract"))
        assertTrue(en.contains("addtoken_unscreened"))
        assertTrue(en.contains("replacement_cancel_body"))
        assertTrue(en.contains("replacement_original_won_cancellation"))
        assertTrue(en.contains("contacts_history_scope"))
        assertTrue(en.contains("contacts_every_address_valid"))
        assertTrue(en.contains("keypad_decimal_point"))
        assertTrue(en.contains("approvals_unlimited_count"))
        assertTrue(en.contains("approvals_check_incomplete"))
        assertTrue(en.contains("address_show_qr_copy_options"))
        assertTrue(en.contains("browser_connect_body"))
        assertTrue(en.contains("browser_ssl_error"))
        assertTrue(en.contains("poisoning_similar_not_same"))
        assertTrue(en.contains("poisoning_ack"))
        assertTrue(en.contains("simulation_not_guarantee"))
        assertTrue(en.contains("simulation_likely_fail"))
        assertTrue(en.contains("xpub_no_extended_key"))
        assertTrue(en.contains("scan_centre_one_qr"))
        assertTrue(en.contains("stepup_fingerprint_incomplete"))
        assertTrue(en.contains("widgets_wallet_logo"))
        assertTrue(en.contains("allowlist_first_on_chain"))
        assertTrue(en.contains("allowlist_ack"))
        assertTrue(en.contains("chaindir_more"))
        assertTrue(en.contains("chaindir_provenance"))
        assertTrue(en.contains("house_clear_search"))
        assertTrue(en.contains("house_expanded"))
        assertTrue(en.contains("about_back"))
        assertTrue(en.contains("pull_refreshing"))
        assertTrue(en.contains("send_error_insufficient_funds"))
        assertTrue(en.contains("send_error_broadcast_outcome_unknown"))
        assertTrue(en.contains("clean_error_rate_limited"))
        assertTrue(en.contains("clean_error_generic_details"))
        assertTrue(en.contains("clean_subject_collectibles"))
        assertTrue(en.contains("swap_impact_unknown_banner"))
        assertTrue(en.contains("swap_impact_unknown_cta_reason"))
        assertTrue(en.size >= 1542)
    }

    @Test
    fun migratedScreensHaveNoHardcodedUserStrings() {
        val pattern = Regex(
            "(Text\\(|label =|title =|heading =|contentDescription =|" +
                "blockerLabel =|HouseBanner\\(|error =|subtitle =|" +
                "actionLabel =|amountLabel =|recipientLabel =|" +
                "HouseSectionLabel\\(|HouseSheetTitle\\(|text =|" +
                "onMessage\\(|status =|customError =|backupError =|" +
                "revealError =|NoteRow\\(|HouseInfoRow\\(|" +
                "placeholder =|detail =|description =|" +
                "backContentDescription =|readyLabel =|" +
                "message =|onClickLabel =|onLongClickLabel =|" +
                "CustomAccessibilityAction\\()\\s*\"",
        )
        for (name in listOf(
            "Unlock.kt", "Onboarding.kt", "Settings.kt", "Swap.kt",
            "Send.kt", "Positions.kt", "NonEvm.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt", "Portfolio.kt",
            "ScamGate.kt", "WatchOnly.kt", "Accounts.kt",
            "Activity.kt", "BatchSend.kt", "ResultScreen.kt",
            "SwapPickerSheet.kt", "Collectibles.kt",
            "Discover.kt", "GlobalSearch.kt", "More.kt",
            "Receive.kt", "LearnLiveUi.kt", "AddToken.kt",
            "ReplacementReview.kt", "Contacts.kt",
            "AmountKeypad.kt", "Approvals.kt", "AddressBlock.kt",
            "InAppBrowser.kt", "PoisoningTakeover.kt",
            "SimulationCard.kt", "XpubAddresses.kt", "Scan.kt",
            "StepUpChallenge.kt", "Widgets.kt",
            "AllowlistGate.kt", "ChainDirectoryPicker.kt",
            "HouseKit.kt", "About.kt", "PullToRefresh.kt",
        )) {
            val hits = File(screensDir(), name).readLines()
                .filter { pattern.containsMatchIn(it) }
                // AnimatedContent's debug label, not user copy.
                .filterNot { it.contains("label = \"onboarding-step\"") }
                // Address-preview template: no words to translate.
                .filterNot { it.contains("subtitle = \"\${entry.address") }
                // Send asset-menu template: symbols/figures only.
                .filterNot { it.contains("Text(\"\${option.symbol}") }
                // Allocation segment debug label, not user copy.
                .filterNot { it.contains("label = \"allocation-segment-") }
                // History verb+symbol template: both parts localised/figure.
                .filterNot { it.contains("Text(\"\$verb \$symbol\"") }
                // Result stepper template: both parts localised.
                .filterNot { it.contains("contentDescription = \"\$stepLabel: \$statusWord\"") }
                // SwapPicker name/symbol template: token data only.
                .filterNot { it.contains("Text(\"\$name (\$symbol)\"") }
                // Collectibles trait template: indexer data only.
                .filterNot { it.contains("text = \"\${attr.traitType}: \${attr.value}\"") }
                // Discover dapp-icon debug label, not user copy.
                .filterNot { it.contains("label = \"dapp-icon-fade-") }
                // GlobalSearch pool/verb/chain templates: data/policy parts.
                .filterNot { it.contains("subtitle = \"\${pool.baseSymbol}") }
                .filterNot { it.contains("title = \"\${ActivityFeed.verbFor") }
                .filterNot { it.contains("subtitle = \"\${entry.chain.name}") }
                // Keypad digit/dot key labels: figures only.
                .filterNot { it.contains("label = \".\"") }
                .filterNot { it.contains("label = \"0\"") }
                // Keypad animation debug labels, not user copy.
                .filterNot { it.contains("label = \"keypad-") }
                // Browser host semantics template: data only.
                .filterNot { it.contains("contentDescription = \"\$title, \$currentHost\"") }
                // HouseKit/Widgets animation debug labels.
                .filterNot { it.contains("label = \"house-press\"") }
                .filterNot { it.contains("label = \"quick-action-pill\"") }
                .filterNot { it.contains("label = \"quick-action-strong-scale\"") }
                .filterNot { it.contains("label = \"mascot-bob") }
                // Send asset-selector templates: token data only.
                .filterNot { it.contains("title = \"\${entry.symbol}") }
                .filterNot { it.contains("title = \"\${option.symbol}") }
            assertEquals("$name hardcoded user strings: $hits", 0, hits.size)
        }
    }

    @Test
    fun englishSafetyCopyIsVerbatimInResources() {
        val en = File(resDir(), "values/strings.xml").readText()
        for (copy in listOf(
            "Welcome back",
            "Wrong password — try again. (%1\$d of 5 attempts before a short pause)",
            "Too many wrong passwords. Wait 30 seconds and try again.",
            "This password can't be reset".replace("'", "\\'"),
            "Anyone with these words controls the funds. Never share them.",
            "Never screenshot them.",
            "I understand: anyone with these words can take my funds.",
            "Without the phrase, funds are lost for good.",
            "Import with recovery phrase",
            "Import recovery phrase",
            "Set a password",
            "Recovery phrase",
            "12, 15, 18, 21 or 24 words",
            "only way back into this wallet",
            "no support team can restore it",
            "support will never ask for it",
            "Tap words to copy.",
            "Copy recovery phrase",
            "hidden word",
            "missing word",
            "I\\'ve written them down",
            // Batch 4 Settings safety copy, verbatim.
            "Lock after inactivity",
            "Wrong password — the phrase stays hidden.",
            "Current password is wrong — password not changed.",
            "Show the words that control this wallet.",
            "Words hide again after a minute.",
            "Only add a network you trust — its operator can see your addresses and IP. " +
                "Custom networks support balances and sends; swaps stay on the built-in networks.",
            "Wrong wallet password — nothing was exported.",
            "Wrong wallet password — nothing was imported.",
            "Importing replaces the wallet in this app; " +
                "the current wallet is only recoverable from " +
                "its own recovery phrase or backup.",
            // Batch 4 Swap safety copy, verbatim (format
            // args stand where the figures interpolate).
            "Confirm swap",
            "Swipe to confirm swap",
            "I understand this price impact and want to continue.",
            "this swap is blocked. You can change the ceiling in Settings",
            "this swap is BLOCKED. At 50%% or more you would lose over half",
            "There is no override for this.",
            "Approval: %1\$s · exact %2\$s — never unlimited",
            "Defense System: swap verification OFF",
            "Nothing has been replaced yet — compare and decide.",
            "Minimum received",
            // Batch 5 Send safety copy, verbatim (format
            // args stand where the figures interpolate).
            "Swipe to send %1\$s",
            "Sending…",
            "First time sending to this address.",
            "Recipient history check is off (Defense System).",
            "This is your own wallet.",
            "sent to this address %d time before",
            "sent to this address %d times before",
            ("This address is a token contract (%1\$s). Tokens and funds " +
                "sent directly to a token contract's own address are " +
                "usually lost permanently.").replace("'", "\\'"),
            "The token safety check could not be completed, so this " +
                "token is UNSCREENED. A check that does not finish is " +
                "treated as a failed check, not a passed one.",
            "Recipient check could not be completed, so this address " +
                "is UNSCREENED. A check that does not finish is treated " +
                "as a failed check, not a passed one.",
            "Token safety check unavailable (connection problem) — " +
                "this token was not screened.",
            "Recipient check unavailable (connection problem) — " +
                "this address was not screened.",
            "I understand this address is a token contract and funds " +
                "sent to it may be lost.",
            "I understand this token could not be safety-checked and " +
                "want to continue.",
            "High network fees: the fee is %1\$s of the amount you " +
                "are sending.",
            "Defense System: screening %1\$s · recipient history %2\$s",
            "You acknowledged a similar-address warning for this recipient.",
            "L1 data fee unavailable (connection problem) — the fee " +
                "above does not include it.",
            "A simulation is not a guarantee.",
            "Checked locally before this review — it did not fail.",
            "Scanned — recipient locked.",
            // Batch 5 Positions safety copy, verbatim.
            "Withdraw all %1\$s from Aave",
            "Unwrap wstETH to stETH",
            "Exit Uniswap position #%1\$s",
            "Exit sent — funds return to this wallet once it confirms (%1\$s).",
            "Claim sent for %1\$s — the rewards arrive once the " +
                "transaction confirms (%2\$s).",
            "Tick to continue",
            "Unstaked funds stay locked during unbonding. " +
                "You can't move or sell them until it ends."
                .replace("'", "\\'"),
            "I understand my funds stay locked",
            "Swipe to unstake",
            "The network rejected the transaction. Nothing was sent — try again.",
            "Couldn't prepare this. Try again.".replace("'", "\\'"),
            "Showing the first %1\$d positions this address holds.",
            "Pool state couldn't be read".replace("'", "\\'"),
            // Batch 6 NonEvm safety copy, verbatim (receive
            // network warnings are fund-loss copy; format
            // args stand where the figures interpolate).
            "Send BTC on Bitcoin Mainnet only. This is an on-chain address, not a Lightning invoice.",
            "Send ZEC on Zcash Mainnet only. This is a transparent address — shielded addresses are not supported.",
            "Send SEI on Sei (Cosmos) Mainnet only. This is a Cosmos address (sei1…) — not the EVM chain Sei (0x…).",
            ("Send USDC on Noble Mainnet only. This is Noble's native USDC — " +
                "not USDC on any other network.").replace("'", "\\'"),
            "Send XRP on the XRP Ledger Mainnet only.",
            "Some recipients require a destination tag — add it in the send form when the recipient asks for one.",
            "Some recipients require a memo — add it in the send form when the recipient asks for one.",
            "Send %1\$s on Solana Mainnet only. This address receives every Solana token — the token account is created automatically by the sender.",
            "Balance unavailable — not zero.",
            "Scanned — fields locked.",
            "Confirm and broadcast",
            "Broadcast. Transaction %1\$s",
            "Insufficient %1\$s balance.",
            ("Sending %1\$s isn't available yet. Receiving works.")
                .replace("'", "\\'"),
            "Only when the recipient asks for one — exchanges often require it. A wrong or missing tag can lose the payment.",
            "Only when the recipient asks for one — exchanges often require it. At most 28 characters. A wrong or missing memo can lose the payment.",
            "A first transfer to a new address costs 1 TRX extra.",
            "The account keeps its 1 XRP reserve after the send.",
            "No TRX burned — your bandwidth allowance covers this transfer.",
            ".sol names are paused by the Solana Name Service right now, so %1\$s cannot be resolved. Ask for the address itself.",
            // Batch 7 SolanaExtras safety copy, verbatim
            // (no promised staking rate; impact gates and
            // the severe-impact acknowledgement intact).
            "Native staking keeps SOL in a stake account you control. " +
                "Rewards vary by validator — this wallet shows no promised rate.",
            "Liquid staking · Marinade",
            "Not available yet",
            "Getting SOL back takes 2 kinds of transaction: deactivate " +
                "now, then withdraw as the cooldown releases the stake " +
                "over the following epochs.",
            "You have no SOL to stake yet — receive SOL first, then stake it here.",
            "You\\'ll need to deactivate and wait before withdrawing.",
            "Price impact is about %1\$s%% — this swap is blocked. " +
                "Swaps that lose half or more of their value are never allowed.",
            "I understand this swap loses about %1\$s%% to price impact.",
            "Price impact of about %1\$s%% is above your own ceiling of " +
                "%2\$d%% — this swap is blocked. You can change the ceiling " +
                "in Settings → Defense System.",
            // Batch 7 NonEvmHistory safety copy, verbatim
            // (unverified-Jetton warning; swipe labels).
            "History is unavailable for this network.",
            "No transactions found for this address.",
            "Jetton balances are read-only here — sending Jettons is not supported yet.",
            "Unverified Jetton — its name and symbol are whatever it claims.",
            "Attached TON covers the transfer; the excess is refunded.",
            "Couldn\\'t send. Nothing was sent — try again.",
            "Swipe to send",
            "Swipe to sign",
            // Batch 7 Portfolio safety copy, verbatim
            // (remove-token funds-stay-on-chain line,
            // approvals scope/unlimited, exclusions and
            // value-change honesty notes; format args
            // stand where the figures interpolate).
            "%1\$s will be removed from this wallet. Your funds stay on-chain, and you can add the token again at any time.",
            "Approvals are checked only for tokens this wallet tracks, against spenders found in your approval history on each network. An allowance on a token this wallet doesn\\'t track is not seen.",
            "Unlimited",
            "Allowance: %1\$s",
            "Approvals for %1\$s",
            "No active approvals. %d spenders checked from this account\\'s approval history.",
            "Custom networks are not part of the Activity feed. Holdings with no price source are listed without a value and counted as unpriced in the hero.",
            "it is a value change, not a profit figure.",
            "Fees are a relative band from recent blocks on the sampled network — context only, never a quote for a transfer.",
            "Hidden from portfolio",
            "Share of priced holdings",
            "1 holding without a price isn\\'t included.",
            "%d holdings without a price aren\\'t included.",
            "Stale · As of %1\$s",
            "No quote · %1\$s",
            // Batch 8 ScamGate safety copy, verbatim (B7-05:
            // the first-send/swap/reveal gate, EN unchanged;
            // & is XML-escaped in the resource).
            "Before your first send",
            "Before your first swap",
            "Before your first reveal",
            "Bawa wallet will never give financial advice, contact you about investments, or ask for your recovery phrase.",
            "Cryptocurrency transactions are irreversible. A sent transaction cannot be cancelled, refunded, or reversed by anyone.",
            "Do not send money to people or organizations you do not know. If someone is pressuring you to send quickly, stop — that is how scams work.",
            "I understand and agree to the terms",
            "Confirm &amp; Finish",
            // Batch 8 WatchOnly safety copy, verbatim.
            "Watch-only — this account can\\'t sign",
            "You\\'re watching %1\$s. This wallet holds no keys for it.",
            "Nothing can be sent, swapped or signed from it — everything here is read-only.",
            "Switch to one of your own accounts from the Accounts screen to sign.",
            "WATCH-ONLY",
            // Batch 8 Accounts honesty copy, verbatim.
            "Total assets",
            "Watch account not included",
            "Excludes 1 unpriced holding",
            "Excludes %d unpriced holdings",
            "View only — can\\'t send.",
            // Batch 8 Activity safety copy, verbatim
            // (lookalike banner; hidden-activity states).
            "Similar to a saved address, but not the same. Verify the full address before sending.",
            "Hidden from activity",
            "Matches in hidden activity (%1\$d)",
            "Show hidden activity (%1\$d)",
            "Anyone with this file can read your notes.",
            // Batch 8 BatchSend safety copy, verbatim
            // (separate-transactions semantics, per-leg
            // acks/warnings, sufficiency blocks; format
            // args stand where the figures interpolate).
            "One separate transaction per recipient.",
            "This sends one separate transaction per recipient, in order — " +
                "it is not a single combined transaction. Each leg is signed and " +
                "confirmed before the next begins. If a leg fails, sending stops " +
                "and the remaining legs are not sent.",
            "This recipient is a token contract; funds sent to it may be lost. I understand.",
            "This token could not be safety-checked and I want to continue.",
            "This address could not be safety-checked and I want to continue.",
            "This address looks similar to one you know but is not the same. " +
                "Review the comparison before this leg can be prepared.",
            "Timed out waiting for confirmation — check before re-sending.",
            "Not sent — the batch stopped at an earlier leg.",
            "Fees are re-quoted when sent.",
            "Recipient %1\$d would take the batch past your %2\$s balance — " +
                "together the legs cost more than this account holds. " +
                "Lower an amount or remove a recipient.",
            "Together the legs send more %1\$s than this account holds. " +
                "Lower an amount or remove a recipient.",
            "The legs\\' network fees together exceed your %1\$s balance. " +
                "Lower an amount or remove a recipient.",
            "Recipient is not a valid address or ENS name.",
            "Enter a valid amount above zero.",
            "Send %d transaction",
            "Send %d transactions",
            "Batch finished: %1\$d of %2\$d sent.",
            // Batch 9 Result safety copy, verbatim (guidance
            // per failure class; don't-send-again lines).
            "The network recorded this transaction with a failed receipt, so the intended payment did not complete.",
            "This attempt was proven not submitted — it cannot settle later on its own.",
            ("The network's receipt is successful, but the transaction it records " +
                "does not match the recipient, amount or data you reviewed.")
                .replace("'", "\\'"),
            ("Don't send it again yet. Compare the Transaction ID below in the " +
                "explorer with the payment you intended before doing anything else.")
                .replace("'", "\\'"),
            "The broadcast timed out, so the wallet could not tell whether %1\$s received this payment.",
            ("Don't send it again yet. Wait for the status to change, or check " +
                "the Transaction ID in the explorer if one is shown.")
                .replace("'", "\\'"),
            "The original payment was confirmed first. The speed-up attempt had no effect and cost no fee.",
            "Included · %d confirmation",
            "Included · %d confirmations",
            // Batch 9 SwapPicker safety copy, verbatim
            // (unverified-token interstitial).
            "Unverified token",
            ("Anyone can create a token with this name. This token is not in the " +
                "wallet's bundled registry, so its name and symbol come from the " +
                "contract itself and have not been checked.").replace("'", "\\'"),
            "Use unverified token",
            // Batch 9 Collectibles safety copy, verbatim
            // (spam explainer, transfer pipeline, preflight).
            "These look like spam airdrops. They stay hidden until you unhide them.",
            "The transfer goes through the same checked send pipeline as funds: simulated first, signed only if it would succeed. It cannot be undone.",
            "The zero address can't receive a collectible.".replace("'", "\\'"),
            "The transfer would fail on-chain, so it isn't offered.".replace("'", "\\'"),
            "This NFT stays on %1\$s; sending does not bridge it.",
            "Swipe to send NFT",
            "1 hidden as suspected spam — review below",
            "%d hidden as suspected spam — review below",
            // Batch 9 Discover/GlobalSearch honesty copy.
            "Not connected — tap Connect in the site",
            "Canonical links only. A listing is not a safety verdict — check the address. Every request needs your approval.",
            "Not recognised — check it in Add Token.",
            // Batch 9 More password copy, verbatim.
            "Anyone holding your unlocked phone will be able to open this wallet. Your wallet stays encrypted and your password still protects sensitive actions.",
            "Wrong password — try again.",
            // Batch 9 Receive safety copy, verbatim
            // (same-address network warning).
            "Send %1\$s on %2\$s. This account uses the same address on every supported EVM network — the QR above encodes %2\$s.",
            "That address could not be derived — showing this account's own address."
                .replace("'", "\\'"),
            // Batch 10 Learn honesty copy, verbatim.
            "Couldn\\'t update articles — showing guides.",
            "Opens %1\$s inside this wallet.",
            // Batch 10 AddToken safety copy, verbatim
            // (fake-name warning, UNSCREENED verdict,
            // save-failure honesty; format args stand
            // where the symbol interpolates).
            "Names can be faked — even \\\"USDC\\\". Only the mint " +
                "address proves a token. Check it against the official source.",
            "Names can be faked — even \\\"USDC\\\". Only the contract " +
                "address proves a token. Check it against the official source.",
            "No name or symbol was found on-chain for this mint. " +
                "Only add it if the mint address above is exactly right.",
            "Safety check passed",
            "The token safety check could not be completed, so this token is " +
                "UNSCREENED. A check that does not finish is treated as a failed check, not a passed one.",
            "Couldn\\'t add %1\$s to your wallet — nothing was added. Try again.",
            // Batch 10 ReplacementReview safety copy,
            // verbatim (race semantics, requote, outcome
            // guidance; swipe labels).
            "Speed up this payment",
            "Same payment, higher fee. Only the first to confirm takes effect.",
            "Attempt to cancel this payment",
            "Sends 0 %1\$s to yourself. Works only if it confirms first — until then, either could.",
            "The network rejected the replacement: its fee is below the " +
                "minimum increase over the current attempt. The fee has been " +
                "re-quoted — review it before trying again.",
            "Swipe to speed up",
            "Swipe to attempt cancellation",
            "Payment cancelled",
            "The cancellation was confirmed first. The original payment will not take effect.",
            "This transaction couldn\\'t be found on the network. It may have " +
                "been dropped from the network\\'s waiting pool, or the network may " +
                "still be holding it. Check it in the explorer before sending the " +
                "payment again.",
            "This transaction number has already been used on this account, " +
                "so this payment can no longer be sped up or cancelled from here.",
            "The original payment was confirmed first. The speed-up attempt had no effect and cost no fee.",
            "The original payment was confirmed first. The cancellation attempt had no effect and cost no fee.",
            // Batch 10 Contacts honesty copy, verbatim
            // (loaded-history scope; editor validation).
            "From the history this app has loaded for the current account. " +
                "A network whose history isn\\'t loaded contributes nothing here.",
            "Every address must be a valid EVM address.",
            // Batch 11 Approvals safety copy, verbatim
            // (incomplete-check honesty, revoke outcomes,
            // explainer; format args stand where the
            // symbol/hash interpolate).
            "Check incomplete — some approvals may be missing.",
            "No approvals found — check incomplete.",
            "Revoke sent for %1\$s — it takes effect once the " +
                "transaction confirms (%2\$s).",
            "The revoke transaction for %1\$s failed on-chain — " +
                "the approval is still live (%2\$s).",
            "%d unlimited",
            "Revoking removes the permission and costs a network " +
                "fee — the amount is shown before you confirm. " +
                "This checks every token and collectibles " +
                "collection on one network at a time, including " +
                "tokens this wallet doesn\\'t track, over the " +
                "last 2,000,000 blocks. Approvals granted " +
                "before that aren\\'t shown.",
            // Batch 11 PoisoningTakeover safety copy,
            // verbatim (lookalike warning + acknowledgement).
            "Similar address, not the same",
            "This address shares its first and last characters " +
                "with one you have used before, but the full " +
                "address is different. Compare every character " +
                "before continuing.",
            "I checked the full entered address with the recipient.",
            "Continue with entered address",
            "Part of this address looks familiar",
            "The full address is different. Check it before sending.",
            // Batch 11 InAppBrowser safety copy, verbatim
            // (view-only connect dialog, clean load errors,
            // insecure-link refusal).
            "Use Connect in the site",
            "Those connect links can\\'t open here. Use the " +
                "site\\'s own Connect button and choose Bawa " +
                "wallet — every request needs your approval.",
            "Couldn\\'t load %1\$s. Check your connection and try again.",
            "Couldn\\'t load %1\$s securely, so it wasn\\'t opened.",
            "This link isn\\'t a secure web address.",
            "Secure connection",
            // Batch 11 SimulationCard safety copy, verbatim.
            "Simulation",
            "Expected balance changes",
            "We couldn\\'t estimate the result of this transaction.",
            "No simulation ran for this review.",
            "This transaction is likely to fail: %1\$s",
            // Batch 11 AddressBlock/Keypad labels, verbatim.
            "Show address, QR and copy options",
            "Address QR code",
            "Decimal point",
            "Amount %1\$s",
            // Batch 12 safety/honesty copy, verbatim
            // (allowlist gate, step-up legs, scan refusals,
            // directory provenance; format args stand
            // where the chain/name/count interpolate).
            "This account has no extended public key.",
            "Receive address QR code",
            "Web link not supported",
            "Camera couldn\\'t start — paste the code below instead.",
            "Centre one QR code",
            "Password confirmed.",
            "Fingerprint confirmed.",
            "Fingerprint check didn\\'t complete.",
            "First payment to this address",
            "Your contacts and past payments couldn\\'t be read, so this " +
                "address couldn\\'t be checked against them.",
            "This address is not in your contacts, isn\\'t one of your " +
                "accounts, and you haven\\'t confirmed a payment to it on " +
                "%1\$s before.",
            "You entered %1\$s. Trust is checked against the address " +
                "it resolves to, not the name.",
            "I checked that this is the address I mean to pay.",
            "Network directory (%1\$d)",
            "+ %1\$d more in directory — keep typing",
            "Entries from the public chainid.network dataset, bundled on " +
                "4 Dec 2026 and extended on 9 Dec 2026 with eight chains " +
                "from Gem Wallet\\'s MIT core data. The RPC is still " +
                "checked live before the network is saved.",
            "Clear search",
            "Refreshing",
            // Batch 13 policy-fed safety copy, verbatim
            // (send prepare/broadcast lines, clean-error
            // lines, unknown-impact banner; format args
            // stand where the symbol/subject interpolate).
            "Not enough %1\$s to cover the amount plus the network fee.",
            "The simulation says this transaction would revert, so it was not signed.",
            "The network could not be reached to run the checks. " +
                "Nothing was signed — try again.",
            "Could not prepare this transaction.",
            "The network refused this transaction — it would revert.",
            "It may have been sent — check Activity before retrying.",
            "Too many requests right now. Wait a moment and try again.",
            "No %1\$s found.",
            "That file couldn\\'t be read. Check the file and password.",
            "Import failed. Check the file and password, then try again.",
            "Couldn\\'t load %1\$s. Check your connection and try again.",
            "Couldn\\'t connect. Check your connection and try again.",
            "No further detail is available for this failure.",
            "Price impact couldn\\'t be calculated — this quote has no usable " +
                "dollar values, so it can\\'t be checked against the " +
                "price-impact limits. This swap is blocked. Get a new " +
                "quote to continue.",
            "Price impact couldn\\'t be calculated.",
        )) {
            assertTrue("missing EN copy: $copy", en.contains(copy))
        }
    }

    @Test
    fun policyFedLinesLiveInResourcesNotKotlin() {
        // Batch 13: the three policy files classify and return
        // LocalizedLine resources; their English display lines
        // must not creep back as Kotlin literals. Classification
        // keys (authored prefixes, transport/rejected markers)
        // are not display copy and stay.
        val javaRoot = File(resDir(), "../java/com/bawa/wallet")
        val policies = mapOf(
            "send/SendErrorPolicy.kt" to listOf(
                "send_error_insufficient_funds",
                "send_error_prepare_reverted",
                "send_error_prepare_unreachable",
                "send_error_prepare_unknown",
                "send_error_broadcast_reverted",
                "send_error_broadcast_outcome_unknown",
            ),
            "ui/CleanErrors.kt" to listOf(
                "clean_error_rate_limited",
                "clean_error_not_found_load",
                "clean_error_generic_load",
                "clean_error_unreachable_load",
                "clean_error_generic_details",
            ),
            "swap/ImpactPolicy.kt" to listOf(
                "swap_impact_unknown_banner",
                "swap_impact_unknown_cta_reason",
            ),
        )
        for ((rel, keys) in policies) {
            val src = File(javaRoot, rel).readText()
            for (key in keys) {
                assertTrue("$rel must reference R.string.$key", src.contains("R.string.$key"))
            }
        }
        val displayLines = listOf(
            "Not enough \$nativeSymbol",
            "The simulation says this transaction would revert",
            "Could not prepare this transaction.",
            "It may have been sent — check Activity",
            "Too many requests right now.",
            "No further detail is available",
            "Price impact couldn't be calculated",
        )
        for (rel in policies.keys) {
            val src = File(javaRoot, rel).readText()
            for (line in displayLines) {
                assertTrue("$rel hardcodes display line: $line", !src.contains(line))
            }
        }
    }
}

