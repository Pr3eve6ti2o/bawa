package com.bawa.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.tokens.TokenRepository
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.WalletViewModel
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * RETEST10H: the exact wallet-authored SPL preview refusal
 * lines that may render verbatim (previewSplCustomToken).
 * Anything else takes the CleanErrors line.
 */
internal val SOLANA_PREVIEW_AUTHORED: Set<String> = setOf(
    "That isn't a valid Solana mint address.",
    "No token mint found at that address on Solana.",
    "That address isn't a Solana token mint. Check the mint address and try again.",
)

/** BH-713: local input diagnosis, before any network read.
 *  "0x123" fetched and shrugged ("That couldn't be
 *  checked") because the authored validation message was
 *  flattened by CleanErrors. Format is knowable locally:
 *  diagnose it locally, precisely, like Contacts does. */
enum class AddTokenInputError { INVALID_CONTRACT, INVALID_MINT }

internal fun addTokenInputError(
    isSolana: Boolean,
    contract: String,
): AddTokenInputError? {
    val value = contract.trim()
    if (value.isEmpty()) return null
    return if (isSolana) {
        if (com.bawa.wallet.nonevm.SplTokens.isValidMint(value)) {
            null
        } else {
            AddTokenInputError.INVALID_MINT
        }
    } else {
        if (com.bawa.wallet.qr.AddressValidation
                .isValidEvmAddress(value)
        ) {
            null
        } else {
            AddTokenInputError.INVALID_CONTRACT
        }
    }
}

/**
 * Add Token (B16 screen over the B08 repository layer). The fake-token
 * warning stands above the contract field permanently — anyone can
 * deploy a token with a famous name, so the contract address is the
 * only identity that matters. Symbol/decimals are read from the
 * contract itself and shown locked (never typed by the user), and the
 * GoPlus screen result is shown before the token can be saved.
 *
 * B4 rebuild: one header, consequence banner first, chain selector
 * and contract field (with Paste) in one form grammar, preview as
 * an identity group card (disc + name/symbol + contract), screening
 * verdict and ack unchanged, Add pinned by the same enablement.
 */
@Composable
fun AddTokenScreen(
    vm: WalletViewModel,
    onBack: () -> Unit,
    onDone: () -> Unit,
    // G27: a search hand-off can prefill the contract (and the
    // chain, when the paste/search context knew it). Prefilled
    // is all it is — the preview + screening flow below runs
    // exactly as for a hand-typed address; nothing is added
    // until the user saves it here.
    initialChainId: Long? = null,
    initialContract: String = "",
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = vm.services()
    val clipboard = LocalClipboardManager.current
    // DEEPTEST: Solana rides the same selector as the last
    // entry (index == Chain.ALL.size) — add-by-mint for SPL /
    // pump.fun coins beside the EVM contract flow.
    var chainIndex by remember {
        mutableStateOf(
            when {
                initialChainId == TokenRepository.SOLANA_CHAIN_ID -> Chain.ALL.size
                initialChainId != null -> Chain.ALL
                    .indexOfFirst { it.chainId == initialChainId }
                    .takeIf { it >= 0 } ?: 0
                // BH-004: in-memory draft after a lock;
                // an explicit prefill always wins.
                else -> vm.preservedAddTokenChainIndex ?: 0
            },
        )
    }
    val isSolana = chainIndex >= Chain.ALL.size
    var contract by remember {
        mutableStateOf(initialContract.ifEmpty { vm.preservedAddTokenContract })
    }
    LaunchedEffect(contract, chainIndex) {
        vm.preservedAddTokenContract = contract
        vm.preservedAddTokenChainIndex = chainIndex
    }
    var preview by remember { mutableStateOf<TokenRepository.CustomTokenPreview?>(null) }
    var splPreview by remember {
        mutableStateOf<com.bawa.wallet.nonevm.SplTokenPreview?>(null)
    }
    var addedSpl by remember {
        mutableStateOf<List<com.bawa.wallet.nonevm.CustomSplToken>>(emptyList())
    }
    val fiat by vm.fiatDisplay.collectAsState()
    // BH-702: added Solana tokens (and their Remove) load
    // and show regardless of the selected chain — removal
    // was unreachable when the chain menu's last item
    // (Solana) sat below the fold and would not scroll.
    LaunchedEffect(Unit) {
        addedSpl = runCatching { vm.splCustomTokens() }.getOrDefault(emptyList())
    }
    // BATCH11 (P6 re-drive): EVM preview mirrors the SPL
    // already-added state — re-adding a saved contract said
    // "Add PEPE" again with no hint it was already in the
    // wallet. Same strings, same disabled grammar as SPL.
    var alreadyAddedEvm by remember { mutableStateOf(false) }
    LaunchedEffect(preview) {
        alreadyAddedEvm = preview?.let { p ->
            runCatching { vm.isCustomToken(p.info.chainId, p.info.contract) }
                .getOrDefault(false)
        } ?: false
    }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // JOB5-WAVE2H (F-04): the save leg's own state — a failed
    // save is contained and stated, never an uncaught scope
    // exception with a silently dead tap.
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var ackScreenFailure by remember { mutableStateOf(false) }
    // B17: the Defense screening toggle governs whether the screen runs.
    val screeningOn = app.prefs.getBoolean(com.bawa.wallet.send.DefenseSettings.KEY_SCREENING, true)
    val chain = Chain.ALL[chainIndex.coerceAtMost(Chain.ALL.lastIndex)]

    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        HouseTopBar(
            title = stringResource(R.string.common_add_token),
            onBack = onBack,
            backContentDescription = stringResource(R.string.common_portfolio),
        )
        HousePickerField(
            strongMenuOption = true,
            label = stringResource(R.string.addtoken_chain),
            value = if (isSolana) "Solana" else chain.name,
            options = Chain.ALL.map { it.name } + "Solana",
            onSelect = {
                chainIndex = it
                preview = null
                splPreview = null
                error = null
            },
        )
        // DS-3 (X6): the contract read's failure renders in the
        // field's supporting slot (reserved). B4: Paste rides
        // the field — the contract usually arrives by clipboard.
        HouseField(
            value = contract,
            onValueChange = {
                contract = it.trim(); preview = null; splPreview = null
                // BH-713: a stale diagnosis never outlives
                // the input it diagnosed.
                error = null
            },
            label = if (isSolana) stringResource(R.string.addtoken_mint_address) else stringResource(R.string.common_contract_address),
            error = error,
            reserveSupportingSlot = true,
            singleLine = true,
            trailingIcon = {
                HouseTextButton(
                    label = stringResource(R.string.addtoken_paste),
                    testTag = "addtoken-paste",
                    onClick = {
                        clipboard.getText()?.text?.trim()?.let {
                            contract = it
                            preview = null
                            splPreview = null
                            error = null
                        }
                    },
                )
            },
            modifier = Modifier.fillMaxWidth().testTag("addtoken-contract"),
        )
        val invalidContractText =
            stringResource(R.string.addtoken_invalid_contract)
        val invalidMintText =
            stringResource(R.string.addtoken_invalid_mint)
        HousePrimaryButton(
            label = stringResource(R.string.addtoken_fetch_token_details),
            blockerLabel = if (isSolana) stringResource(R.string.addtoken_enter_mint) else stringResource(R.string.addtoken_enter_contract),
            enabled = contract.isNotBlank() && !busy,
            working = busy,
            testTag = "addtoken-fetch",
            onClick = {
                // BH-713: format first, locally — no network
                // shrug for a malformed contract/mint.
                val inputError = addTokenInputError(isSolana, contract)
                if (inputError != null) {
                    preview = null
                    splPreview = null
                    error = when (inputError) {
                        AddTokenInputError.INVALID_CONTRACT ->
                            invalidContractText
                        AddTokenInputError.INVALID_MINT ->
                            invalidMintText
                    }
                } else {
                busy = true
                error = null
                scope.launch {
                    try {
                        ackScreenFailure = false
                        if (isSolana) {
                            splPreview = vm.previewSplCustomToken(contract)
                        } else {
                            preview = vm.previewCustomToken(chain, contract, screen = screeningOn)
                        }
                    } catch (e: CancellationException) {
                        // JOB5-WAVE2H (F-05): cancellation is
                        // the lifecycle signal, not a read error.
                        throw e
                    } catch (e: Exception) {
                        preview = null
                        splPreview = null
                        // DEEPTEST: mint-validation reasons are
                        // wallet-authored and specific — show
                        // them; transport failures stay clean.
                        // RETEST10H: allowlist the exact authored
                        // lines — exception TYPE alone also
                        // admitted parser IAEs carrying raw
                        // node/JSON text.
                        error = if (isSolana && e.message in SOLANA_PREVIEW_AUTHORED) {
                            e.message
                        } else {
                            com.bawa.wallet.ui.CleanErrors.line(e, com.bawa.wallet.ui.CleanErrors.Context.FORM, context.getString(R.string.clean_subject_token)).resolve(context)
                        }
                    } finally {
                        busy = false
                    }
                }
                }
            },
        )

        HouseBanner(
            // VA-40: shorter, same fact — names can be faked,
            // only the address proves the token.
            text = if (isSolana) {
                stringResource(R.string.addtoken_names_faked_mint)
            } else {
                stringResource(R.string.addtoken_names_faked_contract)
            },
            tone = HouseBannerTone.CAUTION,
        )

        preview?.let { p ->
            val saveErrorText = stringResource(R.string.addtoken_couldnt_add, p.info.symbol)
            AddTokenPreviewContent(
                preview = p,
                chainName = chain.name,
                ackScreenFailure = ackScreenFailure,
                onAckScreenFailure = { ackScreenFailure = it },
                saving = saving,
                saveError = saveError,
                alreadyAdded = alreadyAddedEvm,
                onSave = {
                    saving = true
                    saveError = null
                    scope.launch {
                        try {
                            vm.saveCustomToken(p.info)
                            onDone()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // JOB5-WAVE2H (F-04): contained —
                            // no navigation, no silent tap; the
                            // failure is stated above the button.
                            saveError = saveErrorText
                        } finally {
                            saving = false
                        }
                    }
                },
            )
        }

        // DEEPTEST: SPL preview — identity from the mint
        // account/metadata, price attempted, unpriced stated.
        splPreview?.let { p ->
            val saveErrorText = stringResource(R.string.addtoken_couldnt_add, p.token.symbol)
            val alreadyAdded = addedSpl.any { it.mint == p.token.mint }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                HouseGroupCard {
                    // Wave38: token disc aligns with the first name line at large font.
            Row(verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
                        TokenIcon(
                            symbol = p.token.symbol,
                            // -3 = SPL disc (NonEvm.kt); -2 is
                            // the SOL brand mark itself.
                            chainId = -3L,
                            contract = p.token.mint,
                        )
                        Column(modifier = Modifier.weight(1f).padding(start = Spacing.md)) {
                            Text(p.token.name, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleLarge, /* Wave38: preview name identity uncapped */ maxLines = Int.MAX_VALUE)
                            // Wave14: symbol/network identity full ink.
                            Text(
                                stringResource(R.string.addtoken_symbol_solana, p.token.symbol),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                // Wave38: symbol/network identity uncapped.
                                maxLines = Int.MAX_VALUE,
                            )
                        }
                    }
                    Spacer(Modifier.height(Spacing.md))
                    HouseInfoRow(stringResource(R.string.addtoken_name), p.token.name, /* Wave26: fitted whole */ reflow = true)
                    HouseInfoRow(stringResource(R.string.addtoken_symbol), p.token.symbol, /* Wave26: fitted whole */ reflow = true)
                    HouseInfoRow(
                        stringResource(R.string.addtoken_mint),
                        "${p.token.mint.take(10)}…${p.token.mint.takeLast(8)}",
                        valueMono = true,
                    
            /* Wave26: fitted whole */ reflow = true,
)
                    HouseInfoRow(stringResource(R.string.addtoken_decimals), p.token.decimals.toString(), /* Wave26: fitted whole */ reflow = true)
                    HouseInfoRow(
                        stringResource(R.string.addtoken_price),
                        p.usdPrice?.let { formatUsdPrice(it, fiat.currency, fiat.rate) }
                            ?: stringResource(R.string.addtoken_no_price_yet),
                    
            /* Wave26: fitted whole */ reflow = true,
)
                }
                if (!p.token.named) {
                    HouseBanner(
                        text = stringResource(R.string.addtoken_no_name_onchain),
                        tone = HouseBannerTone.CAUTION,
                    )
                }
                // SA-06: let-binding instead of force-unwrap.
                saveError?.let { saveErrorLine ->
                    HouseBanner(
                        text = saveErrorLine,
                        tone = HouseBannerTone.DANGER,
                        testTag = "addtoken-spl-save-error",
                    )
                }
                HousePrimaryButton(
                    label = if (alreadyAdded) {
                        stringResource(R.string.addtoken_added)
                    } else {
                        stringResource(R.string.addtoken_add_symbol, p.token.symbol)
                    },
                    blockerLabel = stringResource(R.string.addtoken_already_added),
                    enabled = !saving && !alreadyAdded,
                    working = saving,
                    testTag = "addtoken-spl-add",
                    onClick = {
                        saving = true
                        saveError = null
                        scope.launch {
                            try {
                                vm.saveSplCustomToken(p.token)
                                onDone()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                saveError = saveErrorText
                            } finally {
                                saving = false
                            }
                        }
                    },
                )
            }
        }

        // DEEPTEST: remove/re-add — added Solana tokens list
        // with a Remove per row (re-adding is the form above).
        if (addedSpl.isNotEmpty()) {
            HouseSectionLabel(stringResource(R.string.addtoken_added_solana_tokens))
            HouseGroupCard {
                addedSpl.forEachIndexed { index, token ->
                    // Wave6: row floor + hairlines like every
                    // other group list; Remove never squeezes
                    // the name column to nothing.
                    Row(
                        // Wave38: Remove aligns with the first name line.
                        verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = SizeTokens.TouchTarget)
                            .padding(vertical = Spacing.xs),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(token.name, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleMedium, /* Wave38: added name identity uncapped */ maxLines = Int.MAX_VALUE)
                            Text(
                                "${token.symbol} · ${com.bawa.wallet.ui.AddressFormat.preview(token.mint)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                // Wave38: added symbol/mint identity uncapped.
                                maxLines = Int.MAX_VALUE,
                            )
                        }
                        HouseTextButton(
                            label = stringResource(R.string.common_remove),
                            destructive = true,
                            testTag = "addtoken-spl-remove-${token.mint}",
                            onClick = {
                                vm.removeSplCustomToken(token.mint) {
                                    addedSpl = addedSpl.filterNot { it.mint == token.mint }
                                    if (splPreview?.token?.mint == token.mint) {
                                        splPreview = null
                                    }
                                }
                            },
                        )
                    }
                    if (index != addedSpl.lastIndex) {
                        androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

/** B4: the preview + screening verdict + Add, one grammar.
 *  Extracted so the capture harness can render a fabricated
 *  preview; the screen above is its only production caller. */
@Composable
fun AddTokenPreviewContent(
    preview: TokenRepository.CustomTokenPreview,
    chainName: String,
    ackScreenFailure: Boolean,
    onAckScreenFailure: (Boolean) -> Unit,
    saving: Boolean,
    saveError: String?,
    onSave: () -> Unit,
    alreadyAdded: Boolean = false,
) {
    val p = preview
    val scr = p.screen
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        HouseGroupCard {
            // Wave38: token disc aligns with the first name line at large font.
            Row(verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
                TokenIcon(
                    symbol = p.info.symbol,
                    chainId = p.info.chainId,
                    contract = p.info.contract,
                )
                Column(modifier = Modifier.weight(1f).padding(start = Spacing.md)) {
                    Text(p.info.name, color = MaterialTheme.colorScheme.onSurface, /* Wave25 explicit full ink */ style = MaterialTheme.typography.titleLarge, /* Wave38: preview name identity uncapped */ maxLines = Int.MAX_VALUE)
                    Text(
                        stringResource(R.string.addtoken_symbol_chain, p.info.symbol, chainName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave38: symbol/chain identity uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            HouseSectionLabel(
                stringResource(R.string.addtoken_from_the_contract_itself_cannot_be_edited),
            )
            HouseInfoRow(stringResource(R.string.addtoken_name), p.info.name, /* Wave26: fitted whole */ reflow = true)
            HouseInfoRow(stringResource(R.string.addtoken_symbol), p.info.symbol, /* Wave26: fitted whole */ reflow = true)
            HouseInfoRow(
                stringResource(R.string.addtoken_contract),
                "${p.info.contract.take(10)}…${p.info.contract.takeLast(8)}",
                valueMono = true,
            
            /* Wave26: fitted whole */ reflow = true,
)
        }
        when {
            scr != null && scr.failure == null && scr.level == ScreenLevel.SAFE -> {
                // MAKEOVER IV B4: a clean screen says so as a
                // verdict pill, not silence.
                HouseStatusPill(
                    text = stringResource(R.string.addtoken_safety_check_passed),
                    tone = ChipTone.OK,
                    // Wave21: safety verdict wraps whole.
                    wrapLabel = true,
                    modifier = Modifier.testTag("addtoken-screen-safe"),
                )
            }
            scr == null -> {
                HouseBanner(
                    text = stringResource(R.string.addtoken_token_safety_screening_is_off_defense_system_this_token_was),
                    tone = HouseBannerTone.CAUTION,
                )
            }
            scr.failure == com.bawa.wallet.send.FailureKind.PERMANENT -> {
                // B17 taxonomy: a check that did not finish is a failed check.
                HouseBanner(
                    text = stringResource(R.string.addtoken_unscreened),
                    tone = HouseBannerTone.DANGER,
                )
                HouseAckRow(
                    text = stringResource(R.string.addtoken_i_understand_this_token_could_not_be_safety_checked_and_want),
                    checked = ackScreenFailure,
                    onCheckedChange = onAckScreenFailure,
                    testTag = "addtoken-screen-ack",
                )
            }
            scr.failure == com.bawa.wallet.send.FailureKind.TRANSIENT -> {
                HouseBanner(
                    text = stringResource(R.string.addtoken_token_safety_check_unavailable_connection_problem_this_token),
                    tone = HouseBannerTone.CAUTION,
                )
            }
            scr.level != ScreenLevel.SAFE -> {
                HouseBanner(
                    text = stringResource(
                        R.string.addtoken_safety_screen_flags,
                        if (scr.flags.isEmpty()) scr.level.name
                        else scr.flags.joinToString(", "),
                    ),
                    tone = scr.level.toHouseBannerTone(),
                )
            }
        }
        if (saveError != null) {
            // JOB5-WAVE2H (F-04): the save failed and the
            // token was NOT added — stated plainly, with the
            // preview (and this button) still in place.
            HouseBanner(
                text = saveError,
                tone = HouseBannerTone.DANGER,
                testTag = "addtoken-save-error",
            )
        }
        HousePrimaryButton(
            label = if (alreadyAdded) {
                stringResource(R.string.addtoken_added)
            } else {
                stringResource(R.string.addtoken_add_symbol, p.info.symbol)
            },
            blockerLabel = if (alreadyAdded) {
                stringResource(R.string.addtoken_already_added)
            } else {
                stringResource(R.string.addtoken_confirm_risk)
            },
            enabled = !saving && !alreadyAdded &&
                (scr?.failure != com.bawa.wallet.send.FailureKind.PERMANENT || ackScreenFailure),
            working = saving,
            testTag = "addtoken-add",
            onClick = onSave,
        )
    }
}
