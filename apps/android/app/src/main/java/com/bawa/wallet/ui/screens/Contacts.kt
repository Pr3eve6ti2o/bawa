package com.bawa.wallet.ui.screens

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.data.ContactShaping
import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.ContactHistory
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.qr.AddressValidation
import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.IdenticonPolicy
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.formatTokenAmount
import com.bawa.wallet.ui.theme.asFigures
import java.math.BigDecimal
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.SizeTokens

/**
 * G28 (wave-4 W4-12, gap-audit F6): contact pages. The address
 * book's rows grow into a page per person: every address they
 * have (with its chain scope), an optional note, Send and Share
 * per address, and the contact's activity joined from the U11
 * corpus ([ContactHistory]) — the history this app has loaded
 * for the current account, stated as such on the page.
 *
 * Send leaves through the same door as every other prefilled
 * send (AppRoot sets pendingScanned, the G15/G27 mechanism), so
 * the send flow's gates, screening and poisoning defence apply
 * unchanged; nothing on this page signs or sends anything
 * itself. The page never edits the poisoning corpus semantics:
 * it READS the contacts; exact matches stay clear and
 * lookalikes stay dangerous exactly as G14/G18 defined.
 */
@Composable
fun ContactsScreen(
    vm: WalletViewModel,
    onBack: () -> Unit,
    onSendToAddress: (address: String, chainId: Long?) -> Unit,
    onOpenActivityEntry: (chainId: Long, hash: String) -> Unit,
    initialAddress: String? = null,
) {
    val contacts by vm.contacts.collectAsState()
    val sections by vm.activityChains.collectAsState()
    val assets by vm.assets.collectAsState()
    val fiatDisplay by vm.fiatDisplay.collectAsState()
    val context = LocalContext.current
    val shareAddressTitle = stringResource(R.string.contacts_share_address)

    var selectedId by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }

    // A Settings row tap arrives with an address; resolve it to
    // the contact that holds it, once contacts have loaded.
    LaunchedEffect(contacts, initialAddress) {
        val wanted = initialAddress ?: return@LaunchedEffect
        if (selectedId == null) {
            selectedId = contacts.firstOrNull { contact ->
                contact.addresses.any { it.address.equals(wanted, ignoreCase = true) }
            }?.id
        }
    }

    val selected = contacts.firstOrNull { it.id == selectedId }
    // The contact's activity comes from the feed corpus; load it
    // when a page opens (the Activity screen's own entry load).
    LaunchedEffect(selectedId) {
        if (selectedId != null) vm.loadActivity()
    }

    when {
        creating || (editing && selected != null) -> {
            ContactEditorContent(
                initial = if (creating) null else selected,
                onSave = { name, note, addresses ->
                    vm.saveContact(
                        contactId = if (creating) null else selected?.id,
                        name = name,
                        note = note,
                        addresses = addresses,
                    )
                    creating = false
                    editing = false
                },
                onDelete = if (creating) {
                    null
                } else {
                    selected?.let { contact ->
                        {
                            vm.deleteContact(contact.id)
                            editing = false
                            selectedId = null
                        }
                    }
                },
                onBack = { creating = false; editing = false },
            )
        }
        selected != null -> {
            val prices = remember(assets) { ActivityFeed.priceIndex(assets) }
            val entries = remember(selected, sections, prices) {
                ContactHistory.entriesFor(
                    selected.addresses.map { it.address }, sections, prices,
                )
            }
            ContactPageContent(
                contact = selected,
                entries = entries,
                totals = ContactHistory.totals(entries),
                fiatCurrency = fiatDisplay.currency,
                fxRate = fiatDisplay.rate,
                onSend = { record -> onSendToAddress(record.address, record.chainId) },
                onShare = { address ->
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, address)
                    }
                    context.startActivity(
                        android.content.Intent.createChooser(intent, shareAddressTitle),
                    )
                },
                onOpenEntry = { entry -> onOpenActivityEntry(entry.item.chainId, entry.item.hash) },
                onEdit = { editing = true },
                onBack = { selectedId = null },
            )
        }
        else -> {
            ContactsContent(
                contacts = contacts,
                onOpen = { selectedId = it.id },
                onAdd = { creating = true },
                onBack = onBack,
            )
        }
    }
}

@Composable
fun ContactsContent(
    contacts: List<ContactRecord>,
    onOpen: (ContactRecord) -> Unit,
    onAdd: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseTopBar(title = stringResource(R.string.common_contacts), onBack = onBack, wrapTitle = true)
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = if (contacts.isEmpty()) Arrangement.Center else Arrangement.Top,
        ) {
            if (contacts.isEmpty()) {
                HouseStateBlock(
                    heading = stringResource(R.string.contacts_no_contacts_yet_add_one_here_or_save_an_address_from_setting),
                    detail = stringResource(R.string.contacts_save_address_detail),
                    art = { EmptyStateArt(EmptyScene.CONTACTS, SizeTokens.EmptyArt) },
                )
            } else {
                HouseGroupCard {
                    contacts.forEachIndexed { index, contact ->
                        // DSGN-018: HouseRow grammar (leading disc,
                        // title, glanceable address subtitle, hairline,
                        // 48 dp floor) replaces the bespoke Card row.
                        HouseRow(
                            title = contact.name,
                            titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
                            subtitle = if (contact.addresses.size == 1) {
                                val only = contact.addresses[0].address
                                "${only.take(10)}…${only.takeLast(8)}"
                            } else {
                                pluralStringResource(R.plurals.contacts_addresses, contact.addresses.size, contact.addresses.size)
                            },
                            // Wave17: address/count identity
                            // subtitle body strength full ink.
                            subtitleStrong = true,
                            chevron = true,
                            showDivider = index < contacts.lastIndex,
                            testTag = "contact-row-${contact.id}",
                            onClick = { onOpen(contact) },
                            leading = {
                                contact.addresses.firstOrNull()?.let { ContactIdenticon(it.address, SizeTokens.IconDisc) }
                            },
                        )
                    }
                }
            }
        }
        HousePrimaryButton(
            label = stringResource(R.string.contacts_add_contact),
            testTag = "contact-add",
            onClick = onAdd,
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun ContactPageContent(
    contact: ContactRecord,
    entries: List<FeedEntry>,
    totals: ContactHistory.Totals,
    fiatCurrency: FiatCurrency,
    fxRate: BigDecimal,
    onSend: (com.bawa.wallet.data.ContactAddressRecord) -> Unit,
    onShare: (String) -> Unit,
    onOpenEntry: (FeedEntry) -> Unit,
    onEdit: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseTopBar(
            title = stringResource(R.string.common_contacts),
            wrapTitle = true,
            onBack = onBack,
            backContentDescription = stringResource(R.string.common_contacts),
        )
        // MAKEOVER IV B4: identity panel — identicon,
        // name and note in one filled group; Send
        // is the page's primary action below it.
        HouseGroupCard {
            Row(
                // Wave38: identicon aligns with the first name line.
                verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                contact.addresses.firstOrNull()?.let { ContactIdenticon(it.address, SizeTokens.ActionTile) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        contact.name,
                        style = MaterialTheme.typography.headlineSmall,
                        // Wave24: contact identity explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave38: contact name identity uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.testTag("contact-page-name"),
                    )
                }
            }
            if (contact.note.isNotBlank()) {
                Spacer(Modifier.height(Spacing.sm))
                // Wave23: note explicit full ink.
                Text(
                    contact.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // Wave38: contact note uncapped explicit.
                    maxLines = Int.MAX_VALUE,
                )
            }
        }
        val sendLabel = stringResource(R.string.contacts_send)
        val shareLabel = stringResource(R.string.contacts_share)
        val measure = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelLarge
        val buttonWidth = with(LocalDensity.current) {
            maxOf(measure.measure(sendLabel, style).size.width, measure.measure(shareLabel, style).size.width).toDp() + Spacing.xl * 2
        }
        contact.addresses.forEachIndexed { index, record ->
            HouseSectionLabel(
                if (record.chainId == null) {
                    stringResource(R.string.contacts_address_all_evm)
                } else {
                    stringResource(
                        R.string.contacts_address_network,
                        Chain.ALL.firstOrNull { it.chainId == record.chainId }?.name
                            ?: stringResource(R.string.contacts_network_fallback, record.chainId ?: 0L),
                    )
                },
            )
            AddressBlock(address = record.address, testTag = "contact-address-$index")
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = if (buttonWidth * 2 + Spacing.sm <= maxWidth) 2 else 1,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    HousePrimaryButton(
                        label = sendLabel,
                        modifier = Modifier.weight(1f),
                        testTag = "contact-send-$index",
                        onClick = { onSend(record) },
                    )
                    HouseSecondaryButton(
                        label = shareLabel,
                        modifier = Modifier.weight(1f),
                        testTag = "contact-share-$index",
                        onClick = { onShare(record.address) },
                    )
                }
            }
        }

        HouseTextButton(
            label = stringResource(R.string.contacts_edit_contact),
            modifier = Modifier.fillMaxWidth(),
            testTag = "contact-edit",
            onClick = onEdit,
        )
        HouseSectionLabel(stringResource(R.string.contacts_activity_with, contact.name))
        // F6 totals: counts from the loaded corpus only — the
        // scope sentence below says exactly that.
        val sentPart = if (totals.sentCount > 0) {
            pluralStringResource(R.plurals.contacts_sent_times, totals.sentCount, totals.sentCount)
        } else null
        val receivedPart = if (totals.receivedCount > 0) {
            pluralStringResource(R.plurals.contacts_received_times, totals.receivedCount, totals.receivedCount)
        } else null
        val selfPart = if (totals.selfCount > 0) {
            stringResource(R.string.contacts_to_self, totals.selfCount)
        } else null
        val lastInteractionPart = totals.lastInteractionMillis?.let {
            stringResource(
                R.string.contacts_last_interaction,
                SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(it)),
            )
        }
        val totalsParts = buildList {
            sentPart?.let { add(it) }
            receivedPart?.let { add(it) }
            selfPart?.let { add(it) }
            lastInteractionPart?.let { add(it) }
        }
        if (totalsParts.isNotEmpty()) {
            Text(
                totalsParts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave38: totals disclosure uncapped explicit.
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.testTag("contact-totals"),
            )
        }
        Text(
            // Wave13: completeness scope is a disclosure —
            // full ink bodyMedium, never grey small print.
            stringResource(R.string.contacts_history_scope),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave38: scope disclosure uncapped explicit.
            maxLines = Int.MAX_VALUE,
        )
        if (entries.isEmpty()) {
            Text(stringResource(R.string.contacts_no_loaded_activity_with_this_contact_yet),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave38: empty-activity verdict uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
        val shown = entries.take(50)
        shown.forEach { entry ->
            ContactActivityRow(
                entry = entry,
                fiatCurrency = fiatCurrency,
                fxRate = fxRate,
                onClick = { onOpenEntry(entry) },
            )
        }
        if (entries.size > shown.size) {
            Text(
                stringResource(R.string.contacts_showing_recent, shown.size, entries.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave38: showing-recent disclosure uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
    }
}

/** One contact-activity row: the feed's verb + signed amount
 *  grammar (B23), with the chain and date named. Fiat appears
 *  only when the feed's price index priced the entry — the
 *  ContactHistory join already applied that guard. History is
 *  outside the S1 mask boundary, like the feed itself.
 *
 *  MK-4: the row takes the one row grammar — flat on a
 *  hairline, like the Activity feed's rows (DU-3) and the
 *  token page's history rows (P5) — retiring the tinted Card
 *  this row kept. Content, order and the tap are unchanged;
 *  the amount takes the mono role like the feed's (MK-1). */
@Composable
private fun ContactActivityRow(
    entry: FeedEntry,
    fiatCurrency: FiatCurrency,
    fxRate: BigDecimal,
    onClick: () -> Unit,
) {
    val item = entry.item
    val chain = entry.chain
    val decimals = ActivityFeed.decimalsFor(item, chain)
    val symbol = ActivityFeed.symbolFor(item, chain)
    val outgoing = item.direction == Direction.OUT
    Column(
        modifier = Modifier.fillMaxWidth()
            // Wave31: contact row ripple clipped to
            // card radius + paired onSurface ink.
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                role = Role.Button, onClick = onClick,
            )
            // Wave7: one TalkBack node per row, like HouseRow.
            .semantics(mergeDescendants = true) {},
    ) {
        HouseValuePair(
            modifier = Modifier.heightIn(min = SizeTokens.RowMinHeight).padding(vertical = Spacing.sm),
            leading = {
                Column {
                    Text(ActivityFeed.verbFor(item.direction), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface) // Wave24: verb explicit full ink.
                    Text(
                        // AUD-050: an undated item says so (the
                        // feed's label) — never an epoch date.
                        "${chain.name} · ${item.timestampMillis?.let { SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(it)) } ?: ActivityFeed.UNKNOWN_DATE_LABEL}",
                        // Wave13: chain + date identify the
                        // entry — bodyMedium full ink.
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
            trailing = {
                Column(horizontalAlignment = Alignment.End) {
                    if (decimals != null) {
                        val amount = runCatching { BigInteger(item.valueRaw) }.getOrDefault(BigInteger.ZERO)
                        Text(
                            (if (outgoing) "−" else "+") + formatTokenAmount(amount, decimals, symbol),
                            style = MaterialTheme.typography.bodyMedium.asFigures(),
                            // Wave24: amount money explicit full
                            // ink, as the fiat sibling claimed.
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.End,
                        )
                    }
                    entry.fiatUsd?.let {
                        Text(
                            com.bawa.wallet.ui.FiatMoney.formatAmount(it, fiatCurrency, fxRate),
                            // Wave13: fiat figure full ink
                            // bodyMedium like the amount above.
                            style = MaterialTheme.typography.bodyMedium.asFigures(),
                            textAlign = TextAlign.End,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
        )
        androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/** The contact editor: name, note, and the address set with a
 *  per-address chain scope (the PickerField pattern). Saving
 *  validates the way the Settings form does — a message, not a
 *  silent refusal. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun ContactEditorContent(
    initial: ContactRecord?,
    onSave: (name: String, note: String, addresses: List<Pair<String, Long?>>) -> Unit,
    onDelete: (() -> Unit)?,
    onBack: () -> Unit,
    // W2C2: create-mode prefill (the allowlist gate's Add to
    // contacts hand-off) — used only when [initial] is null:
    // the resolved address, never an ENS name as an address,
    // and the entered name as the suggested contact name.
    initialName: String = "",
    initialAddress: String? = null,
) {
    var name by remember { mutableStateOf(initial?.name ?: initialName) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var rows by remember {
        mutableStateOf<List<Pair<String, Long?>>>(
            initial?.addresses?.map { it.address to it.chainId }
                ?: listOf((initialAddress ?: "") to null),
        )
    }
    var message by remember { mutableStateOf<String?>(null) }
    // DS-3 (X6): the slot the message renders in, set
    // beside the message at each save-validation site —
    // the name error is the name field's, the address
    // errors belong to an address row (the first invalid
    // one, so the string renders exactly once). Strings
    // and validation order are exactly as shipped.
    var messageOnName by remember { mutableStateOf(false) }
    var messageRow by remember { mutableStateOf(-1) }
    // BH-221/BH-704: any edit clears the save-validation
    // message — it described the old input and must not stay
    // on screen (or block the eye) after the input is fixed.
    fun clearMessage() { message = null }
    // Save is pinned; the invalid field may be above the visible rows.
    val invalidField = remember { BringIntoViewRequester() }
    LaunchedEffect(message, messageRow) {
        if (message != null) invalidField.bringIntoView()
    }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val allEvmNetworks = stringResource(R.string.contacts_all_evm_networks)
    val chainOptions = remember(allEvmNetworks) { listOf(allEvmNetworks) + Chain.ALL.map { it.name } }

    Column(Modifier.fillMaxSize().imePadding().padding(Spacing.lg)) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            HouseTopBar(
                title = if (initial == null) {
                    stringResource(R.string.contacts_add_contact)
                } else {
                    stringResource(R.string.contacts_edit_contact)
                },
                onBack = onBack,
                wrapTitle = true,
            )
            HouseField(
                value = name, onValueChange = { name = it; clearMessage() },
                label = stringResource(R.string.contacts_name),
                singleLine = true,
                error = message?.takeIf { messageOnName },
                errorTextModifier = Modifier.bringIntoViewRequester(invalidField),
                reserveSupportingSlot = true,
                modifier = Modifier.fillMaxWidth().testTag("contact-name-field"),
            )
            HouseField(
                value = note, onValueChange = { note = it },
                label = stringResource(R.string.contacts_note_optional),
                modifier = Modifier.fillMaxWidth().testTag("contact-note-field"),
            )
            rows.forEachIndexed { index, (address, chainId) ->
                HouseField(
                    value = address,
                    onValueChange = { value ->
                        rows = rows.mapIndexed { i, row -> if (i == index) value to row.second else row }
                        clearMessage()
                    },
                    label = stringResource(R.string.contacts_address_number, index + 1),
                    singleLine = true,
                    error = message?.takeIf { !messageOnName && messageRow == index },
                    errorTextModifier = Modifier.bringIntoViewRequester(invalidField),
                    reserveSupportingSlot = true,
                    trailingIcon = {
                        HouseTextButton(
                            label = stringResource(R.string.contacts_paste),
                            onClick = {
                                clipboard.getText()?.text?.trim()?.let { pasted ->
                                    rows = rows.mapIndexed { i, row ->
                                        if (i == index) pasted to row.second else row
                                    }
                                    clearMessage()
                                }
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("contact-address-field-$index"),
                )
                // DL-245: a stored chainId that is no longer in
                // Chain.ALL used to be coerced to the FIRST chain
                // (indexOfFirst −1 → coerceAtLeast(0) → index 1),
                // mislabelling the row and silently re-scoping it
                // on re-save. It now gets its own honest option,
                // and picking it keeps the stored chainId.
                val knownIndex = if (chainId == null) -1 else Chain.ALL.indexOfFirst { it.chainId == chainId }
                val rowOptions = if (chainId != null && knownIndex < 0) {
                    chainOptions + stringResource(R.string.contacts_unknown_network, chainId)
                } else {
                    chainOptions
                }
                HousePickerField(
                    strongMenuOption = true,
                    label = stringResource(R.string.contacts_network),
                    value = rowOptions[
                        when {
                            chainId == null -> 0
                            knownIndex >= 0 -> 1 + knownIndex
                            else -> chainOptions.size // the unknown-network entry
                        }
                    ],
                    options = rowOptions,
                    onSelect = { picked ->
                        val scoped = when {
                            picked == 0 -> null
                            picked <= Chain.ALL.size -> Chain.ALL[picked - 1].chainId
                            else -> chainId // the unknown-network entry: keep as stored
                        }
                        rows = rows.mapIndexed { i, row -> if (i == index) row.first to scoped else row }
                        clearMessage()
                    },
                )
                if (rows.size > 1) {
                    HouseTextButton(
                        label = stringResource(R.string.contacts_remove_this_address),
                        destructive = true,
                        edgeAligned = true,
                        onClick = {
                            rows = rows.filterIndexed { i, _ -> i != index }
                            clearMessage()
                        },
                    )
                }
            }
            HouseTextButton(
                label = stringResource(R.string.contacts_add_another_address),
                edgeAligned = true,
                onClick = { rows = rows + ("" to null); clearMessage() },
            )
            if (onDelete != null) {
                var confirmDelete by remember { mutableStateOf(false) }
                if (!confirmDelete) {
                    HouseTextButton(
                        label = stringResource(R.string.contacts_delete_contact),
                        destructive = true,
                        edgeAligned = true,
                        testTag = "contact-delete",
                        onClick = { confirmDelete = true },
                    )
                } else {
                    // The first tap's location now offers Cancel, not immediate deletion.
                    HouseTextButton(
                        label = stringResource(R.string.common_cancel),
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "contact-delete-cancel",
                        onClick = { confirmDelete = false },
                    )
                    HousePrimaryButton(
                        label = stringResource(R.string.contacts_delete_contact),
                        destructive = true,
                        testTag = "contact-delete",
                        onClick = onDelete,
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.md))
        val enterNameMessage = stringResource(R.string.contacts_enter_name)
        val enterAddressMessage = stringResource(R.string.contacts_enter_address)
        val everyAddressValidMessage = stringResource(R.string.contacts_every_address_valid)
        HousePrimaryButton(
            label = stringResource(R.string.contacts_save_contact),
            testTag = "contact-save",
            onClick = {
                val filled = rows.filter { it.first.isNotBlank() }
                when {
                    ContactShaping.cleanName(name).isBlank() -> {
                        message = enterNameMessage
                        messageOnName = true
                        messageRow = -1
                    }
                    filled.isEmpty() -> {
                        message = enterAddressMessage
                        messageOnName = false
                        messageRow = 0
                    }
                    filled.any { !AddressValidation.isValidEvmAddress(it.first.trim()) } -> {
                        message = everyAddressValidMessage
                        messageOnName = false
                        messageRow = rows.indexOfFirst {
                            it.first.isNotBlank() &&
                                !AddressValidation.isValidEvmAddress(it.first.trim())
                        }
                    }
                    else -> onSave(name, note, filled)
                }
            },
        )
    }
}

/** The deterministic address glyph (IdenticonPolicy's cells +
 *  hue, drawn). A recognition aid beside a name — never a
 *  substitute for the address itself, which the page always
 *  shows in full via AddressBlock. */
@Composable
fun ContactIdenticon(address: String, size: androidx.compose.ui.unit.Dp) {
    val cells = remember(address) { IdenticonPolicy.cells(address) }
    val hue = remember(address) { IdenticonPolicy.hue(address) }
    val foreground = Color.hsv(hue, 0.55f, 0.72f)
    val background = Color.hsv(hue, 0.18f, 0.92f)
    Canvas(
        modifier = Modifier.size(size)
            .clip(MaterialTheme.shapes.medium),
    ) {
        drawRect(background)
        val cell = this.size.minDimension / IdenticonPolicy.GRID
        cells.forEachIndexed { index, filled ->
            if (filled) {
                val row = index / IdenticonPolicy.GRID
                val col = index % IdenticonPolicy.GRID
                drawRect(
                    color = foreground,
                    topLeft = Offset(col * cell, row * cell),
                    size = Size(cell, cell),
                )
            }
        }
    }
}
