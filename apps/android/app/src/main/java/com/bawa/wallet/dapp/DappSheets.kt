package com.bawa.wallet.dapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.StepUpRequiredException
import com.bawa.wallet.ui.screens.HouseAckRow
import com.bawa.wallet.ui.screens.HouseBanner
import com.bawa.wallet.ui.screens.HouseBannerTone
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.HouseSheetTitle
import com.bawa.wallet.ui.screens.SwipeToConfirm
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import java.math.BigInteger

/**
 * CONNECT3H approval sheets. House components only
 * (HouseSheet/HouseSheetTitle/HouseBanner/HouseAckRow +
 * SwipeToConfirm with verb tap alternative — one shared
 * enablement value, armed only when every acknowledgement
 * is ticked and the transaction is prepared).
 *
 * The origin host is the most prominent text on every
 * sheet, wrapping in full, never ellipsised (auditor C2):
 * it is the one fact that decides whether to approve.
 * Reject is always a full-width peer of approve; dismiss,
 * back and tap-outside all reject (C12).
 */
@Composable
fun DappApprovalSheet(
    session: DappSession,
    pending: DappSession.Pending,
    queuedCount: Int,
) {
    var stepUpNotice by remember(pending) { mutableStateOf<String?>(null) }
    var working by remember(pending) { mutableStateOf(false) }

    fun guard(action: () -> Unit) {
        if (working) return
        try {
            action()
            working = true
        } catch (e: StepUpRequiredException) {
            stepUpNotice = "Complete the security check, then confirm again."
        } catch (e: Exception) {
            // Watch-only / device-trust / revalidation
            // refusals land here: nothing signed, sheet stays
            // open with a clean explanation, user rejects.
            working = false
            stepUpNotice = "This request could not be completed. " +
                "Nothing was signed."
        }
    }

    HouseSheet(onDismissRequest = { session.reject(pending) }) {
            when (pending) {
                is DappSession.ConnectPending -> ConnectSheet(
                    pending = pending,
                    queuedCount = queuedCount,
                    working = working,
                    onConnect = { account ->
                        guard { session.approveConnect(pending, account) }
                    },
                    onReject = { session.reject(pending) },
                )
                is DappSession.SwitchChainPending -> SwitchChainSheet(
                    pending = pending,
                    queuedCount = queuedCount,
                    working = working,
                    onApprove = { guard { session.approveSwitchChain(pending) } },
                    onReject = { session.reject(pending) },
                )
                is DappSession.PersonalSignPending -> PersonalSignSheet(
                    pending = pending,
                    queuedCount = queuedCount,
                    working = working,
                    stepUpNotice = stepUpNotice,
                    onApprove = { guard { session.approvePersonalSign(pending) } },
                    onReject = { session.reject(pending) },
                )
                is DappSession.TypedSignPending -> TypedSignSheet(
                    pending = pending,
                    queuedCount = queuedCount,
                    working = working,
                    stepUpNotice = stepUpNotice,
                    onApprove = { guard { session.approveTypedSign(pending) } },
                    onReject = { session.reject(pending) },
                )
                is DappSession.SendTxPending -> SendTxSheet(
                    session = session,
                    pending = pending,
                    queuedCount = queuedCount,
                    working = working,
                    stepUpNotice = stepUpNotice,
                    onApprove = { guard { session.approveSendTx(pending) } },
                    onReject = { session.reject(pending) },
                )
            }
    }
}

/**
 * ANATOMYFIX VH-311/312: facts scroll, actions pin.
 * The shipped sheet put every fact, warning, account row
 * and both buttons in one scrolling column; with four
 * accounts the Reject button rested clipped to a 9.5dp
 * sliver at the screen bottom — the safe action least
 * visible on a safety sheet. Now the evidence scrolls in
 * the space left and Connect/Sign + Reject are pinned
 * full-height below it at every font scale, width and
 * orientation. The 92% height cap keeps the sheet's top
 * (and drag handle) on screen in landscape/font 2.0.
 */
@Composable
private fun SheetLayout(
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
    actions: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val screenHeightDp =
        androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = (screenHeightDp * 92 / 100).dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            content = content,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .houseSheetPadding()
                .padding(top = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            content = actions,
        )
    }
}

@Composable
private fun OriginHeader(origin: DappOrigin, action: String) {
    HouseSheetTitle(title = action)
    Text(
        origin.host,
        style = MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.Bold,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = Int.MAX_VALUE,
        modifier = Modifier.testTag("dapp-origin-host"),
    )
    if (origin.host.contains("xn--")) {
        HouseBanner(
            text = "This address uses punycode (xn--), which can imitate " +
                "another site's name. Check every character.",
            tone = HouseBannerTone.DANGER,
            testTag = "dapp-punycode-warning",
        )
    }
}

@Composable
private fun QueuedLine(queuedCount: Int) {
    if (queuedCount > 0) {
        Text(
            "$queuedCount more request${if (queuedCount == 1) "" else "s"} waiting",
            style = MaterialTheme.typography.bodyMedium,
            // Integration2 OSV: queued-request state, house ink.
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("dapp-queued-count"),
        )
    }
}

@Composable
private fun RejectButton(onReject: () -> Unit) {
    HouseSecondaryButton(
        label = "Reject",
        modifier = Modifier.fillMaxWidth(),
        testTag = "dapp-reject",
        onClick = onReject,
    )
}

@Composable
private fun RiskBanners(risks: List<DappRisk>) {
    for (risk in risks) {
        HouseBanner(
            text = "${risk.title}. ${risk.detail}",
            tone = if (risk.requiresAck) {
                HouseBannerTone.DANGER
            } else {
                HouseBannerTone.CAUTION
            },
            testTag = "dapp-risk",
        )
    }
}

/**
 * Ack checkboxes for every requiresAck risk. State is the
 * caller's (hoisted above SheetLayout so the pinned
 * actions can read all-ticked before composition order
 * matters — VH-311 layout).
 */
@Composable
private fun RiskAckRows(
    ackRisks: List<DappRisk>,
    ticked: Set<Int>,
    onTickedChange: (Set<Int>) -> Unit,
) {
    ackRisks.forEachIndexed { index, risk ->
        HouseAckRow(
            text = "I understand: ${risk.title.lowercase()}",
            checked = index in ticked,
            onCheckedChange = { checked ->
                onTickedChange(if (checked) ticked + index else ticked - index)
            },
            testTag = "dapp-risk-ack-$index",
        )
    }
}

@Composable
private fun FactRow(label: String, value: String, mono: Boolean = false) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = Int.MAX_VALUE,
        )
    }
}

@Composable
private fun ConnectSheet(
    pending: DappSession.ConnectPending,
    queuedCount: Int,
    working: Boolean,
    onConnect: (DappSession.Account) -> Unit,
    onReject: () -> Unit,
) {
    var selected by remember(pending) {
        mutableStateOf(pending.accounts.first())
    }
    var firstUseAck by remember(pending) { mutableStateOf(!pending.firstUse) }
    SheetLayout(content = {
    OriginHeader(pending.origin, "Connect site?")
    QueuedLine(queuedCount)
    HouseBanner(
        text = pending.phishingLine,
        tone = HouseBannerTone.CAUTION,
        testTag = "dapp-phishing-line",
    )
    Text(
        "This site can see your account address and ask you to sign. " +
            "It cannot move funds without your approval on each request.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    FactRow("Network", "${pending.chain.name} (chain ${pending.chain.chainId})")
    Text(
        "Account",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    for (account in pending.accounts) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Spacing.xxl + Spacing.lg)
                // Wave32: connect radio ripple clipped
                // to card radius + paired ink.
                .clip(MaterialTheme.shapes.medium)
                .selectable(
                    selected = account.index == selected.index,
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    role = Role.RadioButton,
                ) { selected = account }
                .testTag("dapp-account-${account.index}"),
            // Wave34: connect radio aligns with the
            // first identity line at large font.
            verticalAlignment = if (
                androidx.compose.ui.platform.LocalDensity
                    .current.fontScale > 1.15f
            ) {
                Alignment.Top
            } else {
                Alignment.CenterVertically
            },
        ) {
            // Wave28: connect radio explicit house
            // colours, not library defaults.
            RadioButton(
                selected = account.index == selected.index,
                // Wave32: row owns the choice; no second
                // TalkBack stop/ripple on the glyph.
                onClick = null,
                colors = androidx.compose.material3
                    .RadioButtonDefaults.colors(
                        selectedColor = MaterialTheme
                            .colorScheme.primary,
                        unselectedColor = MaterialTheme
                            .colorScheme.outline,
                        disabledSelectedColor = MaterialTheme
                            .colorScheme.outline,
                        disabledUnselectedColor = MaterialTheme
                            .colorScheme.outline,
                    ),
            )
            Spacer(Modifier.padding(horizontal = Spacing.xs))
            Column {
                Text(
                    account.name,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    account.address,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    // Wave18: granted account address
                    // identity full ink, not grey.
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = Int.MAX_VALUE,
                )
            }
        }
    }
    if (pending.firstUse) {
        HouseAckRow(
            text = "First connection: a connected site can request " +
                "signatures and transactions. Every request still needs " +
                "your approval, and you can disconnect any time.",
            checked = firstUseAck,
            onCheckedChange = { firstUseAck = it },
            testTag = "dapp-first-use-ack",
        )
    }
    }, actions = {
    HousePrimaryButton(
        label = "Connect",
        enabled = firstUseAck && !working,
        working = working,
        testTag = "dapp-connect-approve",
        onClick = { onConnect(selected) },
    )
    RejectButton(onReject)
    })
}

@Composable
private fun SwitchChainSheet(
    pending: DappSession.SwitchChainPending,
    queuedCount: Int,
    working: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    SheetLayout(content = {
    OriginHeader(pending.origin, "Switch network?")
    QueuedLine(queuedCount)
    Text(
        "This site wants to use ${pending.to.name} (chain ${pending.to.chainId}) " +
            "instead of ${pending.from.name} (chain ${pending.from.chainId}). " +
            "This changes the network for this site only.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    }, actions = {
    HousePrimaryButton(
        label = "Switch",
        enabled = !working,
        working = working,
        testTag = "dapp-switch-approve",
        onClick = onApprove,
    )
    RejectButton(onReject)
    })
}

@Composable
private fun SignActions(
    verb: String,
    armed: Boolean,
    working: Boolean,
    stepUpNotice: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    if (stepUpNotice != null) {
        HouseBanner(
            text = stepUpNotice,
            tone = HouseBannerTone.CAUTION,
            testTag = "dapp-stepup-notice",
        )
    }
    SwipeToConfirm(
        label = "Swipe to $verb",
        armed = armed && !working,
        onConfirm = onApprove,
        testTagPrefix = "dapp-swipe",
    )
    HousePrimaryButton(
        label = verb.replaceFirstChar { it.uppercase() },
        enabled = armed && !working,
        working = working,
        testTag = "dapp-sign-approve",
        onClick = onApprove,
    )
    RejectButton(onReject)
}

@Composable
private fun PersonalSignSheet(
    pending: DappSession.PersonalSignPending,
    queuedCount: Int,
    working: Boolean,
    stepUpNotice: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val ackRisks = pending.risks.filter { it.requiresAck }
    var ticked by remember(pending) { mutableStateOf(setOf<Int>()) }
    SheetLayout(content = {
    OriginHeader(pending.origin, "Sign message?")
    QueuedLine(queuedCount)
    FactRow("Account", pending.account, mono = true)
    FactRow("Network", "${pending.chain.name} (chain ${pending.chain.chainId})")
    RiskBanners(pending.risks)
    if (pending.readable != null) {
        Text(
            pending.readable,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = Int.MAX_VALUE,
            modifier = Modifier.testTag("dapp-message-text"),
        )
    } else {
        Text(
            Hex.bytesToHex(pending.message),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = Int.MAX_VALUE,
            modifier = Modifier.testTag("dapp-message-hex"),
        )
    }
    RiskAckRows(ackRisks, ticked) { ticked = it }
    }, actions = {
    SignActions(
        verb = "sign",
        armed = ticked.size == ackRisks.size,
        working = working,
        stepUpNotice = stepUpNotice,
        onApprove = onApprove,
        onReject = onReject,
    )
    })
}

@Composable
private fun TypedSignSheet(
    pending: DappSession.TypedSignPending,
    queuedCount: Int,
    working: Boolean,
    stepUpNotice: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val ackRisks = pending.risks.filter { it.requiresAck }
    var ticked by remember(pending) { mutableStateOf(setOf<Int>()) }
    SheetLayout(content = {
    OriginHeader(pending.origin, "Sign typed data?")
    QueuedLine(queuedCount)
    FactRow("Account", pending.account, mono = true)
    FactRow("Network", "${pending.chain.name} (chain ${pending.chain.chainId})")
    val domain = pending.typed.domain
    fun domainText(name: String): String? =
        (domain[name] as? kotlinx.serialization.json.JsonPrimitive)
            ?.content?.takeIf { it.isNotBlank() }
    domainText("name")?.let { FactRow("Domain", it) }
    domainText("version")?.let { FactRow("Domain version", it) }
    domainText("verifyingContract")?.let {
        FactRow("Verifying contract", it, mono = true)
    }
    FactRow("Type", pending.typed.primaryType)
    RiskBanners(pending.risks)
    for ((name, value) in pending.lines) {
        FactRow(name, value, mono = value.startsWith("0x"))
    }
    RiskAckRows(ackRisks, ticked) { ticked = it }
    }, actions = {
    SignActions(
        verb = "sign",
        armed = ticked.size == ackRisks.size,
        working = working,
        stepUpNotice = stepUpNotice,
        onApprove = onApprove,
        onReject = onReject,
    )
    })
}

@Composable
private fun SendTxSheet(
    session: DappSession,
    pending: DappSession.SendTxPending,
    queuedCount: Int,
    working: Boolean,
    stepUpNotice: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val prep by pending.prep.collectAsState()
    var screenAck by remember(pending) { mutableStateOf(false) }
    var showData by remember(pending) { mutableStateOf(false) }
    val ackRisks = pending.risks.filter { it.requiresAck }
    var ticked by remember(pending) { mutableStateOf(setOf<Int>()) }
    val ready = prep as? DappSession.TxPrep.Ready
    val armed = ready != null && ticked.size == ackRisks.size &&
        (!session.screenRequiresAck(ready) || screenAck)
    SheetLayout(content = {
    OriginHeader(pending.origin, "Confirm transaction?")
    QueuedLine(queuedCount)
    FactRow("Network", "${pending.chain.name} (chain ${pending.chain.chainId})")
    FactRow("From", pending.account, mono = true)
    FactRow("To", pending.request.to, mono = true)
    if (pending.request.value.signum() > 0) {
        FactRow(
            "Amount",
            exactNative(
                pending.request.value,
                pending.chain.nativeDecimals,
                pending.chain.nativeSymbol,
            ),
            mono = true,
        )
    }
    // Wave3 listing↔tx binding line: shown before prep
    // outcome, so even a prepare failure (insufficient
    // balance) still tells the user whether the site's
    // transaction matched the listing they opened.
    pending.listingBinding?.let { binding ->
        HouseBanner(
            text = binding.line,
            tone = if (binding.verdict ==
                com.bawa.wallet.dapp.Seaport.Verdict.MATCH
            ) {
                HouseBannerTone.CAUTION
            } else {
                HouseBannerTone.DANGER
            },
            testTag = "dapp-listing-binding",
        )
    }
    RiskBanners(pending.risks)
    when (val current = prep) {
        is DappSession.TxPrep.Preparing -> {
            Text(
                "Checking this transaction on-chain…",
                style = MaterialTheme.typography.bodyLarge,
                // Wave18: checking status fact full ink.
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("dapp-tx-preparing"),
            )
        }
        is DappSession.TxPrep.Failed -> {
            HouseBanner(
                text = current.message,
                tone = HouseBannerTone.DANGER,
                testTag = "dapp-tx-failed",
            )
        }
        is DappSession.TxPrep.Ready -> {
            for (line in current.changes) {
                Text(
                    line,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("dapp-tx-change"),
                )
            }
            val fee = current.intent.gasLimit * current.intent.maxFeePerGas
            FactRow(
                "Network fee (up to)",
                exactNative(fee, pending.chain.nativeDecimals, pending.chain.nativeSymbol) +
                    if (current.intent.l1Fee == null) " + L1 fee (unknown)" else "",
                mono = true,
            )
            when {
                current.screenOff -> HouseBanner(
                    text = "Recipient screening is off in Defense settings.",
                    tone = HouseBannerTone.CAUTION,
                    testTag = "dapp-screen-off",
                )
                current.screen == null -> HouseBanner(
                    text = "Recipient screening could not run.",
                    tone = HouseBannerTone.CAUTION,
                    testTag = "dapp-screen-unavailable",
                )
                current.screen.level == ScreenLevel.DANGER -> HouseBanner(
                    text = "Recipient screening flagged danger" +
                        flagsSuffix(current.screen.flags) + ".",
                    tone = HouseBannerTone.DANGER,
                    testTag = "dapp-screen-danger",
                )
                current.screen.level == ScreenLevel.CAUTION -> HouseBanner(
                    text = "Recipient screening flagged caution" +
                        flagsSuffix(current.screen.flags) + ".",
                    tone = HouseBannerTone.CAUTION,
                    testTag = "dapp-screen-caution",
                )
                current.screen.level == ScreenLevel.UNAVAILABLE -> HouseBanner(
                    text = "Recipient could not be screened" +
                        flagsSuffix(current.screen.flags) + ".",
                    tone = HouseBannerTone.CAUTION,
                    testTag = "dapp-screen-unavailable",
                )
                else -> Unit
            }
            if (session.screenRequiresAck(current)) {
                HouseAckRow(
                    text = "I understand the screening result above",
                    checked = screenAck,
                    onCheckedChange = { screenAck = it },
                    testTag = "dapp-screen-ack",
                )
            }
            if (pending.request.data.isNotEmpty()) {
                HouseSecondaryButton(
                    label = if (showData) "Hide data" else "Show data",
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "dapp-tx-data-toggle",
                    onClick = { showData = !showData },
                )
                if (showData) {
                    Text(
                        Hex.bytesToHex(pending.request.data),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        // Wave18: revealed calldata trust
                        // fact full ink, not grey.
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.testTag("dapp-tx-data"),
                    )
                }
            }
        }
    }
    RiskAckRows(ackRisks, ticked) { ticked = it }
    }, actions = {
    SignActions(
        verb = "send",
        armed = armed,
        working = working,
        stepUpNotice = stepUpNotice,
        onApprove = onApprove,
        onReject = onReject,
    )
    })
}

private fun flagsSuffix(flags: List<String>): String =
    if (flags.isEmpty()) "" else ": " + flags.joinToString(", ")

private fun exactNative(raw: BigInteger, decimals: Int, symbol: String): String {
    val value = BigDecimal(raw).movePointLeft(decimals).stripTrailingZeros()
    return "${value.toPlainString()} $symbol"
}
