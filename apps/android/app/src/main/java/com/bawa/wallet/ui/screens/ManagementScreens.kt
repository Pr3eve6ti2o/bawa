package com.bawa.wallet.ui.screens

// Send / Transactions / Networks / Wallets / Security.
//
// Layout (Phase 2, Lane C §8):
// - Send: the structured form is kept, and the review step gains
//   Rabby-style risk rows (explicit chain label, full recipient,
//   fee) — layout only, no risk scoring invented, no signing added.
// - Transaction history is also where Track lives on Android: the
//   lookup form comes FIRST and the guide second (Lane C §8), so the
//   14-screen contract is kept without adding a fifteenth screen —
//   the catalogue's screen 10/11 are history/detail, and lookup is
//   a function of history, not a new destination.
// - Network selection (Step 3): every network comes from the
//   registry — 87 mainnet chains + 4 testnets — each row with its
//   real logo, name and RPC count. Mainnet is the programme default.

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.bawa.wallet.core.Chain
import com.bawa.wallet.data.HistoryResult
import com.bawa.wallet.ui.ChainLogo
import com.bawa.wallet.ui.OutlineActionButton
import com.bawa.wallet.ui.PrimaryButton
import com.bawa.wallet.ui.ScanTarget
import com.bawa.wallet.ui.Screen
import com.bawa.wallet.ui.ScreenHeader
import com.bawa.wallet.ui.TestnetBadge
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.scanner.QrCodeScanner

@Composable
fun SendScreen(vm: WalletViewModel) {
    // DA-152: Send hides while locked, like WalletManagementScreen
    // and PortfolioScreen — the prefilled recipient and payment
    // summary must not show on a locked screen (a deep link used to
    // open Send while locked, and goBack could also land here from
    // the stack). The state is collected unconditionally above the
    // branch, so the collect order never changes across recompositions.
    val locked by vm.locked.collectAsState()
    val selectedChain by vm.selectedChain.collectAsState()
    val sendRecipient by vm.sendRecipient.collectAsState()
    val scannedPayment by vm.scannedPayment.collectAsState()
    val scanTarget by vm.scanTarget.collectAsState()
    val scanError by vm.scanError.collectAsState()

    if (locked) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ScreenHeader(title = "Send", onBack = { vm.goBack() })
            Text("Locked — send details are hidden until you unlock.")
            Button(onClick = { vm.unlock() }) { Text("Unlock") }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ScreenHeader(title = "Send", onBack = { vm.goBack() })
            Text(
                text = "Sending is not implemented in this starter. " +
                    "The engine can sign a frozen payload, but no send flow calls it and there is no broadcast."
            )
            // The chain the review rows describe, chosen explicitly —
            // no silent switching (catalogue §6/§7). One active chain,
            // shared with Receive, Transactions and Import (F13).
            Text("Active chain", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(Chain.BTC, Chain.ETH, Chain.TRX).forEach { chain ->
                    if (chain == selectedChain) {
                        Button(onClick = { vm.selectChain(chain) }, modifier = Modifier.weight(1f)) {
                            Text(chain.name)
                        }
                    } else {
                        OutlinedButton(onClick = { vm.selectChain(chain) }, modifier = Modifier.weight(1f)) {
                            Text(chain.name)
                        }
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Future procedure — not implemented",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "frozen intent → human-readable details → " +
                            "validate payload against intent → broadcast the exact signed payload"
                    )
                }
            }
            // The recipient is editable and can be filled by scanning
            // a QR code (Step 6). The amount stays disabled: there is
            // no send to complete, so no amount can be acted on.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = sendRecipient,
                    onValueChange = { vm.setSendRecipient(it) },
                    label = { Text("Recipient") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { vm.openScanner(ScanTarget.SendRecipient) }) {
                    Text("Scan")
                }
            }
            scanError?.let { error ->
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedTextField(
                value = "",
                onValueChange = {},
                enabled = false,
                label = { Text("Amount") },
                modifier = Modifier.fillMaxWidth()
            )
            // Review risk rows (Rabby Approval / SecurityListItem shape,
            // layout only): the exact values the user would approve, shown
            // before any Review button could exist. Nothing here is a
            // risk score — the amount is empty because the form is.
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Review — check before you send",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text("Chain: ${selectedChain.name} (${vm.chainNetworkLabel(selectedChain) ?: "Mainnet"})")
                    Text(
                        "Recipient: " + if (sendRecipient.isBlank()) {
                            "not entered — the full address will be shown here."
                        } else {
                            sendRecipient
                        }
                    )
                    // A scanned payment URI prefills the request
                    // here (survey follow-through Lane 4): the amount
                    // stays a prefill only — sending is not
                    // implemented, so nothing here can be acted on.
                    if (scannedPayment != null) {
                        Text(
                            vm.scannedPaymentSummary()
                                ?: "Requested: see scanned payment link."
                        )
                    } else {
                        Text("Amount: not entered.")
                    }
                    Text("Fee: not available — fee estimation is not implemented.")
                }
            }
            PrimaryButton(title = "Review", enabled = false, onClick = {})
            OutlineActionButton(title = "Receive", onClick = { vm.navigate(Screen.Receive) })
        }
        // Scanner overlay: covers the screen while open; Close exits
        // without scanning anything.
        if (scanTarget == ScanTarget.SendRecipient) {
            Box(modifier = Modifier.fillMaxSize()) {
                QrCodeScanner(
                    onScanned = { vm.onScanned(it) },
                    onError = { vm.onScanError(it) }
                )
                Button(
                    onClick = { vm.closeScanner() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
                ) { Text("Close") }
            }
        }
    }
}

@Composable
fun TransactionHistoryScreen(vm: WalletViewModel) {
    // Track lives here: lookup first, guide second (Lane C §8).
    var hash by rememberSaveable { mutableStateOf("") }
    var lookupMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedChain by vm.selectedChain.collectAsState()
    val history by vm.history.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val lookupResult by vm.lookupResult.collectAsState()
    val lookupHash by vm.lookupHash.collectAsState()

    LaunchedEffect(selectedChain) { vm.refreshLiveData(setOf(selectedChain)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(title = "Transactions", onBack = { vm.goBack() })
        Text("Track a transaction", style = MaterialTheme.typography.titleMedium)
        Text("Active chain", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(Chain.BTC, Chain.ETH, Chain.TRX).forEach { chain ->
                if (chain == selectedChain) {
                    Button(onClick = { vm.selectChain(chain) }, modifier = Modifier.weight(1f)) {
                        Text(chain.name)
                    }
                } else {
                    OutlinedButton(onClick = { vm.selectChain(chain) }, modifier = Modifier.weight(1f)) {
                        Text(chain.name)
                    }
                }
            }
        }
        OutlinedTextField(
            value = hash,
            onValueChange = {
                hash = it
                lookupMessage = null
            },
            label = { Text("Transaction hash") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                if (hash.isBlank()) {
                    lookupMessage = "Enter a transaction hash to look it up."
                } else {
                    lookupMessage = null
                    vm.requestLookup(selectedChain, hash)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Look up")
        }
        lookupMessage?.let { message ->
            Text(text = message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // The lookup answer: the record with its distinct status, an
        // honest not-found, or the provider's reason.
        when (val result = lookupResult) {
            is HistoryResult.Available -> {
                if (result.transactions.isEmpty()) {
                    Text("Transaction not found on ${selectedChain.name}.")
                } else {
                    result.transactions.forEach { tx ->
                        Card(
                            modifier = Modifier.fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    vm.openTransactionDetail(tx.hash, selectedChain)
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "${tx.hash.take(12)}…${tx.hash.takeLast(8)}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "Status: ${tx.status.name}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
            is HistoryResult.Unavailable -> {
                if (lookupHash.isNotEmpty()) {
                    Text(text = result.reason, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            null -> {
                // No lookup has run yet.
            }
        }
        Text("History", style = MaterialTheme.typography.titleMedium)
        when (val chainHistory = history[selectedChain]) {
            is HistoryResult.Available -> {
                if (chainHistory.transactions.isEmpty()) {
                    Text("No transactions for this address.")
                } else {
                    chainHistory.transactions.take(20).forEach { tx ->
                        Card(
                            modifier = Modifier.fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    vm.openTransactionDetail(tx.hash, selectedChain)
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "${tx.hash.take(12)}…${tx.hash.takeLast(8)}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "Status: ${tx.status.name}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    if (chainHistory.transactions.size > 20) {
                        Text(
                            "Showing 20 of ${chainHistory.transactions.size}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            is HistoryResult.Unavailable -> {
                Text(
                    text = chainHistory.reason,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            null -> {
                Text(
                    if (selectedChain in refreshing) "Loading…"
                    else "No transaction history — no live data was fetched yet."
                )
            }
        }
        Text(
            text = "How tracking works: paste a hash from the chain you received it on, " +
                "and the lookup checks that chain's indexer. Statuses stay distinct — " +
                "pending, included, confirmed and failed are never merged.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun TransactionDetailScreen(vm: WalletViewModel) {
    val requestedId by vm.detailTxId.collectAsState()
    val requestedChain by vm.detailTxChain.collectAsState()
    val lookupResult by vm.detailLookupResult.collectAsState()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(requestedId, requestedChain) {
        val id = requestedId
        val chain = requestedChain
        if (id != null && chain != null) vm.lookupDetailTransaction(chain, id)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(
            title = "Transaction details",
            onBack = { vm.goBack() }
        )
        val id = requestedId
        val chain = requestedChain
        if (id == null || chain == null) {
            Text("No transaction selected.")
        } else {
            Text("Transaction: $id")
            Text("Chain: ${chain.name}")
            when (val result = lookupResult) {
                is HistoryResult.Available -> {
                    if (result.transactions.isEmpty()) {
                        Text("Transaction not found on ${chain.name}.")
                    } else {
                        result.transactions.forEach { tx ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        tx.hash,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    // The four statuses stay distinct.
                                    Text("Status: ${tx.status.name}")
                                    tx.explorerUrl?.let { url ->
                                        Text(
                                            "Explorer: $url",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            textDecoration = TextDecoration.Underline,
                                            modifier = Modifier.clickable { uriHandler.openUri(url) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                is HistoryResult.Unavailable -> {
                    Text(text = result.reason, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                null -> {
                    Text("Looking up…")
                }
            }
        }
        OutlinedButton(onClick = { vm.goBack() }) {
            Text("Back")
        }
    }
}

// Network directory (Step 3): every network comes from the registry —
// 87 mainnet chains + 4 testnets — instead of the hardcoded 3-testnet
// list. Mainnet is the programme default. This screen is a directory,
// not a selector: the rows are not clickable and there is no selected
// network to persist, because the wallet is watch-only per chain and
// there is nothing to switch (F11). The 87 mainnet rows compose lazily
// (F17).
@Composable
fun NetworkSelectionScreen(vm: WalletViewModel) {
    val chains by vm.registryChains.collectAsState()
    val testnets by vm.registryTestnets.collectAsState()

    if (!vm.registryLoaded) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ScreenHeader(title = "Networks", onBack = { vm.goBack() })
            Text("Network list unavailable — the registry did not load.")
            Text(
                text = "A directory of the networks in this build — " +
                    "the wallet is watch-only per chain, so there is nothing to switch."
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { ScreenHeader(title = "Networks", onBack = { vm.goBack() }) }
        item { Text("Mainnet — ${chains.size} networks from the registry.") }
        item {
            Text(
                text = "A directory of the networks in this build — " +
                    "the wallet is watch-only per chain, so there is nothing to switch."
            )
        }
        item { Text("Mainnet", style = MaterialTheme.typography.titleMedium) }
        items(chains) { record ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ChainLogo(
                        record.id,
                        record.symbol.take(1),
                        MaterialTheme.colorScheme.surfaceVariant,
                        sizeDp = 36,
                        fallbackTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = record.name,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${record.symbol} · ${record.rpcEndpoints.size} RPC endpoints",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        item { Text("Testnets", style = MaterialTheme.typography.titleMedium) }
        items(testnets) { testnet ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ChainLogo(
                        testnet.id,
                        testnet.symbol.take(1),
                        MaterialTheme.colorScheme.surfaceVariant,
                        sizeDp = 36,
                        fallbackTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = testnet.devnetName,
                            style = MaterialTheme.typography.titleMedium
                        )
                        TestnetBadge()
                    }
                }
            }
        }
    }
}

/**
 * The xpub as shown on the Wallets screen: first 12 + "…" + last 8.
 * The full xpub is never displayed — it derives every address in the
 * wallet. Short inputs (not a real xpub) show the first 4 + "…" only,
 * so no short string is ever shown in full either.
 */
fun truncateXpubForDisplay(xpub: String): String =
    if (xpub.length <= 20) xpub.take(4) + "…" else "${xpub.take(12)}…${xpub.takeLast(8)}"

@Composable
fun WalletManagementScreen(vm: WalletViewModel) {
    val locked by vm.locked.collectAsState()
    val wallets by vm.wallets.collectAsState()
    var pendingRemove by rememberSaveable { mutableStateOf<Chain?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(title = "Wallets", onBack = { vm.goBack() })
        if (locked) {
            Text("Locked — wallets are hidden.")
        } else {
            val importedWallets = wallets.mapNotNull { (chain, wallet) ->
                wallet?.let { chain to it }
            }

            if (importedWallets.isEmpty()) {
                Text("No watch-only wallets have been imported.")
                Button(onClick = { vm.navigate(Screen.ImportWallet) }) {
                    Text("Import wallet")
                }
            } else {
                importedWallets.forEach { (chain, wallet) ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Chain: ${chain.name}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(text = "Label: ${wallet.label}")
                            Text(
                                text = "Extended public key: " +
                                    truncateXpubForDisplay(wallet.xpub)
                            )
                            OutlinedButton(onClick = { pendingRemove = chain }) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }
        Text(
            text = "Imported watch-only wallets are saved on this device. " +
                "Only extended public keys are stored — never secrets, " +
                "anywhere in this starter."
        )
        pendingRemove?.let { chain ->
            AlertDialog(
                onDismissRequest = { pendingRemove = null },
                title = { Text("Remove wallet?") },
                text = {
                    Text(
                        "Remove the ${chain.name} watch-only wallet? " +
                            "Its live data will be cleared."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        vm.removeWallet(chain)
                        pendingRemove = null
                    }) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRemove = null }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
fun SecuritySettingsScreen(vm: WalletViewModel) {
    val locked by vm.locked.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(title = "Security & backup", onBack = { vm.goBack() })
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "What this starter does not do",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "• No mnemonic generation or storage\n" +
                        "• No private keys\n" +
                        "• No signing flow (the engine can sign a frozen payload, but no send flow calls it)\n" +
                        "• No vault\n" +
                        "• No PIN"
                )
            }
        }
        if (locked) {
            Text("Locked — wallets are hidden.")
            Button(onClick = { vm.unlock() }) {
                Text("Unlock")
            }
        } else {
            Button(onClick = { vm.lock() }) {
                Text("Lock app")
            }
        }
        Text(
            text = "Locking is a UI state only — it hides wallets in memory " +
                "and is NOT a security boundary."
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Real backup procedure",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Read the procedure for backing up a real wallet. " +
                        "This starter has no mnemonic to back up."
                )
                OutlineActionButton(
                    title = "View backup procedure",
                    onClick = { vm.navigate(Screen.MnemonicBackup) }
                )
            }
        }
    }
}
