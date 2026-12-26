package com.bawa.wallet.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.safeGetBoolean
import com.bawa.wallet.safeGetInt
import com.bawa.wallet.safeGetLong
import com.bawa.wallet.safeGetString
import com.bawa.wallet.safeGetStringSet
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.toChain
import com.bawa.wallet.data.AddressBookEntity
import com.bawa.wallet.data.BalanceEntity
import com.bawa.wallet.data.ContactAddressEntity
import com.bawa.wallet.data.ContactAddressRecord
import com.bawa.wallet.data.ContactDao
import com.bawa.wallet.data.ContactEntity
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.data.ContactShaping
import com.bawa.wallet.data.TxNoteEntity
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.SeedMaterial
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.prices.ChangeCache
import com.bawa.wallet.prices.PriceService
import com.bawa.wallet.prices.ValuationEntry
import com.bawa.wallet.qr.PaymentRequest
import com.bawa.wallet.tokens.TokenInfo
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.vault.AutoLock
import com.bawa.wallet.vault.Vault
import com.bawa.wallet.vault.WalletSecrets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.BigInteger

enum class Gate { NEEDS_WALLET, LOCKED, UNLOCKED, WATCH }

// RC2 password switch prefs (see setPasswordUnlockRequired).
private const val PASSWORD_UNLOCK_PREF = "password_unlock_required"
private const val PASSWORD_WRAP_IV = "password_wrap_iv"
private const val PASSWORD_WRAP_CT = "password_wrap_ct"
private const val PASSWORD_WRAP_ALIAS = "bawa-password-off-wrap"

data class AssetRow(
    val chain: Chain,
    val token: TokenInfo?,
    val symbol: String,
    val name: String,
    val contract: String?,
    val rawBalance: BigInteger,
    val decimals: Int,
    val usdPrice: BigDecimal?,
    val usdValue: BigDecimal?,
    // S8: the asset's 24h market change in percent, when a source
    // actually returned one; null shows no figure (never a guess).
    val changeH24: BigDecimal? = null,
    // VU2: the row's sparkline series — relative price
    // checkpoints derived from the same DexScreener payload's
    // priceChange windows (see SparklinePolicy); null shows no
    // sparkline, the same honest absence as changeH24.
    val sparkSeries: List<BigDecimal>? = null,
    // RP2-3: the DexScreener pair image for this token, when
    // the price payloads carried one — TokenIcon's fallback
    // source after the Trust Wallet path. Null is the honest
    // absence (the initials avatar), never a placeholder URL.
    val iconUrl: String? = null,
) {
    val balanceText: String
        get() = formatTokenAmount(rawBalance, decimals, symbol)
}

/** One derived account (B21): BIP-44 index, display label, address. */
data class AccountUi(val index: Int, val name: String, val address: String)

/**
 * G11: how a token page's stats load ended. FAILED (the fetch
 * threw) and NO_DATA (the source answered: no usable pair) are
 * different page states — the old code conflated them into
 * stats == null, so a dead network and an untraded token read
 * identically.
 */
enum class StatsOutcome { LOADING, OK, NO_DATA, FAILED }

/**
 * G12: the token page footer's approvals state for one asset —
 * the scan outcome (null until the first scan lands) plus the
 * in-flight flag the footer's "checking" state reads.
 */
data class TokenApprovalsUi(
    val assetKey: String,
    val checking: Boolean,
    val scan: com.bawa.wallet.approvals.TokenApprovalScan?,
)

/**
 * G30: the token page's cost-basis state for one asset — the
 * rebuilt pool report (null until the first rebuild lands) plus
 * the in-flight flag. Keyed by asset AND account like the G12
 * approvals state: a result that lands after an account switch
 * is discarded, never shown under the wrong account.
 */
data class TokenPnlUi(
    val assetKey: String,
    val loading: Boolean,
    val report: com.bawa.wallet.accounting.PoolReport?,
)

/**
 * G29: the Positions screen's state for one account — the load
 * outcome (null until the first load lands) plus the in-flight
 * flag. Keyed by owner so an account switch can never render
 * the previous account's positions (the G12 discipline).
 */
data class PositionsUi(
    val owner: String,
    val loading: Boolean,
    val snapshot: com.bawa.wallet.positions.PositionsSnapshot?,
    // RECHECK F4 (DSGN-091): snapshot is the persisted
    // last-known read, not this session's fresh read.
    val stale: Boolean = false,
)

/**
 * IMPORTEDB8 (R11): one Cosmos chain's staking read for the
 * Positions screen. [failed] is the chain's own read
 * failure (named in the UI, never rendered as empty);
 * [delegations] empty with failed=false is the chain's
 * attestation that nothing is delegated.
 */
data class CosmosStakingChainUi(
    val kind: String,
    val name: String,
    val symbol: String,
    val decimals: Int,
    val delegations: List<com.bawa.wallet.nonevm.CosmosDelegation>,
    val rewardsRaw: java.math.BigDecimal,
    val failed: Boolean,
    // OP-R11-ACTIONS: unbonding entries (locked until their
    // completion time), read with the delegations. Defaulted
    // so fixtures keep compiling; a failed read marks the
    // chain failed exactly like the other two legs.
    val unbonding: List<com.bawa.wallet.nonevm.CosmosUnbonding> = emptyList(),
)

/**
 * IMPORTEDB8 (R11): the Cosmos staking section's state, keyed
 * by derivation account index (the G12 discipline — a load
 * landing after an account switch is discarded).
 */
data class CosmosStakingUi(
    val accountIndex: Int,
    val loading: Boolean,
    val chains: List<CosmosStakingChainUi>,
)

/**
 * PR-2: the token page Security section's state for one
 * asset (or, keyed by mint, one SPL token) — the policy's
 * worded signals once the reads land; null signals while
 * they run. Keyed like the G12/G30 states so a result that
 * lands after the page moved on is discarded, never shown
 * under the wrong token.
 */
data class TokenSecurityUi(
    val assetKey: String,
    val loading: Boolean,
    val signals: List<com.bawa.wallet.ui.TokenSecurityPolicy.Signal>?,
    // SIMP (token-detail enrichment): the raw facts behind
    // the signals that the section now also renders as
    // plain rows — the owner address when the owner read
    // settled HELD, and the token's total supply when the
    // Blockscout record carried one. Defaulted null (the
    // SPL twin and every fixture keep the pre-SIMP state);
    // null renders no row, never a placeholder.
    val ownerAddress: String? = null,
    val totalSupplyRaw: java.math.BigInteger? = null,
    // Batch 3: SPL supply decimals (getTokenSupply).
    val supplyDecimals: Int? = null,
)

/** Batch 3: CoinGecko token-details state, keyed like
 *  [TokenSecurityUi]; null details = unlisted/unavailable
 *  (rows absent, never an error). */
data class TokenDetailsUi(
    val assetKey: String,
    val details: com.bawa.wallet.market.TokenDetails?,
)

/** Token-page market state (B20): stats + chart for one asset/range. */
data class AssetMarketUi(
    val assetKey: String,
    val stats: com.bawa.wallet.market.PairStats?,
    val points: List<com.bawa.wallet.market.ChartPoint>,
    val range: com.bawa.wallet.market.ChartRange,
    val loading: Boolean,
    // U12: the same OHLCV response's candles, for the token page's
    // Line/Candles toggle. Defaulted so existing constructions
    // (the loading publish below) compile unchanged.
    val candles: List<com.bawa.wallet.market.Candle> = emptyList(),
    // G11: outcome + fetch times for the per-section freshness
    // badges (SectionFreshness). statsAtMillis is set only when
    // stats actually landed; chartFailed marks a chart fetch
    // that threw (vs. one that legitimately returned no rows).
    val statsOutcome: StatsOutcome = StatsOutcome.OK,
    val statsAtMillis: Long? = null,
    val chartAtMillis: Long? = null,
    val chartFailed: Boolean = false,
    // PR-2 (plan 2.5): the stats pool's own 24H volume delta
    // vs the previous 24H, from its GeckoTerminal hourly
    // candles. Null whenever the candles cannot honestly
    // support it — the volume row then stays a level.
    val volumeDeltaH24: java.math.BigDecimal? = null,
    // QA-003: the fetched series contradicted the page's own
    // price beyond the sanity band and was discarded — the
    // chart section states unavailability instead of
    // plotting another scale's series.
    val chartUnusable: Boolean = false,
    // Batch 8: one price-consistent bucket even at
    // 1-minute aggregation — minutes-old token, not a
    // failure. The chart section states the reason.
    val chartTooNew: Boolean = false,
    // RECHECK F1: points are the QA2-003 checkpoint fallback
    // (24h/6h/1h/now), not bucketed OHLCV — the renderer must
    // not apply hourly gap-breaking to it (that left only the
    // last segment drawn). Defaulted for existing constructions.
    val chartIsFallback: Boolean = false,
)

/**
 * G2: one eth_feeHistory sample behind the home strip's Fees
 * cell — per-block totals (base fee + p50 priority) for the
 * sampled chain, with the moment they were read. The band itself
 * is FeeBandPolicy's decision at render time, so a sample ages
 * into Unavailable on its own.
 */
data class HomeFeeSample(
    val totals: List<BigInteger>,
    val sampledAtMillis: Long,
    val chainName: String,
)

fun formatTokenAmount(raw: BigInteger, decimals: Int, symbol: String): String {
    // B7 audit (HIGH): decimals can arrive from an indexer /
    // aggregator (history, LI.FI fees) unbounded — a negative
    // value throws in TEN.pow and a huge one allocates an
    // unbounded integer, crashing the money screen (a poison
    // history row re-crashes every Activity open). Outside
    // the house 0..36 token-metadata range the honest figure
    // is the raw smallest units, never a mis-scaled number.
    if (decimals !in 0..36) return groupPlainAmount(raw.toString(), symbol)
    val divisor = BigDecimal.TEN.pow(decimals)
    val value = BigDecimal(raw).divide(divisor)
    val scaled = value.setScale(6, java.math.RoundingMode.DOWN).stripTrailingZeros()
    // B5: a non-zero amount below the 6-place floor must never
    // render as "0 SYM" on a signing/review surface.
    if (raw.signum() != 0 && scaled.signum() == 0) {
        return if (raw.signum() > 0) "<0.000001 $symbol" else ">-0.000001 $symbol"
    }
    // Round 3: group the integer part like every fiat
    // figure beside it ("5,000 USDC", not "5000 USDC"
    // next to "$5,000.00"). Display only; parsing is
    // parseAmount on typed text, never this string.
    return groupPlainAmount(scaled.toPlainString(), symbol)
}

private fun groupPlainAmount(plain: String, symbol: String): String {
    val dot = plain.indexOf('.')
    val intPart = if (dot >= 0) plain.substring(0, dot) else plain
    val fracPart = if (dot >= 0) plain.substring(dot) else ""
    val sign = if (intPart.startsWith("-")) "-" else ""
    val digits = intPart.removePrefix("-")
    val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
    return "$sign$grouped$fracPart $symbol"
}

/**
 * RETEST10H SA-02: exact amount for signing/review/result
 * surfaces. The figure the user approves must be the figure
 * signed — full precision, grouped, trailing zeros stripped,
 * never truncated to the list-row 6-place shape.
 */
fun formatTokenAmountExact(raw: BigInteger, decimals: Int, symbol: String): String {
    // B7 audit: same unbounded-decimals guard as above.
    if (decimals !in 0..36) return groupPlainAmount(raw.toString(), symbol)
    val value = BigDecimal(raw).movePointLeft(decimals).stripTrailingZeros()
    return groupPlainAmount(value.toPlainString(), symbol)
}

/**
 * Parses a user-typed decimal amount into raw units; null
 * when invalid. RETEST10H: plain decimal only (PlainDecimal
 * — no scientific notation, no sign, length-capped), and
 * decimals bounded to the range token metadata is held to
 * (0..36, TokenMetadata) so a corrupt stored decimals value
 * can never make TEN.pow allocate an unbounded integer.
 */
fun parseAmount(text: String, decimals: Int): BigInteger? {
    if (decimals !in 0..36) return null
    val bd = com.bawa.wallet.qr.PlainDecimal.parse(text) ?: return null
    return runCatching {
        bd.multiply(BigDecimal.TEN.pow(decimals)).toBigIntegerExact()
    }.getOrNull()
}

/** The accounting family for a Cosmos kind, or null. */
internal fun cosmosFamilyForKind(
    kind: String,
): com.bawa.wallet.accounting.Family? = when (kind) {
    "ATOM" -> com.bawa.wallet.accounting.Family.ATOM
    "OSMO" -> com.bawa.wallet.accounting.Family.OSMO
    "TIA" -> com.bawa.wallet.accounting.Family.TIA
    "INJ" -> com.bawa.wallet.accounting.Family.INJ
    "SEI" -> com.bawa.wallet.accounting.Family.SEI_COSMOS
    "RUNE" -> com.bawa.wallet.accounting.Family.RUNE
    "CACAO" -> com.bawa.wallet.accounting.Family.CACAO
    "NOBLE" -> com.bawa.wallet.accounting.Family.NOBLE
    else -> null
}

/**
 * The validators one claim transaction carries: the largest
 * rewards first, capped at the policy maximum. Returns the
 * selection and how many reward-bearing validators were left
 * for a second claim (the review says so plainly).
 */
internal fun cosmosClaimSelection(
    rewards: List<com.bawa.wallet.nonevm.CosmosValidatorReward>,
): Pair<List<com.bawa.wallet.nonevm.CosmosValidatorReward>, Int> {
    val positive = rewards.filter { it.rawAmount.signum() > 0 }
        .sortedByDescending { it.rawAmount }
    val cap = com.bawa.wallet.nonevm.CosmosStakingPolicy
        .MAX_CLAIM_VALIDATORS
    return positive.take(cap) to (positive.size - cap).coerceAtLeast(0)
}

/**
 * OP-TON-CONF persistence codec: a broadcast TON message's
 * from-address + signed seqno, stored per tx hash so
 * tonConfirmations can prove inclusion after process death.
 * Addresses carry no "|", so the split is exact.
 */
internal object TonConfirmationStore {
    const val INDEX_KEY = "ton_confirmation_index"
    const val MAX_ENTRIES = 50

    fun key(txHash: String): String = "ton_confirmation_$txHash"

    fun encode(fromAddress: String, signedSeqno: Long): String =
        "$fromAddress|$signedSeqno"

    fun decode(text: String?): Pair<String, Long>? {
        val parts = text?.split('|') ?: return null
        if (parts.size != 2 || parts[0].isBlank()) return null
        val seqno = parts[1].toLongOrNull() ?: return null
        if (seqno < 0L) return null
        return parts[0] to seqno
    }

    /** The index after adding [txHash]: newest last, capped;
     *  returns the kept hashes and the evicted ones. */
    fun updatedIndex(
        existing: List<String>,
        txHash: String,
    ): Pair<List<String>, List<String>> {
        val next = (existing.filter { it != txHash } + txHash)
        val evicted = next.dropLast(MAX_ENTRIES)
            .take((next.size - MAX_ENTRIES).coerceAtLeast(0))
        return next.takeLast(MAX_ENTRIES) to evicted
    }
}

/**
 * SIP-58 caller figures from a suix_getCoins result: the sum
 * of the returned Coin objects' balances (the exact inputs
 * the signer spends — the list is capped the same way), or
 * null when any figure is missing (unknown, never zero).
 */
internal fun suiCoinObjectTotalMist(
    result: kotlinx.serialization.json.JsonElement,
): java.math.BigInteger? {
    val data = runCatching {
        result.jsonObject["data"]?.jsonArray
    }.getOrNull() ?: return null
    var total = java.math.BigInteger.ZERO
    for (el in data) {
        val balance = runCatching {
            el.jsonObject["balance"]?.jsonPrimitive?.content
                ?.toBigIntegerOrNull()
        }.getOrNull() ?: return null
        if (balance.signum() < 0) return null
        total += balance
    }
    return total
}

class WalletViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as WalletApplication

    // GP-C (§3.2): cold-start admission is WatchSessionPolicy's
    // — a persisted watch list admits the watch-only session
    // when no vault exists, so startup never demands a vault
    // that isn't there.
    private val _gate = MutableStateFlow(
        WatchSessionPolicy.initialGate(
            app.vaultExists(),
            WatchAccounts.load(app.prefs).isNotEmpty(),
        ),
    )
    val gate: StateFlow<Gate> = _gate.asStateFlow()

    // B0-CRASH-HARDENING: a create/unlock failure that is NOT
    // a wrong password (unreadable vault file, key library
    // failed to load, after-unlock setup threw) lands here in
    // plain words and the gate stays on the unlock/onboarding
    // screen — never a crash, never counted as a wrong
    // password. Cleared at the start of each attempt.
    private val _lifecycleError = MutableStateFlow<String?>(null)
    val lifecycleError: StateFlow<String?> = _lifecycleError.asStateFlow()

    // B0-CRASH-HARDENING: the local database could not be read
    // (Room open/migration/identity failure, corrupt row set).
    // Portfolio shows this with a Retry; the process stays
    // alive and the vault stays unlocked.
    private val _databaseError = MutableStateFlow<String?>(null)
    val databaseError: StateFlow<String?> = _databaseError.asStateFlow()

    // B0 (device evidence: crash at the password step and on
    // opening): PBKDF2-600k + native derivation + first Room
    // open used to run on the MAIN thread in the create/unlock
    // click chain — an ANR/OxygenOS-kill risk on a real phone
    // (an ANR dialog was observed on the emulator unlock
    // drive). The async entry points below run the whole
    // chain on IO; this flag drives the busy label and
    // disables double-taps while it runs.
    private val _lifecycleBusy = MutableStateFlow(false)
    val lifecycleBusy: StateFlow<Boolean> = _lifecycleBusy.asStateFlow()

    // PR-1 (plan 1.1b): the ready step's continuation. Set
    // only by createWallet — never by an unlock — and held
    // in memory only: if the process dies first, the user
    // simply unlocks into the app and the courtesy step is
    // skipped. While it is set, AppRoot keeps the
    // onboarding composable on the READY stage instead of
    // swapping to the scaffold; finishReadyStep clears it.
    private val _readyStepPending = MutableStateFlow(false)
    val readyStepPending: StateFlow<Boolean> = _readyStepPending.asStateFlow()

    // PR-1 (plan 1.15): the vault's own origin record,
    // restored from the payload on every unlock (afterUnlock)
    // — the restored-empty explainer reads it through
    // RestoreEmptyPolicy. Null for vaults written before
    // PR-1 recorded an origin.
    private val _walletOrigin = MutableStateFlow<com.bawa.wallet.vault.WalletOrigin?>(null)
    val walletOrigin: StateFlow<com.bawa.wallet.vault.WalletOrigin?> = _walletOrigin.asStateFlow()

    // Q1 (Bawa, 7 Dec 2026): the vault's backup record,
    // restored from the same payload parse as the origin —
    // DEFERRED while a postponed backup is outstanding,
    // VERIFIED once the quiz has been passed for this vault,
    // null for payloads written before the record existed
    // and for imported wallets. The Settings posture line
    // (BackupStatusPolicy) and the home reminder
    // (BackupReminderPolicy) both read this, nothing else.
    private val _backupState =
        MutableStateFlow<com.bawa.wallet.vault.WalletBackupState?>(null)
    val backupState: StateFlow<com.bawa.wallet.vault.WalletBackupState?> =
        _backupState.asStateFlow()

    // BUGFIX B4b (DSGN-295/RSRCH-052): last quiz-pass stamp.
    private val _backupVerifiedAtMs = MutableStateFlow(0L)
    val backupVerifiedAtMs: StateFlow<Long> = _backupVerifiedAtMs.asStateFlow()

    private var vault: Vault? = null
    private var autoLock: AutoLock? = null
    private var lockWatchJob: Job? = null

    // Fix-all Batch D (BH-004): in-memory navigation preserved
    // across an auto-lock, so re-unlock returns to the screen
    // the user was on instead of Home. Plain vars, never
    // persisted: process death still starts at Home.
    var preservedNavTab: String? = null
    var preservedSendAsset: AssetRow? = null
    // BH-004 draft leg (integration): Send/Swap/Add-token
    // form drafts, in-memory only — plain vars, never
    // persisted, no quote/review/ack state (a restored
    // draft re-runs every gate; quotes refetch). Cleared
    // on account switch (applyAccountSwitch).
    var preservedSendRecipient: String = ""
    var preservedSendAmount: AmountEntryState? = null
    var preservedSwapAmount: AmountEntryState? = null
    var preservedSwapFromKey: String? = null
    var preservedSwapToKey: String? = null
    var preservedAddTokenContract: String = ""
    var preservedAddTokenChainIndex: Int? = null
    // BH-004 residuals (fix-all close-out): the non-EVM
    // send draft and the SOL/TON swap takeover, same
    // in-memory-only discipline as above — plain vars,
    // never persisted, no quote/review/ack state (a
    // restored draft re-runs every gate; quotes refetch).
    // The draft is keyed to one non-EVM identity so a
    // recipient typed for XRP can never seed the SOL form.
    var preservedNonEvmDraftKey: String? = null
    var preservedNonEvmRecipient: String = ""
    var preservedNonEvmAmount: String = ""
    var preservedNonEvmSendKey: String? = null
    var preservedNonEvmSwapKey: String? = null
    var preservedSolSwapAmount: String = ""
    var preservedSolSwapFromMint: String? = null
    var preservedSolSwapToMint: String? = null

    /** Stable in-memory identity of a non-EVM entry. */
    fun nonEvmDraftKey(item: NonEvmUi): String =
        "${item.kind}|${item.mint ?: ""}|${item.symbol}"

    fun preservedNonEvmRecipientFor(item: NonEvmUi): String =
        if (preservedNonEvmDraftKey == nonEvmDraftKey(item)) {
            preservedNonEvmRecipient
        } else {
            ""
        }

    fun preservedNonEvmAmountFor(item: NonEvmUi): String =
        if (preservedNonEvmDraftKey == nonEvmDraftKey(item)) {
            preservedNonEvmAmount
        } else {
            ""
        }

    fun preserveNonEvmDraft(item: NonEvmUi, recipient: String, amount: String) {
        preservedNonEvmDraftKey = nonEvmDraftKey(item)
        preservedNonEvmRecipient = recipient
        preservedNonEvmAmount = amount
    }

    // BH-004: non-null while the pre-lock warning is showing;
    // the value is the wall-clock lock deadline.
    private val _lockWarningDeadline = MutableStateFlow<Long?>(null)
    val lockWarningDeadline: StateFlow<Long?> = _lockWarningDeadline.asStateFlow()

    private val _address = MutableStateFlow<String?>(null)
    val address: StateFlow<String?> = _address.asStateFlow()

    private val _assets = MutableStateFlow<List<AssetRow>>(emptyList())
    val assets: StateFlow<List<AssetRow>> = _assets.asStateFlow()

    private val _totalUsd = MutableStateFlow<BigDecimal?>(null)
    val totalUsd: StateFlow<BigDecimal?> = _totalUsd.asStateFlow()

    // U8: portfolio P&L line state — the pure PortfolioSnapshotPolicy
    // decision (Pending until the first refresh is evaluated).
    private val _portfolioPnl =
        MutableStateFlow<com.bawa.wallet.data.PortfolioSnapshotPolicy.State>(
            com.bawa.wallet.data.PortfolioSnapshotPolicy.State.Pending,
        )
    val portfolioPnl: StateFlow<com.bawa.wallet.data.PortfolioSnapshotPolicy.State> =
        _portfolioPnl.asStateFlow()

    // AUD-084: the U9 home chart was removed at the user's
    // instruction (3 Dec 2026) and its snapshot-series flow
    // has had no consumer since — recordSnapshotAndPnl still
    // reads the same points locally for the P&L line, which
    // is the flow's only remaining job, done in place.

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    // ---------- home honesty + status strip (G1/G2/G3) ----------

    /** When the last balance refresh actually landed (G1 freshness line). */
    private val _lastRefreshAt = MutableStateFlow<Long?>(null)
    val lastRefreshAt: StateFlow<Long?> = _lastRefreshAt.asStateFlow()

    /** True when the most recent refresh attempt failed (G1/G3 Cached tag). */
    private val _lastRefreshFailed = MutableStateFlow(false)
    val lastRefreshFailed: StateFlow<Boolean> = _lastRefreshFailed.asStateFlow()

    /**
     * Price resilience (15 Dec 2026): true when the most
     * recent price fetch failed and the rows are showing
     * last-known (cached/previous) prices. Distinct from
     * [_lastRefreshFailed] (balances): prices can fail
     * while balances land, and the home banner says which.
     * Cleared by the next price fetch that lands.
     */
    private val _pricesStale = MutableStateFlow(false)
    val pricesStale: StateFlow<Boolean> = _pricesStale.asStateFlow()

    /** When prices last actually landed from a source. */
    private val _pricesUpdatedAt = MutableStateFlow<Long?>(null)
    val pricesUpdatedAt: StateFlow<Long?> = _pricesUpdatedAt.asStateFlow()

    // Price resilience: generation guard + refresh dedupe.
    // The balance observer and refreshAll both drive
    // updatePricesAndTotal; without a sequence number the
    // slower (older) publish could land over the newer
    // one, and without dedupe one pull-to-refresh fired
    // duplicate fan-outs.
    private var priceRefreshSeq = 0
    // FIX-ALL BH-202: each derived account's last landed
    // non-EVM leg, by index. Switching accounts restores
    // the incoming leg and Manage wallet folds every
    // account's own leg — the funded account no longer
    // reads empty for not being current.
    private val nonEvmByAccount =
        mutableMapOf<Int, List<NonEvmUi>>()
    // FIX-ALL BH-307: a pull during an in-flight refresh
    // queues one rerun instead of silently doing nothing.
    private var refreshQueuedFor: String? = null
    private var refreshInFlightFor: String? = null
    private var refreshJobs = 0

    /** Locally broadcast, not yet confirmed — the strip's Transactions cell. */
    private val _pendingCount = MutableStateFlow(0)
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    /**
     * RECHECK F3 (CORE-050/146): LI.FI's own status for tracked
     * swaps, keyed by lowercase hash. Absent = not tracked or
     * not yet read; surfaces render nothing rather than a guess.
     */
    private val _lifiSwapStatuses =
        MutableStateFlow<Map<String, com.bawa.wallet.swap.LifiStatus.Status>>(emptyMap())
    val lifiSwapStatuses: StateFlow<Map<String, com.bawa.wallet.swap.LifiStatus.Status>> =
        _lifiSwapStatuses.asStateFlow()
    /** Wave3: tracked records (v2 destination leg) by hash,
     *  so Activity/result can label cross-chain in-transit
     *  instead of a same-chain completion. */
    private val _lifiTracked =
        MutableStateFlow<Map<String, com.bawa.wallet.swap.LifiStatus.Tracked>>(emptyMap())
    val lifiTracked: StateFlow<Map<String, com.bawa.wallet.swap.LifiStatus.Tracked>> =
        _lifiTracked.asStateFlow()
    private val lifiPollJobs = mutableMapOf<String, Job>()

    private val _homeFeeSample = MutableStateFlow<HomeFeeSample?>(null)
    val homeFeeSample: StateFlow<HomeFeeSample?> = _homeFeeSample.asStateFlow()

    private val _homeApprovals = MutableStateFlow<ApprovalsCheck>(ApprovalsCheck.NotChecked)
    val homeApprovals: StateFlow<ApprovalsCheck> = _homeApprovals.asStateFlow()
    private var homeApprovalsAddress: String? = null

    /** Home rows the user hid from the portfolio (G3, per account, reversible). */
    private val _hiddenHomeRows = MutableStateFlow<Set<String>>(emptySet())
    val hiddenHomeRows: StateFlow<Set<String>> = _hiddenHomeRows.asStateFlow()

    // DEEP-FIX (DL-239): the former _message/say/clearMessage
    // flow was removed — verified dead tree-wide (no reader
    // of the flow, no caller of either writer, in main, test
    // or androidTest sources).

    private val _history = MutableStateFlow<List<HistoryItem>>(emptyList())
    val history: StateFlow<List<HistoryItem>> = _history.asStateFlow()

    /** B25: true when the open token page's chain has no history source. */
    private val _historyUnavailable = MutableStateFlow(false)
    val historyUnavailable: StateFlow<Boolean> = _historyUnavailable.asStateFlow()

    // BUGFIX B4b (WB-16/CORE-293): bounds label for the
    // RPC-log fallback history currently shown, else null.
    private val _historyBoundsLabel = MutableStateFlow<String?>(null)
    val historyBoundsLabel: StateFlow<String?> =
        _historyBoundsLabel.asStateFlow()

    private val _addressBook = MutableStateFlow<List<AddressBookEntity>>(emptyList())
    val addressBook: StateFlow<List<AddressBookEntity>> = _addressBook.asStateFlow()

    // ---------- token market page (B20) ----------

    private val _market = MutableStateFlow<AssetMarketUi?>(null)
    val market: StateFlow<AssetMarketUi?> = _market.asStateFlow()

    // Mega token-chart: landed market snapshots per key+range
    // for instant re-publish (split-second loading fix).
    // Price/chart only — no account data — so the memory
    // rightly survives account switches. One map per family,
    // bounded by MarketRefreshPolicy.MAX_SNAPSHOTS.
    private val marketSnapshots =
        LinkedHashMap<String, AssetMarketUi>()
    private val splMarketSnapshots =
        LinkedHashMap<String, AssetMarketUi>()
    private val nativeMarketSnapshots =
        LinkedHashMap<String, AssetMarketUi>()

    private fun publishMarket(state: AssetMarketUi) {
        _market.value = state
        MarketRefreshPolicy.rememberSnapshot(marketSnapshots, state)
    }

    private fun publishSplMarket(state: AssetMarketUi) {
        _splMarket.value = state
        MarketRefreshPolicy.rememberSnapshot(splMarketSnapshots, state)
    }

    private fun publishNativeMarket(state: AssetMarketUi) {
        _nativeMarket.value = state
        MarketRefreshPolicy.rememberSnapshot(nativeMarketSnapshots, state)
    }

    // DEEP-LEVEL F-06: the loadMarket sequence number — the
    // searchMarket pattern (marketSearchSeq). Key/range
    // identity alone cannot order two overlapping loads of
    // the SAME page; the publish below is dropped unless this
    // load is still the newest one issued.
    private var marketLoadSeq = 0

    fun loadMarket(asset: AssetRow, range: com.bawa.wallet.market.ChartRange = com.bawa.wallet.market.ChartRange.H24) {
        val key = "${asset.chain.chainId}:${asset.contract?.lowercase() ?: "native"}"
        val seq = ++marketLoadSeq
        // RETEST10H SA-34: freshness stamps are fetch-START
        // times, not completion times — a slow multi-leg load
        // must not understate data age by its own duration.
        val fetchStartedAt = System.currentTimeMillis()
        viewModelScope.launch {
            // UI2-8: the publish shapes are MarketRefreshPolicy's.
            // This loader is the page's one refresh path — entry,
            // range switches, the failure states' Retry and
            // pull-to-refresh all run it, through the market
            // service's own cache-aware fetches below — and a
            // reload of the page on screen keeps its last-good
            // snapshot published while it runs instead of
            // blanking into the first-load states.
            val prior = _market.value
            _market.value = MarketRefreshPolicy.loadingState(
                prior, key, range,
                marketSnapshots[MarketRefreshPolicy.snapshotKey(key, range)],
            )
            // RETEST10H exchange tier (ccxt.md §8): for an
            // allowlisted identity (keyed by chainId +
            // contract/native, never symbol), launch the
            // public-exchange OHLCV fetch NOW, in parallel
            // with stats — the chart no longer waits for
            // DexScreener pool discovery. The row price is
            // the provisional reference; the series is held
            // unpublished until it validates against the
            // stats price (or the row price) below.
            val exchangeSymbols = com.bawa.wallet.market
                .ExchangeChartPolicy.forEvm(asset.chain.chainId, asset.contract)
            val exchangeDeferred = exchangeSymbols?.let { symbols ->
                async {
                    runCatching {
                        app.marketService.fetchExchangeChartData(
                            symbols, range, asset.usdPrice,
                        )
                    }.onFailure { if (it is CancellationException) throw it }
                        .getOrNull()
                }
            }
            // Mega token-chart: a validated exchange chart
            // publishes the moment it lands, without waiting
            // for the stats leg (the split-second skeleton:
            // fast/cached chart held behind slow DexScreener).
            // Validation is the same +/-10% publishable gate,
            // against the row price or the kept snapshot's
            // price; no reference = no early publish, the
            // main flow below still owns the final verdict.
            if (exchangeDeferred != null) {
                launch {
                    val early = exchangeDeferred.await() ?: return@launch
                    val reference = asset.usdPrice
                        ?: _market.value?.takeIf {
                            MarketRefreshPolicy.samePage(it, key, range)
                        }?.stats?.priceUsd
                    if (!com.bawa.wallet.market.ExchangeChartPolicy
                            .publishable(
                                early.candles, early.intervalSeconds,
                                System.currentTimeMillis() / 1000, reference,
                            )
                    ) {
                        return@launch
                    }
                    if (!MarketRefreshPolicy.isCurrentLoad(seq, marketLoadSeq)) {
                        return@launch
                    }
                    val current = _market.value?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range)
                    } ?: return@launch
                    _market.value = current.copy(
                        points = early.points,
                        candles = early.candles,
                        loading = true,
                        chartAtMillis = fetchStartedAt,
                        chartFailed = false,
                        chartIsFallback = false,
                    )
                }
            }
            // G11: a thrown fetch (FAILED) is not an answered
            // empty (NO_DATA) — the page states differ, so the
            // outcome is captured instead of swallowed.
            var statsFailed = false
            val stats = runCatching { app.marketService.fetchStats(asset.chain, asset.contract) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { statsFailed = true; null }
            val outcome = when {
                statsFailed -> StatsOutcome.FAILED
                stats != null -> StatsOutcome.OK
                else -> StatsOutcome.NO_DATA
            }
            // Noob hunt NH-1 (15 Dec 2026): publish landed
            // stats before the chart leg — the headline price
            // must not sit in skeleton while GeckoTerminal
            // retries (Abstract ETH detail was still skeleton
            // after 40s; home row already had the price).
            if (stats != null &&
                MarketRefreshPolicy.isCurrentLoad(seq, marketLoadSeq) &&
                _market.value?.assetKey == key && _market.value?.range == range
            ) {
                // DEEPTEST D: a live refresh keeps the chart
                // already on screen while its replacement
                // loads — blanking points here dropped the
                // page to the skeleton chart every interval.
                val keptChart = _market.value?.takeIf {
                    MarketRefreshPolicy.samePage(it, key, range) &&
                        it.points.isNotEmpty()
                } ?: prior?.takeIf {
                    MarketRefreshPolicy.samePage(it, key, range)
                }
                _market.value = AssetMarketUi(
                    assetKey = key,
                    stats = stats,
                    points = keptChart?.points ?: emptyList(),
                    range = range,
                    loading = true,
                    candles = keptChart?.candles ?: emptyList(),
                    statsOutcome = outcome,
                    statsAtMillis = fetchStartedAt, // SA-34
                    chartAtMillis = keptChart?.chartAtMillis,
                    volumeDeltaH24 = keptChart?.volumeDeltaH24,
                    chartIsFallback = keptChart?.chartIsFallback ?: false,
                )
            }
            // UI2-8: a stats fetch that threw taught us nothing
            // new about the pool, so the chart leg of the same
            // reload runs against the kept snapshot's pool —
            // the retry actually retries the chart too. An
            // answered stats fetch (OK or NO_DATA) governs the
            // chart leg on its own.
            // Batch 1: ranked pool candidate list (either
            // side, composite rejected); a failed stats
            // refresh retries against the kept snapshot's
            // pools. Empty list is fine — the CoinGecko
            // rescue below is reachable with no pool at all.
            val chartPools = stats?.chartPools?.takeIf { it.isNotEmpty() }
                ?: stats?.chartPairAddress?.let {
                    listOf(
                        com.bawa.wallet.market.ChartPoolCandidate(
                            it, stats.chartSideHint ?: "base",
                        ),
                    )
                }
                ?: if (statsFailed) {
                    prior?.takeIf { MarketRefreshPolicy.samePage(it, key, range) }
                        ?.stats?.chartPools
                } else {
                    null
                } ?: emptyList()
            val chartPool = chartPools.firstOrNull()?.address
            // RETEST10H exchange tier: collect the parallel
            // exchange series and validate it against the
            // landed reference (stats price, else the kept
            // snapshot's, else the row price) within +/-10%.
            // No known reference = held series discarded,
            // never published unchecked. A validated series
            // publishes immediately (stats already on screen)
            // and the GT leg below is skipped entirely; any
            // miss falls through to the existing GT ->
            // CoinGecko -> checkpoints path unchanged.
            var exchangeLanded = false
            val exchangeChart = exchangeDeferred?.await()?.takeIf { chart ->
                val reference = stats?.priceUsd
                    ?: prior?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range)
                    }?.stats?.priceUsd
                    ?: asset.usdPrice
                com.bawa.wallet.market.ExchangeChartPolicy.publishable(
                    chart.candles, chart.intervalSeconds,
                    System.currentTimeMillis() / 1000, reference,
                ).also { ok ->
                    if (!ok) {
                        android.util.Log.w(
                            "WalletVM",
                            "exchange chart held/discarded: reference check",
                        )
                    }
                }
            }
            if (exchangeChart != null) {
                exchangeLanded = true
                if (stats != null &&
                    MarketRefreshPolicy.isCurrentLoad(seq, marketLoadSeq) &&
                    _market.value?.assetKey == key && _market.value?.range == range
                ) {
                    _market.value = AssetMarketUi(
                        assetKey = key,
                        stats = stats,
                        points = exchangeChart.points,
                        range = range,
                        loading = true,
                        candles = exchangeChart.candles,
                        statsOutcome = outcome,
                        statsAtMillis = fetchStartedAt, // SA-34
                        chartAtMillis = fetchStartedAt, // SA-34
                        volumeDeltaH24 = prior?.takeIf {
                            MarketRefreshPolicy.samePage(it, key, range)
                        }?.volumeDeltaH24,
                        chartIsFallback = false,
                    )
                }
            }
            // U12: one OHLCV fetch carries both the line points and
            // the candles — the endpoint returns both in one body.
            var chartFailed = false
            var chartTooNew = false
            // Batch 1: the chart leg ALWAYS runs when the
            // exchange tier did not land — pool walk first,
            // CoinGecko rescue even with no pool / stable
            // native / custom chain. Previously a null chart
            // pool meant no chart attempt at all.
            var (points, candles) = if (exchangeChart != null) {
                exchangeChart.points to exchangeChart.candles
            } else {
                runCatching {
                    val chartChain = stats?.chartChainId
                        ?.let { com.bawa.wallet.chains.Chain.byIdOrNull(it) }
                        ?: asset.chain
                    app.marketService.fetchChartData(
                        chartChain, chartPools, range,
                        stats?.priceUsd ?: asset.usdPrice,
                        asset.contract ?: com.bawa.wallet.prices
                            .PriceService.wrappedNative(chartChain.chainId),
                        pairCreatedAtMillis = stats?.pairCreatedAtMillis,
                    )
                }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrElse {
                        // Batch 8: too-new is a verdict, not
                        // a failure — no Retry, reason shown.
                        if (it is com.bawa.wallet.market
                                .ChartTooNewException
                        ) {
                            chartTooNew = true
                        } else {
                            chartFailed = true
                        }
                        // QA2-003: the failure leaves a trace —
                        // a dead chart was previously
                        // undiagnosable (the service also keeps
                        // it on lastChartFailure).
                        android.util.Log.w(
                            "WalletVM",
                            "chart fetch failed: ${it.javaClass.simpleName} " +
                            "${(it as? com.bawa.wallet.net.HttpStatusException)?.code ?: ""}",
                        )
                        emptyList<com.bawa.wallet.market.ChartPoint>() to emptyList()
                    }
            }
            // QA-003: the sanity gate — the fetched series must
            // agree with the price this page states (the stats
            // price, else the snapshot's, else the row's). A
            // series on another scale (the register's ~$1
            // series under a $1,462.97 header: the chart pool's
            // own denomination is not the page price's) is
            // discarded whole; the page states unavailability
            // instead of plotting it. The fetch did not fail —
            // chartFailed stays false; this is a verdict, not
            // an error.
            var chartUnusable = false
            if (points.isNotEmpty() || candles.isNotEmpty()) {
                val reference = stats?.priceUsd
                    ?: prior?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range)
                    }?.stats?.priceUsd
                    ?: asset.usdPrice
                val closes = if (candles.isNotEmpty()) {
                    candles.map { it.close }
                } else {
                    points.map { it.close }
                }
                if (!com.bawa.wallet.market.ChartSeriesSanity
                        .consistentWith(reference, closes)
                ) {
                    // QA2-003: the discard leaves a trace too —
                    // the reference and the series' own last
                    // close are what separate a denomination
                    // mismatch from a bad fetch.
                    android.util.Log.w(
                        "WalletVM",
                        "chart series discarded: reference/close mismatch",
                    )
                    points = emptyList()
                    candles = emptyList()
                    chartUnusable = true
                }
            }
            // QA2-003: the degraded chart — when the OHLCV leg
            // left the page with nothing plottable (the fetch
            // failed after its retry, the series came back
            // empty, or the sanity gate just discarded it) but
            // the page HAS a stats price, the chart degrades to
            // the stats-anchored checkpoint series instead of
            // the dead end the register found on ETH itself.
            // H24 only — the policy's windows are 24h-bounded,
            // so D7/D30 keep the honest unavailable state. The
            // candles stay empty: the Line/Candles toggle only
            // exists when real candle data does.
            var chartFallbackLanded = false
            if (!chartTooNew && points.isEmpty() && candles.isEmpty()) {
                val anchorStats = stats
                    ?: prior?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range)
                    }?.stats
                val fallback = anchorStats?.let {
                    com.bawa.wallet.market.ChartFallbackPolicy.fallbackPoints(
                        it, range, System.currentTimeMillis() / 1000,
                    )
                }.orEmpty()
                if (fallback.isNotEmpty()) {
                    points = fallback
                    chartFailed = false
                    chartUnusable = false
                    chartFallbackLanded = true
                }
            }
            // PR-2 (plan 2.5): the 24H volume delta, gated on
            // the chart pool BEING the stats pool — the delta
            // is computed from that pool's own candles, and a
            // different pool's change must never dress this
            // pool's level. Any failure leaves null (the row
            // stays a level); the delta is an enrichment, not
            // a page state.
            val volumeDelta = if (stats != null && stats.chartPairAddress != null &&
                stats.chartPairAddress == stats.pairAddress
            ) {
                runCatching {
                    app.marketService.fetchVolumeDeltaH24(
                        stats.chartChainId
                            ?.let { com.bawa.wallet.chains.Chain.byIdOrNull(it) }
                            ?: asset.chain,
                        stats.pairAddress,
                    )
                }.getOrNull()
            } else {
                null
            }
            val fetchedAt = fetchStartedAt // SA-34
            // DEEP-LEVEL F-06: publish only if this load is
            // still the newest one issued for the page — a
            // slower, older load of the same page must not
            // overwrite the newer result (the key/range check
            // below cannot tell generations of a page apart).
            if (!MarketRefreshPolicy.isCurrentLoad(seq, marketLoadSeq)) return@launch
            // Publish only if this is still the newest request for the page.
            if (_market.value?.assetKey == key && _market.value?.range == range) {
                // DEEPTEST D: a refresh that threw OR answered
                // empty keeps the last-good snapshot badged
                // failed (LiveChartPolicy.keepLastGood) — with
                // periodic live refresh, one empty indexer
                // answer must not blank a priced page into
                // "No reliable price". A first load with no
                // prior snapshot keeps its honest NO_DATA.
                val kept = prior?.takeIf {
                    com.bawa.wallet.market.LiveChartPolicy.keepLastGood(
                        priorHasStats = it.stats != null,
                        freshHasStats = stats != null,
                    ) && MarketRefreshPolicy.samePage(it, key, range)
                }
                publishMarket(if (kept != null) {
                    // UI2-8: the reload landed no new stats —
                    // the last-good snapshot stays, badged
                    // failed, rather than the page dropping
                    // the price it already had.
                    MarketRefreshPolicy.failedRefreshState(
                        prior = kept,
                        points = points,
                        candles = candles,
                        // QA2-003: a landed fallback counts as
                        // landed even when there was no chart
                        // pool to fetch from. RETEST10H: a
                        // landed exchange series counts too.
                        chartLanded = exchangeLanded ||
                            (!chartFailed && !chartTooNew) ||
                            chartFallbackLanded,
                        chartAttemptFailed = chartFailed,
                        fetchedAtMillis = fetchedAt,
                        chartUnusable = chartUnusable,
                        chartTooNew = chartTooNew,
                        chartIsFallback = chartFallbackLanded,
                    )
                } else {
                    // DEEPTEST D: stats landed but the chart
                    // fetch failed — the prior chart stays,
                    // badged failed against its own fetch
                    // time, instead of the page losing its
                    // chart to one transient GeckoTerminal
                    // answer mid-live-refresh.
                    val keptPriorChart = if (chartFailed && points.isEmpty()) {
                        prior?.takeIf {
                            MarketRefreshPolicy.samePage(it, key, range) &&
                                it.points.isNotEmpty()
                        }
                    } else {
                        null
                    }
                    AssetMarketUi(
                        key, stats,
                        keptPriorChart?.points ?: points,
                        range, loading = false,
                        candles = keptPriorChart?.candles ?: candles,
                        statsOutcome = outcome,
                        statsAtMillis = if (stats != null) fetchedAt else null,
                        chartAtMillis = keptPriorChart?.chartAtMillis
                            ?: if (points.isNotEmpty() || candles.isNotEmpty()) fetchedAt else null,
                        chartFailed = chartFailed,
                        volumeDeltaH24 = volumeDelta,
                        chartUnusable = chartUnusable,
                        chartTooNew = chartTooNew &&
                            keptPriorChart == null,
                        chartIsFallback = keptPriorChart?.chartIsFallback
                            ?: chartFallbackLanded,
                    )
                })
            }
        }
    }

    // ---------- DEEPTEST D: SPL token market page ----------

    private val _splMarket = MutableStateFlow<AssetMarketUi?>(null)
    val splMarket: StateFlow<AssetMarketUi?> = _splMarket.asStateFlow()
    private var splMarketLoadSeq = 0

    /**
     * DEEPTEST D: stats + live chart for one SPL mint (custom
     * and pump.fun mints included) — the Solana twin of
     * [loadMarket], over MarketService's Solana legs. Same
     * discipline: sequence-guarded publish, stats published
     * before the chart leg with the prior chart kept on
     * screen, QA-003 series sanity against the page price,
     * QA2-003 checkpoint fallback, and a failed/empty refresh
     * keeps the last-good snapshot badged instead of blanking
     * (LiveChartPolicy). The page re-runs this every
     * LiveChartPolicy interval while open. [fallbackPrice] is
     * the holding row's already-known price, used only as the
     * series-sanity reference when stats have not landed.
     */
    fun loadSplMarket(
        mint: String,
        range: com.bawa.wallet.market.ChartRange =
            com.bawa.wallet.market.ChartRange.H24,
        fallbackPrice: java.math.BigDecimal? = null,
    ) {
        val key = "solana:$mint"
        val seq = ++splMarketLoadSeq
        val fetchStartedAt = System.currentTimeMillis() // SA-34, as loadMarket
        viewModelScope.launch {
            val prior = _splMarket.value
            _splMarket.value = MarketRefreshPolicy.loadingState(
                prior, key, range,
                splMarketSnapshots[MarketRefreshPolicy.snapshotKey(key, range)],
            )
            // RETEST10H exchange tier: wSOL only (exact mint
            // identity) — launched in parallel with stats,
            // held unpublished until the reference check
            // below, exactly as in loadMarket. Every other
            // mint (custom/pump.fun included) keeps the DEX
            // path only.
            val exchangeSymbols = com.bawa.wallet.market
                .ExchangeChartPolicy.forSolanaMint(mint)
            val exchangeDeferred = exchangeSymbols?.let { symbols ->
                async {
                    runCatching {
                        app.marketService.fetchExchangeChartData(
                            symbols, range, fallbackPrice,
                        )
                    }.onFailure { if (it is CancellationException) throw it }
                        .getOrNull()
                }
            }
            // Mega token-chart: early exchange publish, the
            // loadMarket twin (validated vs the row price or
            // the kept snapshot's price).
            if (exchangeDeferred != null) {
                launch {
                    val early = exchangeDeferred.await() ?: return@launch
                    val reference = fallbackPrice
                        ?: _splMarket.value?.takeIf {
                            MarketRefreshPolicy.samePage(it, key, range)
                        }?.stats?.priceUsd
                    if (!com.bawa.wallet.market.ExchangeChartPolicy
                            .publishable(
                                early.candles, early.intervalSeconds,
                                System.currentTimeMillis() / 1000, reference,
                            )
                    ) {
                        return@launch
                    }
                    if (!MarketRefreshPolicy.isCurrentLoad(
                            seq, splMarketLoadSeq,
                        )
                    ) {
                        return@launch
                    }
                    val current = _splMarket.value?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range)
                    } ?: return@launch
                    _splMarket.value = current.copy(
                        points = early.points,
                        candles = early.candles,
                        loading = true,
                        chartAtMillis = fetchStartedAt,
                        chartFailed = false,
                        chartIsFallback = false,
                    )
                }
            }
            var statsFailed = false
            val stats = runCatching { app.marketService.fetchSolanaStats(mint) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { statsFailed = true; null }
            val outcome = when {
                statsFailed -> StatsOutcome.FAILED
                stats != null -> StatsOutcome.OK
                else -> StatsOutcome.NO_DATA
            }
            if (stats != null &&
                MarketRefreshPolicy.isCurrentLoad(seq, splMarketLoadSeq) &&
                _splMarket.value?.assetKey == key && _splMarket.value?.range == range
            ) {
                val keptChart = _splMarket.value?.takeIf {
                    MarketRefreshPolicy.samePage(it, key, range) &&
                        it.points.isNotEmpty()
                } ?: prior?.takeIf {
                    MarketRefreshPolicy.samePage(it, key, range)
                }
                _splMarket.value = AssetMarketUi(
                    assetKey = key,
                    stats = stats,
                    points = keptChart?.points ?: emptyList(),
                    range = range,
                    loading = true,
                    candles = keptChart?.candles ?: emptyList(),
                    statsOutcome = outcome,
                    statsAtMillis = fetchStartedAt, // SA-34
                    chartAtMillis = keptChart?.chartAtMillis,
                    chartIsFallback = keptChart?.chartIsFallback ?: false,
                )
            }
            val chartPools = stats?.chartPools?.takeIf { it.isNotEmpty() }
                ?: stats?.chartPairAddress?.let {
                    listOf(
                        com.bawa.wallet.market.ChartPoolCandidate(
                            it, stats.chartSideHint ?: "base",
                        ),
                    )
                }
                ?: if (statsFailed) {
                    prior?.takeIf { MarketRefreshPolicy.samePage(it, key, range) }
                        ?.stats?.chartPools
                } else {
                    null
                } ?: emptyList()
            val chartPool = chartPools.firstOrNull()?.address
            // RETEST10H exchange tier: validate the held
            // series against the landed reference before
            // publishing (loadMarket discipline).
            var exchangeLanded = false
            val exchangeChart = exchangeDeferred?.await()?.takeIf { chart ->
                val reference = stats?.priceUsd
                    ?: prior?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range)
                    }?.stats?.priceUsd
                    ?: fallbackPrice
                com.bawa.wallet.market.ExchangeChartPolicy.publishable(
                    chart.candles, chart.intervalSeconds,
                    System.currentTimeMillis() / 1000, reference,
                )
            }
            if (exchangeChart != null) {
                exchangeLanded = true
                if (stats != null &&
                    MarketRefreshPolicy.isCurrentLoad(seq, splMarketLoadSeq) &&
                    _splMarket.value?.assetKey == key && _splMarket.value?.range == range
                ) {
                    _splMarket.value = AssetMarketUi(
                        assetKey = key,
                        stats = stats,
                        points = exchangeChart.points,
                        range = range,
                        loading = true,
                        candles = exchangeChart.candles,
                        statsOutcome = outcome,
                        statsAtMillis = fetchStartedAt, // SA-34
                        chartAtMillis = fetchStartedAt, // SA-34
                        chartIsFallback = false,
                    )
                }
            }
            var chartFailed = false
            var chartTooNew = false
            // Batch 1: always attempt — pool walk, then
            // CoinGecko id rescue for a known mint, even
            // with no pool.
            var (points, candles) = if (exchangeChart != null) {
                exchangeChart.points to exchangeChart.candles
            } else {
                runCatching {
                    app.marketService.fetchSolanaChartData(
                        chartPools, range,
                        stats?.priceUsd ?: fallbackPrice, mint,
                        pairCreatedAtMillis = stats?.pairCreatedAtMillis,
                    )
                }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrElse {
                        if (it is com.bawa.wallet.market
                                .ChartTooNewException
                        ) {
                            chartTooNew = true
                        } else {
                            chartFailed = true
                        }
                        android.util.Log.w(
                            "WalletVM",
                            "spl chart fetch failed: ${it.javaClass.simpleName}",
                        )
                        emptyList<com.bawa.wallet.market.ChartPoint>() to emptyList()
                    }
            }
            var chartUnusable = false
            if (points.isNotEmpty() || candles.isNotEmpty()) {
                val reference = stats?.priceUsd
                    ?: prior?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range)
                    }?.stats?.priceUsd
                    ?: fallbackPrice
                val closes = if (candles.isNotEmpty()) {
                    candles.map { it.close }
                } else {
                    points.map { it.close }
                }
                if (!com.bawa.wallet.market.ChartSeriesSanity
                        .consistentWith(reference, closes)
                ) {
                    points = emptyList()
                    candles = emptyList()
                    chartUnusable = true
                }
            }
            var chartFallbackLanded = false
            if (!chartTooNew && points.isEmpty() && candles.isEmpty()) {
                val anchorStats = stats
                    ?: prior?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range)
                    }?.stats
                val fallback = anchorStats?.let {
                    com.bawa.wallet.market.ChartFallbackPolicy.fallbackPoints(
                        it, range, System.currentTimeMillis() / 1000,
                    )
                }.orEmpty()
                if (fallback.isNotEmpty()) {
                    points = fallback
                    chartFailed = false
                    chartUnusable = false
                    chartFallbackLanded = true
                }
            }
            val fetchedAt = fetchStartedAt // SA-34
            if (!MarketRefreshPolicy.isCurrentLoad(seq, splMarketLoadSeq)) return@launch
            if (_splMarket.value?.assetKey == key && _splMarket.value?.range == range) {
                val kept = prior?.takeIf {
                    com.bawa.wallet.market.LiveChartPolicy.keepLastGood(
                        priorHasStats = it.stats != null,
                        freshHasStats = stats != null,
                    ) && MarketRefreshPolicy.samePage(it, key, range)
                }
                publishSplMarket(if (kept != null) {
                    MarketRefreshPolicy.failedRefreshState(
                        prior = kept,
                        points = points,
                        candles = candles,
                        // RETEST10H: exchange series counts as landed.
                        chartLanded = exchangeLanded ||
                            (!chartFailed && !chartTooNew) ||
                            chartFallbackLanded,
                        chartAttemptFailed = chartFailed,
                        fetchedAtMillis = fetchedAt,
                        chartUnusable = chartUnusable,
                        chartTooNew = chartTooNew,
                        chartIsFallback = chartFallbackLanded,
                    )
                } else {
                    val keptPriorChart = if (chartFailed && points.isEmpty()) {
                        prior?.takeIf {
                            MarketRefreshPolicy.samePage(it, key, range) &&
                                it.points.isNotEmpty()
                        }
                    } else {
                        null
                    }
                    AssetMarketUi(
                        key, stats,
                        keptPriorChart?.points ?: points,
                        range, loading = false,
                        candles = keptPriorChart?.candles ?: candles,
                        statsOutcome = outcome,
                        statsAtMillis = if (stats != null) fetchedAt else null,
                        chartAtMillis = keptPriorChart?.chartAtMillis
                            ?: if (points.isNotEmpty() || candles.isNotEmpty()) fetchedAt else null,
                        chartFailed = chartFailed,
                        chartUnusable = chartUnusable,
                        chartTooNew = chartTooNew &&
                            keptPriorChart == null,
                        chartIsFallback = keptPriorChart?.chartIsFallback
                            ?: chartFallbackLanded,
                    )
                })
            }
        }
    }

    // ---------- Batch 1: non-EVM native market page ----------

    private val _nativeMarket = MutableStateFlow<AssetMarketUi?>(null)
    val nativeMarket: StateFlow<AssetMarketUi?> = _nativeMarket.asStateFlow()
    private var nativeMarketLoadSeq = 0

    /**
     * Batch 1 (audit A): BTC/SOL/XRP/DOGE/ADA/... natives
     * had NO chart path at all — balance + receive only.
     * Exchange tier first (venue failover, identity = the
     * wallet's own chain kind), CoinGecko id rescue second,
     * sanity-gated against the row price before publish.
     * Stats stay null (no DEX pair); the section renders
     * price from the row and the chart from here.
     */
    fun loadNativeMarket(
        kind: String,
        range: com.bawa.wallet.market.ChartRange =
            com.bawa.wallet.market.ChartRange.H24,
        fallbackPrice: java.math.BigDecimal? = null,
    ) {
        val key = "native:$kind"
        val seq = ++nativeMarketLoadSeq
        val fetchStartedAt = System.currentTimeMillis()
        val prior = _nativeMarket.value
        _nativeMarket.value = MarketRefreshPolicy.loadingState(
            prior, key, range,
            nativeMarketSnapshots[MarketRefreshPolicy.snapshotKey(key, range)],
        )
        viewModelScope.launch {
            var chartFailed = false
            var points: List<com.bawa.wallet.market.ChartPoint> = emptyList()
            var candles: List<com.bawa.wallet.market.Candle> = emptyList()
            val symbols = com.bawa.wallet.market
                .ExchangeChartPolicy.forNonEvmKind(kind)
            val exchange = symbols?.let {
                runCatching {
                    app.marketService.fetchExchangeChartData(it, range, fallbackPrice)
                }.onFailure { e -> if (e is CancellationException) throw e }
                    .getOrNull()
            }?.takeIf { chart ->
                com.bawa.wallet.market.ExchangeChartPolicy.publishable(
                    chart.candles, chart.intervalSeconds,
                    System.currentTimeMillis() / 1000, fallbackPrice,
                )
            }
            if (exchange != null) {
                points = exchange.points
                candles = exchange.candles
            } else {
                val coinId = com.bawa.wallet.market
                    .CoinGeckoPolicy.idForNonEvmKind(kind)
                if (coinId != null) {
                    val cg = runCatching {
                        app.marketService.fetchCoinGeckoById(coinId, range)
                    }.onFailure { e ->
                        if (e is CancellationException) throw e
                        chartFailed = true
                    }.getOrDefault(emptyList())
                    if (cg.isNotEmpty() &&
                        com.bawa.wallet.market.ChartSeriesSanity
                            .consistentWith(fallbackPrice, cg.map { it.close })
                    ) {
                        points = cg
                        chartFailed = false
                    } else if (cg.isEmpty() && symbols != null) {
                        // Both tiers answered/failed with
                        // nothing: failed only if a leg threw.
                        chartFailed = chartFailed ||
                            app.marketService.lastExchangeFailure != null
                    }
                }
            }
            if (!MarketRefreshPolicy.isCurrentLoad(seq, nativeMarketLoadSeq)) {
                return@launch
            }
            if (_nativeMarket.value?.assetKey == key &&
                _nativeMarket.value?.range == range
            ) {
                val keptPrior = if (points.isEmpty()) {
                    prior?.takeIf {
                        MarketRefreshPolicy.samePage(it, key, range) &&
                            it.points.isNotEmpty()
                    }
                } else {
                    null
                }
                publishNativeMarket(AssetMarketUi(
                    assetKey = key,
                    stats = null,
                    points = keptPrior?.points ?: points,
                    range = range,
                    loading = false,
                    candles = keptPrior?.candles ?: candles,
                    statsOutcome = StatsOutcome.NO_DATA,
                    chartAtMillis = keptPrior?.chartAtMillis
                        ?: if (points.isNotEmpty()) fetchStartedAt else null,
                    chartFailed = chartFailed && keptPrior == null,
                ))
            }
        }
    }

    // ---------- PR-2: token security signals ----------

    private val _tokenSecurity = MutableStateFlow<TokenSecurityUi?>(null)
    val tokenSecurity: StateFlow<TokenSecurityUi?> = _tokenSecurity.asStateFlow()
    private var tokenSecurityKey: String? = null
    private var tokenSecurityAtMillis: Long = 0

    private val _splSecurity = MutableStateFlow<TokenSecurityUi?>(null)
    val splSecurity: StateFlow<TokenSecurityUi?> = _splSecurity.asStateFlow()
    private var splSecurityMint: String? = null
    private var splSecurityAtMillis: Long = 0

    /**
     * PR-2: the token page Security section's reads for one
     * EVM contract asset. Same discipline as the G12
     * approvals scan (throttled to one run per asset per 15
     * minutes, keyed, switch-safe discard) minus the owner
     * keying — contract signals are account-independent
     * facts. A wholesale failure still settles the section:
     * the fallback facts describe a page where nothing could
     * be read, so every signal renders as its chip rather
     * than the section hanging in its loading state.
     */
    fun loadTokenSecurity(asset: AssetRow) {
        val contract = asset.contract ?: return
        val key = "${asset.chain.chainId}:${contract.lowercase()}"
        val now = System.currentTimeMillis()
        val current = _tokenSecurity.value
        if (tokenSecurityKey == key && current?.signals != null &&
            ChangeCache.isFresh(tokenSecurityAtMillis, now, 15 * 60_000L)
        ) {
            return
        }
        val carried = current?.takeIf { it.assetKey == key }?.signals
        tokenSecurityKey = key
        viewModelScope.launch {
            _tokenSecurity.value = TokenSecurityUi(key, loading = true, signals = carried)
            // SIMP: the facts are kept beside the signals
            // they produced, so the section's fact rows
            // (owner address, total supply) read the very
            // reads the signals judged — no second fetch.
            var facts: com.bawa.wallet.ui.TokenSecurityPolicy.EvmFacts? = null
            val signals = runCatching {
                val read = app.tokenSecurityService.evmFacts(asset.chain, contract)
                facts = read
                com.bawa.wallet.ui.TokenSecurityPolicy.evmSignals(read)
            }.getOrElse {
                com.bawa.wallet.ui.TokenSecurityPolicy.evmSignals(
                    com.bawa.wallet.ui.TokenSecurityPolicy.EvmFacts(
                        blockscoutCovered = asset.chain.blockscoutBase.isNotBlank(),
                        holdersCount = null,
                        top10SharePct = null,
                        owner = com.bawa.wallet.ui.TokenSecurityPolicy.OwnerRead.UNREADABLE,
                    ),
                )
            }
            tokenSecurityAtMillis = System.currentTimeMillis()
            if (tokenSecurityKey == key) {
                _tokenSecurity.value = TokenSecurityUi(
                    key, loading = false, signals = signals,
                    ownerAddress = facts?.ownerAddress,
                    totalSupplyRaw = facts?.totalSupplyRaw,
                )
            }
        }
    }

    /**
     * PR-2: the SPL twin — mint/freeze authority signals for
     * one mint, shown on the SOL detail's expanded holding
     * (the SPL token's detail surface in this app; recorded
     * deviation from the plan's "token page" framing in the
     * PR-2 branch file). Same throttle + settle discipline
     * as [loadTokenSecurity], keyed by mint.
     */
    fun loadSplSecurity(mint: String) {
        val now = System.currentTimeMillis()
        val current = _splSecurity.value
        if (splSecurityMint == mint && current?.signals != null &&
            ChangeCache.isFresh(splSecurityAtMillis, now, 15 * 60_000L)
        ) {
            return
        }
        val carried = current?.takeIf { it.assetKey == mint }?.signals
        splSecurityMint = mint
        viewModelScope.launch {
            _splSecurity.value = TokenSecurityUi(mint, loading = true, signals = carried)
            var solFacts: com.bawa.wallet.ui.TokenSecurityPolicy.SolFacts? = null
            val signals = runCatching {
                val read = app.tokenSecurityService.solFacts(mint)
                solFacts = read
                com.bawa.wallet.ui.TokenSecurityPolicy.solSignals(read)
            }.getOrElse {
                com.bawa.wallet.ui.TokenSecurityPolicy.solSignals(
                    com.bawa.wallet.ui.TokenSecurityPolicy.SolFacts(
                        mintRead = false, mintAuthority = null, freezeAuthority = null,
                    ),
                )
            }
            splSecurityAtMillis = System.currentTimeMillis()
            if (splSecurityMint == mint) {
                _splSecurity.value = TokenSecurityUi(
                    mint, loading = false, signals = signals,
                    totalSupplyRaw = solFacts?.totalSupplyRaw,
                    supplyDecimals = solFacts?.supplyDecimals,
                )
            }
        }
    }

    // Mega token-chart: pump.fun bonding-curve facts for
    // one mint (progress + complete), read on-chain via
    // the curve PDA. Null = not a curve token / unreadable
    // (row absent, never an error state).
    private val _pumpCurve =
        MutableStateFlow<Pair<String, com.bawa.wallet.market.PumpCurvePolicy.Curve>?>(null)
    val pumpCurve: StateFlow<Pair<String, com.bawa.wallet.market.PumpCurvePolicy.Curve>?> =
        _pumpCurve.asStateFlow()
    private var pumpCurveMint: String? = null

    fun loadPumpCurve(mint: String) {
        if (pumpCurveMint == mint && _pumpCurve.value?.first == mint) return
        pumpCurveMint = mint
        viewModelScope.launch {
            val curve = runCatching {
                val mintBytes = com.bawa.wallet.nonevm.Base58.decode(mint)
                if (mintBytes.size != 32) return@runCatching null
                val (curveBytes, _) =
                    com.bawa.wallet.nonevm.ProgramAddress.findProgramAddress(
                        listOf(
                            "bonding-curve".toByteArray(Charsets.US_ASCII),
                            mintBytes,
                        ),
                        com.bawa.wallet.nonevm.Base58.decode(
                            com.bawa.wallet.market.PumpCurvePolicy.PROGRAM_ID,
                        ),
                    )
                val data = app.solService.accountData(
                    com.bawa.wallet.nonevm.Base58.encode(curveBytes),
                )
                com.bawa.wallet.market.PumpCurvePolicy.decode(data)
            }.onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (pumpCurveMint == mint) {
                _pumpCurve.value = curve?.let { mint to it }
            }
        }
    }

    // Batch 3 (minor12h item 5): CoinGecko token details
    // (supply/ATH/ATL/rank/links) for the professional
    // token page. One keyed flow; loaders throttle to the
    // service's 1h cache, failures settle as null details
    // (rows absent — price/chart states are untouched).
    private val _tokenDetails = MutableStateFlow<TokenDetailsUi?>(null)
    val tokenDetails: StateFlow<TokenDetailsUi?> = _tokenDetails.asStateFlow()
    private var tokenDetailsKey: String? = null
    private var tokenDetailsAtMillis: Long = 0

    private fun loadTokenDetails(
        key: String,
        fetch: suspend () -> com.bawa.wallet.market.TokenDetails?,
    ) {
        val now = System.currentTimeMillis()
        if (tokenDetailsKey == key && _tokenDetails.value?.assetKey == key &&
            ChangeCache.isFresh(tokenDetailsAtMillis, now, 15 * 60_000L)
        ) {
            return
        }
        tokenDetailsKey = key
        viewModelScope.launch {
            val details = runCatching { fetch() }.getOrNull()
            tokenDetailsAtMillis = System.currentTimeMillis()
            if (tokenDetailsKey == key) {
                _tokenDetails.value = TokenDetailsUi(key, details)
            }
        }
    }

    fun loadEvmTokenDetails(asset: AssetRow) {
        val key = "${asset.chain.chainId}:${asset.contract?.lowercase() ?: "native"}"
        loadTokenDetails(key) {
            app.marketService.fetchTokenDetails(asset.chain, asset.contract)
        }
    }

    fun loadSplTokenDetails(mint: String) {
        loadTokenDetails("solana:$mint") {
            app.marketService.fetchSolanaTokenDetails(mint)
        }
    }

    fun loadNativeTokenDetails(kind: String) {
        loadTokenDetails("native:$kind") {
            app.marketService.fetchNativeTokenDetails(kind)
        }
    }

    // AUD-090: the locked-state answer is computed once, not
    // re-read from disk on every recomposition of the unlock
    // screen (the getter used to load and parse the vault
    // file per call while locked). The lazy reads only when
    // a vault exists — during onboarding it never initialises.
    private val deviceUnlockAtStart: Boolean by lazy {
        runCatching { app.loadVault().deviceWrapIv() != null }.getOrDefault(false)
    }

    val hasDeviceUnlock: Boolean
        get() = vault?.deviceWrapIv() != null || (app.vaultExists() && deviceUnlockAtStart)

    // BUGFIX B4b (OP-DEVICE-CIPHER): after a legacy-AAD device
    // unlock the blob needs a re-seal; AppRoot offers it once
    // per unlock. Dismissing keeps the legacy blob (it still
    // opens via the fallback) and the offer returns next unlock.
    private val _deviceResealPending = MutableStateFlow(false)
    val deviceResealPending: StateFlow<Boolean> = _deviceResealPending.asStateFlow()

    fun dismissDeviceReseal() { _deviceResealPending.value = false }

    /** Re-seal with an authenticated wrap cipher; commits any
     *  pending StrongBox migration only on persist success. */
    fun resealDeviceWrap(cipher: javax.crypto.Cipher): Boolean {
        val ok = runCatching { vault?.resealDeviceWrap(cipher) == true }
            .getOrDefault(false)
        if (ok) {
            com.bawa.wallet.vault.AndroidKeystoreProvider
                .commitStrongBoxMigration()
            _deviceResealPending.value = false
        } else {
            com.bawa.wallet.vault.AndroidKeystoreProvider
                .discardPendingStrongBoxKey()
        }
        return ok
    }

    fun discardPendingDeviceResealKey() {
        com.bawa.wallet.vault.AndroidKeystoreProvider
            .discardPendingStrongBoxKey()
    }

    // AUD-097: the unlock failure counter and the 30-second
    // lockout live in prefs, not in the Unlock screen's
    // remember state — recreating the Activity (rotation,
    // process death) used to reset both, so the pause the
    // B16 copy promises could be skipped by rotating the
    // phone. The numbers (5 failures, 30 s) are unchanged.
    // B7-02: the deadline is stored on BOTH clocks and judged
    // by UnlockLockoutPolicy — monotonic elapsedRealtime
    // decides within a boot (moving the device clock forward
    // used to skip the pause), wall clock is the reboot /
    // legacy-record fallback, either leg capped at 30 s.
    // These writes commit() synchronously: apply() left a
    // process-death window that dropped the counter/lockout.
    fun unlockLockoutRemainingMillis(): Long =
        UnlockLockoutPolicy.remainingMillis(
            wallUntilMillis =
                app.prefs.safeGetLong("unlock_lockout_until", 0L),
            elapsedUntilMillis =
                app.prefs.safeGetLong("unlock_lockout_elapsed_until", 0L),
            wallNowMillis = System.currentTimeMillis(),
            elapsedNowMillis = android.os.SystemClock.elapsedRealtime(),
        )

    fun unlockFailureCount(): Int = app.prefs.safeGetInt("unlock_failures", 0)

    /** Records one failed unlock; returns true when this
     *  failure trips the lockout (the counter then resets). */
    fun recordFailedUnlock(): Boolean {
        val next = unlockFailureCount() + 1
        return if (next >= UnlockLockoutPolicy.MAX_FAILURES) {
            app.prefs.edit()
                .putInt("unlock_failures", 0)
                .putLong(
                    "unlock_lockout_until",
                    System.currentTimeMillis() +
                        UnlockLockoutPolicy.DURATION_MILLIS,
                )
                .putLong(
                    "unlock_lockout_elapsed_until",
                    android.os.SystemClock.elapsedRealtime() +
                        UnlockLockoutPolicy.DURATION_MILLIS,
                )
                .commit()
            true
        } else {
            app.prefs.edit().putInt("unlock_failures", next).commit()
            false
        }
    }

    fun clearUnlockFailures() {
        app.prefs.edit()
            .putInt("unlock_failures", 0)
            .putLong("unlock_lockout_until", 0L)
            .putLong("unlock_lockout_elapsed_until", 0L)
            .commit()
    }

    // ---------- wallet lifecycle ----------

    /**
     * B0-CRASH-HARDENING: create/import is a guarded chain.
     * Returns true only when the wallet is created AND open.
     * Any throw becomes a plain [lifecycleError] — never a
     * crash. If the vault was already saved when the failure
     * hit, the gate goes to LOCKED so the next step (and the
     * next launch) is the ordinary unlock screen, and the
     * message says the wallet was saved. The password array
     * is wiped on every path (Vault.create takes ownership,
     * but its entry guard can throw before that).
     */
    fun createWallet(
        mnemonic: String,
        password: CharArray,
        deviceCipher: javax.crypto.Cipher?,
        origin: com.bawa.wallet.vault.WalletOrigin,
        // Q1: true only when the create journey postponed
        // the backup (the quiz was never walked). Defaulted:
        // the programmatic callers (test harnesses modelling
        // a normally-created wallet) record the verified
        // state their premise assumes.
        backupDeferred: Boolean = false,
        // BUGFIX B2 (CORE-025/103): the optional extra word,
        // exactly as typed (never trimmed — a trailing space
        // is a different word and a different wallet). Empty
        // is the plain wallet, as before.
        passphrase: String = "",
    ): Boolean {
        _lifecycleError.value = null
        val backupState =
            com.bawa.wallet.vault.recordedBackupState(origin, backupDeferred)
        val created = try {
            val secrets =
                WalletSecrets(
                    // DEEPTEST: store ONLY the canonical phrase.
                    // A numbered/punctuated import paste was
                    // diagnosed in normalized form; storing the
                    // raw paste would derive a different wallet
                    // than the one that passed diagnosis. Created
                    // phrases are already canonical (identity).
                    MnemonicDiagnoser.normalize(mnemonic),
                    origin = origin, backupState = backupState,
                    passphrase = passphrase,
                    // BUGFIX B4b (DSGN-295): the quiz pass that
                    // produced a VERIFIED record is timestamped
                    // into the payload at creation.
                    backupVerifiedAtMs = if (
                        backupState == com.bawa.wallet.vault.WalletBackupState.VERIFIED
                    ) {
                        System.currentTimeMillis()
                    } else {
                        0L
                    },
                )
            // RC2 forgot-password recovery: the user confirmed
            // replacing the locked wallet; the old vault file is
            // removed only now, at the moment the new wallet is
            // created — never by the recovery screen itself.
            if (recoveryReplacePending) {
                runCatching { app.vaultFile.delete() }
                recoveryReplacePending = false
                // Error-fix 2026-12-25: the replaced wallet's
                // state goes with it — wrapped old password,
                // password-off pref, pending records, settle
                // sets (WalletReplaceCleanupPolicy) — and its
                // background worker stops. commit(): a process
                // death must not resurrect the old wrap.
                runCatching {
                    val editor = app.prefs.edit()
                    com.bawa.wallet.data.WalletReplaceCleanupPolicy
                        .keysToClear(app.prefs.all.keys)
                        .forEach { editor.remove(it) }
                    editor.putBoolean(PASSWORD_UNLOCK_PREF, true).commit()
                }
                _passwordUnlockRequired.value = true
                com.bawa.wallet.data.PortfolioRefreshWorker.cancel(app)
            }
            if (deviceCipher != null) {
                Vault.createWithDeviceCipher(
                    app.vaultFile, password, secrets.toPayload(), deviceCipher,
                )
            } else {
                Vault.create(app.vaultFile, password, secrets.toPayload(), null)
            }
        } catch (e: Throwable) {
            password.fill('\u0000')
            android.util.Log.w(
                "WalletVM", "wallet creation failed: ${e.javaClass.simpleName}",
            )
            _lifecycleError.value = CrashHardeningPolicy.messageFor(
                e, CrashHardeningPolicy.CREATE_FAILED,
            )
            // A vault file that did land must present as an
            // ordinary locked wallet, not a half-state.
            if (app.vaultExists()) _gate.value = Gate.LOCKED
            return false
        }
        vault = created
        // D5 walkthrough defect: a persisted watch selection
        // from before this wallet existed must not resurrect
        // over the newly created/imported wallet (afterUnlock
        // restores it, and the home chip read WATCH-ONLY over
        // the fresh wallet; Send would be watch-blocked).
        // The watch LIST stays in Accounts; only the
        // selection clears. A failed creation above returns
        // before this point, so resume-watch is untouched.
        _watching.value = null
        runCatching {
            app.prefs.edit().remove(WatchAccounts.KEY_SELECTED).apply()
        }
        // Q1: a postponement starts its escalation clock
        // (BackupReminderPolicy's bookkeeping — device-local
        // prefs; the DEFERRED truth itself is in the payload
        // above, so losing this can only soften the ladder).
        if (backupState == com.bawa.wallet.vault.WalletBackupState.DEFERRED) {
            runCatching {
                BackupReminderPolicy.recordDeferral(
                    app.prefs, System.currentTimeMillis(),
                )
            }
        }
        if (!afterUnlock()) {
            // afterUnlock already re-locked the vault and set
            // the gate; the words here name the saved state.
            if (_lifecycleError.value == CrashHardeningPolicy.UNLOCK_FAILED) {
                _lifecycleError.value = CrashHardeningPolicy.CREATED_BUT_LOCKED
            }
            return false
        }
        // PR-1: creation — by either path — ends on the
        // ready step, not straight in the app. Set after
        // afterUnlock so the gate is UNLOCKED when AppRoot
        // first reads the flag.
        _readyStepPending.value = true
        return true
    }

    /**
     * PR-1: the ready step's two exits. Receive records the
     * same one-shot shortcut the launcher uses, which
     * MainScaffold consumes once to open the Receive tab;
     * Skip records nothing and lands on Portfolio. Clearing
     * the flag is what swaps AppRoot from the onboarding
     * composable to the scaffold.
     */
    fun finishReadyStep(openReceive: Boolean) {
        if (openReceive) pendingShortcut = "receive"
        _readyStepPending.value = false
    }

    /**
     * B0-CRASH-HARDENING: true = open. False with
     * [lifecycleError] null = wrong password (the only case
     * the unlock screen counts toward the pause). False with
     * [lifecycleError] set = the vault/setup failed on this
     * device; the gate stays LOCKED and nothing crashes.
     */
    fun unlockWithPassword(password: CharArray): Boolean {
        _lifecycleError.value = null
        val loaded = loadedVault()
        if (loaded == null) {
            password.fill('\u0000')
            return false
        }
        val ok = try {
            loaded.unlockWithPassword(password)
        } catch (e: Throwable) {
            password.fill('\u0000')
            relockAfterFailure(e)
            return false
        }
        return if (ok) afterUnlock() else false
    }

    fun unlockWithDeviceCipher(cipher: javax.crypto.Cipher): Boolean {
        _lifecycleError.value = null
        val loaded = loadedVault()
        if (loaded == null) return false
        val ok = try {
            loaded.unlockWithDeviceCipher(cipher)
        } catch (e: Throwable) {
            relockAfterFailure(e)
            return false
        }
        if (ok && loaded.deviceWrapNeedsReseal) {
            _deviceResealPending.value = true
        }
        return if (ok) afterUnlock() else false
    }

    /** Async create/import for the UI: IO thread, busy flag,
     *  result on the main thread. See [_lifecycleBusy]. */
    fun createWalletAsync(
        mnemonic: String,
        password: CharArray,
        deviceCipher: javax.crypto.Cipher?,
        origin: com.bawa.wallet.vault.WalletOrigin,
        backupDeferred: Boolean = false,
        passphrase: String = "",
        onResult: (Boolean) -> Unit,
    ) {
        if (_lifecycleBusy.value) {
            password.fill('\u0000')
            return
        }
        _lifecycleBusy.value = true
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                createWallet(mnemonic, password, deviceCipher, origin, backupDeferred, passphrase)
            }
            _lifecycleBusy.value = false
            onResult(ok)
        }
    }

    /** Async password unlock for the UI. See [_lifecycleBusy]. */
    fun unlockWithPasswordAsync(password: CharArray, onResult: (Boolean) -> Unit) {
        if (_lifecycleBusy.value) {
            password.fill('\u0000')
            return
        }
        _lifecycleBusy.value = true
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { unlockWithPassword(password) }
            _lifecycleBusy.value = false
            onResult(ok)
        }
    }

    /** Async fingerprint unlock for the UI. See [_lifecycleBusy]. */
    fun unlockWithDeviceCipherAsync(
        cipher: javax.crypto.Cipher,
        onResult: (Boolean) -> Unit,
    ) {
        if (_lifecycleBusy.value) return
        _lifecycleBusy.value = true
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { unlockWithDeviceCipher(cipher) }
            _lifecycleBusy.value = false
            onResult(ok)
        }
    }

    /**
     * B0-CRASH-HARDENING: loading the vault file can throw
     * (corrupt/tampered/unknown-version record — Vault.load
     * fails closed by design). That throw used to escape the
     * unlock tap and crash every attempt. Now it is a plain
     * error state on the unlock screen; null = unreadable.
     */
    fun loadedVault(): Vault? {
        vault?.let { return it }
        return try {
            app.loadVault().also { vault = it }
        } catch (e: Throwable) {
            android.util.Log.w(
                "WalletVM", "vault load failed: ${e.javaClass.simpleName}",
            )
            _lifecycleError.value = CrashHardeningPolicy.VAULT_UNREADABLE
            null
        }
    }

    /**
     * B0-CRASH-HARDENING: the amplifier killer. Any failure
     * after the data key was set re-locks the vault (wiping
     * the key) and returns the gate to LOCKED, so the next
     * attempt is a fresh unlock — never the old
     * "already unlocked" IllegalStateException crash loop.
     */
    private fun relockAfterFailure(failure: Throwable) {
        android.util.Log.w(
            "WalletVM", "unlock setup failed: ${failure.javaClass.simpleName}",
        )
        runCatching { vault?.lock() }.onFailure {
            android.util.Log.w("WalletVM", "relock failed: ${it.javaClass.simpleName}")
        }
        _gate.value =
            if (app.vaultExists()) Gate.LOCKED else Gate.NEEDS_WALLET
        _lifecycleError.value = CrashHardeningPolicy.messageFor(
            failure, CrashHardeningPolicy.UNLOCK_FAILED,
        )
    }

    private fun afterUnlock(): Boolean {
        val v = vault ?: return false
        return try {
            val secrets = v.withPayload { WalletSecrets.fromPayload(it) }
            // PR-1: the origin record rides the payload parse
            // that already happens here — no second decryption.
            _walletOrigin.value = secrets.origin
            // Q1: the backup record rides the same parse.
            _backupState.value = secrets.backupState
            _backupVerifiedAtMs.value = secrets.backupVerifiedAtMs
            buildAccounts(secrets.seedMaterial())
            // G31: the watch list + a persisted watch selection
            // restore before any observer or refresh reads the
            // address, so a restored watch account is the account
            // every surface below renders.
            loadWatchAccounts()
            restoreWatchSelection()
            // U8: don't flash a previous session's P&L figure before
            // the post-unlock refresh re-evaluates it.
            _portfolioPnl.value =
                com.bawa.wallet.data.PortfolioSnapshotPolicy.State.Pending
            _gate.value = Gate.UNLOCKED
            startAutoLock(v)
            restartBalanceObserver()
            // G3: this account's hidden home rows.
            loadHiddenHomeRows()
            // G2: the strip's pending count starts from the journal.
            refreshPendingCount()
            // U11: this account's tx notes (the feed observes them).
            observeTxNotes()
            // G27: the search recents (device-level, not per-account:
            // they name public tokens, never addresses or secrets).
            loadSearchRecents()
            viewModelScope.launch {
                refreshAll()
                // B0: a contacts/database failure here is the
                // database-error state, not process death.
                try {
                    loadAddressBook()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    noteDatabaseFailure(e)
                }
            }
            true
        } catch (e: Throwable) {
            relockAfterFailure(e)
            false
        }
    }

    /** B0-CRASH-HARDENING: one place records a local-database
     *  failure as the plain Portfolio error state. */
    private fun noteDatabaseFailure(failure: Throwable) {
        android.util.Log.w(
            "WalletVM", "database read failed: ${failure.javaClass.simpleName}",
        )
        _databaseError.value = CrashHardeningPolicy.DATABASE_ERROR
    }

    /** Portfolio's Retry for [databaseError]: re-run the
     *  balance observer (and the notes observer) from scratch. */
    fun retryDatabaseReads() {
        _databaseError.value = null
        restartBalanceObserver()
        observeTxNotes()
        refreshAll()
    }

    // ---------- accounts (B21) ----------

    private val _accounts = MutableStateFlow<List<AccountUi>>(emptyList())
    val accounts: StateFlow<List<AccountUi>> = _accounts.asStateFlow()

    private val _accountIndex = MutableStateFlow(0)
    val accountIndex: StateFlow<Int> = _accountIndex.asStateFlow()

    private var balancesJob: kotlinx.coroutines.Job? = null

    private fun restartBalanceObserver() {
        balancesJob?.cancel()
        balancesJob = viewModelScope.launch { observeBalances() }
    }

    /**
     * Builds the account list from prefs (count, selection, labels —
     * none of it secret) and derives each address from the mnemonic.
     * The derivation is BIP-44 index-based, the MetaMask model: one
     * recovery phrase, many accounts.
     */
    private fun buildAccounts(mnemonic: SeedMaterial) {
        // B0-CRASH-HARDENING: bounded before native derivation
        // (a corrupt huge count was an unlock-time hang/crash),
        // and type-drift-safe reads.
        val count = CrashHardeningPolicy.boundedAccountCount(
            app.prefs.safeGetInt("account_count", 1),
        )
        val addresses = KeyEngine.evmAddresses(mnemonic, count)
        // C3 item 10: only visible indices are listed (Remove
        // wallet hides; account_count stays the max derived,
        // so a downgrade still derives every account). The
        // stored selection is honoured only when visible.
        val visible = ManageWalletPolicy.visibleIndices(
            runCatching {
                app.prefs.getStringSet("account_visible_indices", null)
            }.getOrNull(),
            count,
        )
        val storedSelected = app.prefs.safeGetInt("account_index", 0)
        // BH-202 live repro: a rebuild (Add account) must
        // never switch the session selection to a stale
        // stored index — the current selection wins when
        // it is still visible; stored only seeds unlock.
        val current = _accountIndex.value
        val selected = when {
            _accounts.value.isNotEmpty() && current in visible -> current
            storedSelected in visible -> storedSelected
            else -> visible.first()
        }
        _accounts.value = visible.map { i ->
            AccountUi(
                index = i,
                name = app.prefs.safeGetString("account_name_$i", null) ?: "Account ${i + 1}",
                address = addresses[i],
            )
        }
        _accountIndex.value = selected
        _address.value = addresses[selected]
    }

    /**
     * RECHECK F3 (CORE-032): the address at a receive/change
     * branch + index, derived from the unlocked phrase. Null
     * when locked/watching or derivation fails — the Receive
     * picker then keeps the account's own address and says so,
     * never a guessed address.
     */
    fun receiveAddressAt(branch: Int, index: Int): String? {
        if (_watching.value != null) return null
        return runCatching {
            KeyEngine.evmAddressAt(secrets().seedMaterial(), branch, index)
        }.getOrNull()
    }

    fun selectAccount(index: Int) {
        val list = _accounts.value
        // C3: index is a derivation index, not a list
        // position — hidden accounts make them differ.
        val target = list.firstOrNull { it.index == index } ?: return
        // G31: re-selecting the current derived account is a
        // no-op — unless a watch account is active, in which
        // case this is the switch back to your own account.
        if (index == _accountIndex.value && _watching.value == null) return
        app.prefs.edit()
            .putInt("account_index", index)
            .remove(WatchAccounts.KEY_SELECTED)
            .apply()
        _accountIndex.value = index
        _watching.value = null
        _address.value = target.address
        applyAccountSwitch()
    }

    /**
     * The per-account reset + refresh every account switch
     * performs (B21's discipline, shared by derived and
     * watch-only selection): nothing from the previous account
     * — history, feed, market page, P&L, home status, hidden
     * rows, non-EVM rows — may render against the new address.
     * Assumes [_address] already names the incoming account.
     */
    private fun applyAccountSwitch() {
        // BH-004: drafts belong to the outgoing account.
        preservedSendRecipient = ""
        preservedSendAmount = null
        preservedSwapAmount = null
        preservedSwapFromKey = null
        preservedSwapToKey = null
        preservedAddTokenContract = ""
        preservedAddTokenChainIndex = null
        preservedNonEvmDraftKey = null
        preservedNonEvmRecipient = ""
        preservedNonEvmAmount = ""
        preservedNonEvmSendKey = null
        preservedNonEvmSwapKey = null
        preservedSolSwapAmount = ""
        preservedSolSwapFromMint = null
        preservedSolSwapToMint = null
        _history.value = emptyList()
        // U11: the feed reloads for the new account on entry; the
        // notes observer restarts against the new address.
        _activityChains.value = emptyList()
        observeTxNotes()
        _market.value = null
        // U8: never show the previous account's P&L against this
        // one — back to Pending until this account's own snapshots
        // are evaluated by the refresh below.
        _portfolioPnl.value =
            com.bawa.wallet.data.PortfolioSnapshotPolicy.State.Pending
        // G1/G2/G3: the home status state belongs to the account
        // too — a switch resets it rather than showing the
        // previous account's freshness, checks or hidden rows.
        _lastRefreshAt.value = null
        _lastRefreshFailed.value = false
        // FIX-ALL BH-307 (W5e trace 9): the stale-prices
        // banner and the previous account's EVM total/assets
        // must not carry across a switch.
        _pricesStale.value = false
        _totalUsd.value = null
        _assets.value = emptyList()
        _homeFeeSample.value = null
        _homeApprovals.value = ApprovalsCheck.NotChecked
        homeApprovalsAddress = null
        // AUD-019/AUD-020: the token page's per-token states are
        // account-scoped too — reset them (and their keys) so a
        // later load for the new account starts clean instead of
        // carrying the previous account's scan/report.
        _tokenApprovals.value = null
        tokenApprovalsKey = null
        tokenApprovalsOwner = null
        _tokenPnl.value = null
        tokenPnlKey = null
        tokenPnlOwner = null
        loadHiddenHomeRows()
        refreshPendingCount()
        // G31: the non-EVM rows belong to the previous account
        // until its own refresh lands (refreshAll re-derives
        // them for a derived account; a watch account has none).
        // FIX-ALL BH-202: restore this account's own
        // last-known leg (derived only; watch has none)
        // so Home/Manage never collapse while it reloads.
        _nonEvm.value = if (_watching.value == null) {
            nonEvmByAccount[_accountIndex.value] ?: emptyList()
        } else {
            emptyList()
        }
        restartBalanceObserver()
        refreshAll()
    }

    /**
     * FIX-ALL BH-202/024/605: adds an account WITHOUT
     * switching to it. One tap used to create + select a
     * new empty account silently, collapsing the total
     * and stranding the user on an account they never
     * chose. The new/restored account appears in the
     * list with a banner; tapping its row is the switch.
     * C3 item 10: a hidden (removed) index is restored
     * first — same address, name and history return —
     * and only with none hidden is the next index derived.
     */
    fun addAccount() {
        val count = CrashHardeningPolicy.boundedAccountCount(
            app.prefs.safeGetInt("account_count", 1),
        )
        val visible = _accounts.value.map { it.index }
        val restore = ManageWalletPolicy.restoreCandidate(visible, count)
        if (restore != null) {
            app.prefs.edit()
                .putStringSet(
                    "account_visible_indices",
                    (visible + restore).map { it.toString() }.toSet(),
                )
                .apply()
            buildAccounts(secrets().seedMaterial())
            _accountRestored.value = restore
            return
        }
        // B0-CRASH-HARDENING: the same cap buildAccounts
        // enforces — never persist a count derivation refuses.
        if (count >= CrashHardeningPolicy.MAX_ACCOUNTS) return
        val newCount = count + 1
        app.prefs.edit().putInt("account_count", newCount).apply()
        buildAccounts(secrets().seedMaterial())
        _accountAdded.value = newCount - 1
    }

    /** FIX-ALL BH-202: index Add account just created, for
     *  the Accounts banner ("tap it to switch"). */
    private val _accountAdded = MutableStateFlow<Int?>(null)
    val accountAdded: StateFlow<Int?> = _accountAdded.asStateFlow()
    fun clearAccountAdded() { _accountAdded.value = null }

    /** C3 item 10: the index Add wallet just restored, for
     *  the Accounts screen's one-line confirmation. */
    private val _accountRestored = MutableStateFlow<Int?>(null)
    val accountRestored: StateFlow<Int?> = _accountRestored.asStateFlow()
    fun clearAccountRestored() { _accountRestored.value = null }

    /** Hidden (removed) account count — Total assets names
     *  the exclusion instead of silently shrinking. */
    val hiddenAccountCount: Int
        get() {
            val count = CrashHardeningPolicy.boundedAccountCount(
                app.prefs.safeGetInt("account_count", 1),
            )
            return ManageWalletPolicy.hiddenIndices(
                _accounts.value.map { it.index }, count,
            ).size
        }

    /**
     * C3 item 10: Remove wallet — hide one derived account
     * from this wallet. Funds and keys are untouched (the
     * account stays derivable from the phrase and returns
     * via Add wallet). The last visible account refuses.
     * Removing the selected account switches to the first
     * remaining visible with the full account-switch reset;
     * removing another leaves selection (incl. watch) alone.
     * Returns false when refused.
     */
    fun removeAccount(index: Int): Boolean {
        val visible = _accounts.value.map { it.index }
        if (!ManageWalletPolicy.canRemove(visible, index)) return false
        val after = visible - index
        val watching = _watching.value != null
        val newSelected = ManageWalletPolicy.selectionAfterRemove(
            after, index, _accountIndex.value, watching,
        )
        app.prefs.edit()
            .putStringSet(
                "account_visible_indices",
                after.map { it.toString() }.toSet(),
            )
            .putInt("account_index", newSelected)
            .apply()
        val selectionMoved = !watching && newSelected != _accountIndex.value
        val watchAddress = _watching.value?.address
        buildAccounts(secrets().seedMaterial())
        // A watch selection is untouched by removing a
        // derived account — buildAccounts pointed _address
        // at the derived selection; put the watch one back.
        if (watchAddress != null) _address.value = watchAddress
        if (selectionMoved) {
            // buildAccounts set address/index; the switch
            // reset clears the removed account's surfaces.
            applyAccountSwitch()
        } else if (!watching) {
            _accountIndex.value = newSelected
        }
        loadNetWorth()
        return true
    }

    fun renameAccount(index: Int, name: String) {
        val clean = name.trim().take(24).ifBlank { "Account ${index + 1}" }
        app.prefs.edit().putString("account_name_$index", clean).apply()
        _accounts.value = _accounts.value.map {
            if (it.index == index) it.copy(name = clean) else it
        }
    }

    // ---------- watch-only accounts (G31 / U18) ----------

    private val _watchAccounts = MutableStateFlow<List<WatchAccountUi>>(emptyList())
    val watchAccounts: StateFlow<List<WatchAccountUi>> = _watchAccounts.asStateFlow()

    /**
     * The watch account currently selected, or null when one of
     * the user's own (derived) accounts is active. This single
     * flag is what every signing funnel checks — see
     * [requireSignable]. The watch list and selection live in
     * prefs (addresses are public); the vault and the mnemonic
     * are never touched by anything in this section.
     */
    private val _watching = MutableStateFlow<WatchAccountUi?>(null)
    val watchAccount: StateFlow<WatchAccountUi?> = _watching.asStateFlow()

    private val _watchMessage = MutableStateFlow<String?>(null)
    val watchMessage: StateFlow<String?> = _watchMessage.asStateFlow()

    /** BH-606: editing/reopening the watch form clears its stale line. */
    fun clearWatchMessage() { _watchMessage.value = null }

    /**
     * The signing-layer refusal: while a watch account is
     * selected, every path that would sign throws
     * [WatchOnlyAccountException] before any key material is
     * read. Called by [currentSigner] (which funnels EVM sends,
     * swaps' execution, NFT transfers and approval revokes)
     * and directly by the entry points that sign outside it
     * (SOL/SPL sends, staking, Jupiter, BTC).
     */
    private fun requireSignable(action: String) {
        if (_watching.value != null) throw WatchOnlyAccountException(action)
        // S6-2: device trust is re-evaluated at the signing
        // moment itself (a debugger can attach, or root state
        // change, after the app started) and only the BLOCK
        // verdict refuses — here, in the one funnel every
        // signing path already passes, with the explanation in
        // the exception. WARN never refuses; it surfaces as a
        // banner on the review screens and in Security settings.
        val report = DeviceTrustPolicy.evaluate(DeviceTrustProbe.collect(app))
        _deviceTrust.value = report
        if (report.verdict == DeviceTrustVerdict.BLOCK_SIGNING) {
            throw DeviceTrustBlockedException(action, report)
        }
    }

    /**
     * S6-2: the latest device-trust report (DeviceTrustPolicy
     * over DeviceTrustProbe's local signals — nothing leaves
     * the device). Refreshed by every signing funnel pass and
     * by [refreshDeviceTrust].
     *
     * DEEP-LEVEL F-07 (placement only): the FIRST evaluation
     * no longer runs in this property initializer. The probe
     * does file-existence checks on a dozen paths, a SELinux
     * file read and five package lookups — running it eagerly
     * here put that I/O on the main thread at ViewModel
     * construction, before first composition. The flow now
     * starts from the empty-signals evaluation (a placeholder
     * that claims no findings) and the init block below
     * dispatches the first real evaluation onto
     * Dispatchers.IO, where it lands within moments of
     * construction. Nothing safety-relevant reads this flow
     * as its evidence: [requireSignable] re-probes
     * synchronously at every signing attempt, exactly as
     * before — that re-check is deliberately NOT moved,
     * cached or weakened by this change; the flow is only the
     * Security settings / banner surface's latest report.
     */
    private val _deviceTrust = MutableStateFlow(
        DeviceTrustPolicy.evaluate(DeviceTrustSignals()),
    )
    val deviceTrust: StateFlow<DeviceTrustReport> = _deviceTrust.asStateFlow()

    init {
        // F-07: the first device-trust evaluation, off the
        // main thread (see the _deviceTrust note above). The
        // signing funnel's own synchronous re-probe in
        // requireSignable is untouched by this dispatch.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            refreshDeviceTrust()
        }
    }

    fun refreshDeviceTrust() {
        _deviceTrust.value = DeviceTrustPolicy.evaluate(DeviceTrustProbe.collect(app))
    }

    // ---------- signing step-up (PR-8, plan 7.11) ----------

    /**
     * The in-flight step-up challenge, or null. Raised by
     * [requireStepUp] (which then throws), rendered by the
     * AppRoot StepUpChallengeDialog, and cleared either by
     * completion (both legs — see [maybeCompleteStepUp]) or
     * by [cancelStepUp]. Memory-only: a process death drops
     * the challenge and any grant with it, which fails
     * closed — the next above-threshold signing simply
     * challenges again.
     */
    private val _stepUpChallenge = MutableStateFlow<StepUpChallengeState?>(null)
    val stepUpChallenge: StateFlow<StepUpChallengeState?> = _stepUpChallenge.asStateFlow()

    /** RETEST10H SA-08: one-shot grant bound to action+value. */
    private var stepUpGrant: StepUpPolicy.Grant? = null

    /**
     * The step-up funnel gate, beside [requireSignable]:
     * value-bearing signing paths call this with the
     * prepared intent's fiat value (see StepUpPolicy for
     * the value classes and the unpriceable rule). When the
     * policy requires the check and no fresh grant exists,
     * the challenge state is raised for the AppRoot dialog
     * and [StepUpRequiredException] is thrown — nothing is
     * signed. When a fresh grant exists it is consumed
     * (one grant, one signing) and the call returns. With
     * the setting off, or the value at/below the threshold
     * or not applicable, this is a no-op and the signing
     * path is exactly as shipped. It runs after
     * requireSignable's refusals at every call site and
     * weakens nothing: it only ever adds a proof.
     */
    fun requireStepUp(action: String, value: StepUpValue) {
        val settings = StepUpPolicy.load(app.prefs)
        // BUGFIX B4b (WB-30): the daily cap rides the same
        // funnel — over-cap (or unpriceable under a cap) needs
        // the check as an override even below the threshold.
        val today = java.time.LocalDate.now().toString()
        val capOverride = StepUpPolicy.dailyCapOverrideRequired(
            settings, value, StepUpPolicy.spentToday(app.prefs, today),
        )
        if (!StepUpPolicy.required(settings, value) && !capOverride) {
            recordDailySpend(settings, today, value)
            return
        }
        val now = System.currentTimeMillis()
        if (StepUpPolicy.grantCovers(stepUpGrant, action, value, now)) {
            stepUpGrant = null
            recordDailySpend(settings, today, value)
            return
        }
        // A grant that does not cover this signing is void.
        stepUpGrant = null
        _stepUpChallenge.value = StepUpChallengeState(
            action = action,
            biometricRequired = hasDeviceUnlock,
            value = value,
        )
        throw StepUpRequiredException()
    }

    /** BUGFIX B4b (WB-30): a priced signing that passed the
     *  funnel counts toward today's cap total. */
    private fun recordDailySpend(
        settings: StepUpSettings,
        today: String,
        value: StepUpValue,
    ) {
        if (settings.dailyCapEnabled && value is StepUpValue.Priced) {
            StepUpPolicy.recordSpend(app.prefs, today, value.usd)
        }
    }

    /** The challenge's password leg: the non-destructive
     *  verify the reveal flow uses. A wrong password marks
     *  nothing and signs nothing. */
    fun stepUpPasswordVerified(password: CharArray): Boolean {
        val state = _stepUpChallenge.value ?: return false
        if (!verifyPassword(password)) return false
        _stepUpChallenge.value = state.copy(passwordDone = true)
        maybeCompleteStepUp()
        return true
    }

    /** The challenge's biometric leg: called only with an
     *  authenticated CryptoObject cipher in hand (the
     *  dialog's callback contract), never on a bare success
     *  flag. */
    fun stepUpBiometricVerified() {
        val state = _stepUpChallenge.value ?: return
        _stepUpChallenge.value = state.copy(biometricDone = true)
        maybeCompleteStepUp()
    }

    /** Abandoning the challenge: the grant is untouched
     *  (there is none) and the signing stays refused. */
    fun cancelStepUp() {
        _stepUpChallenge.value = null
    }

    private fun maybeCompleteStepUp() {
        val state = _stepUpChallenge.value ?: return
        if (StepUpPolicy.challengeComplete(state)) {
            stepUpGrant = StepUpPolicy.Grant(
                action = state.action,
                value = state.value,
                grantedAtMs = System.currentTimeMillis(),
            )
            _stepUpChallenge.value = null
        }
    }

    /**
     * PR-8: the fiat class of a Jupiter swap. Only the
     * wrapped-SOL input is priceable inside the funnel (the
     * SOL spot read the journal already uses); any other
     * input mint — and a missing quote, whose prepared
     * transaction the funnel cannot value at all — is
     * Unpriceable, so an enabled step-up is never silently
     * skipped for a swap this app cannot price here.
     */
    private suspend fun jupiterStepUpValue(
        quote: com.bawa.wallet.swap.JupiterClient.Quote?,
    ): StepUpValue {
        if (quote == null) return StepUpValue.Unpriceable
        if (quote.inputMint != "So11111111111111111111111111111111111111112") {
            return StepUpValue.Unpriceable
        }
        val spot = com.bawa.wallet.nonevm.SpotPrices.usd("SOLUSDT")
            ?: return StepUpValue.Unpriceable
        return StepUpValue.Priced(
            java.math.BigDecimal(quote.inAmount).movePointLeft(9) * spot,
        )
    }

    private fun loadWatchAccounts() {
        _watchAccounts.value = WatchAccounts.load(app.prefs).map { it.toUi() }
    }

    /** B21 discipline for watch selection: it persists across
     *  restarts and restores at unlock — before any observer
     *  or refresh reads [_address], so a restored watch
     *  account is the account every surface renders. */
    private fun restoreWatchSelection() {
        val selected = app.prefs.safeGetString(WatchAccounts.KEY_SELECTED, null) ?: return
        val target = _watchAccounts.value.firstOrNull { it.id == selected } ?: return
        _watching.value = target
        _address.value = target.address
    }

    /** Adds a watch target from raw input: a literal EVM
     *  address, or an ENS name (resolved first — the stored
     *  account is the resolved address, the name kept as its
     *  label source). */
    fun addWatchAccount(input: String, name: String) {
        when (val target = WatchAccountRules.classifyInput(input)) {
            is WatchAccountRules.Target.Invalid -> _watchMessage.value = target.message
            is WatchAccountRules.Target.Address -> finishAddWatch(target.address, name, null)
            is WatchAccountRules.Target.Xpub -> finishAddWatch(target.address, name, null, target.xpub)
            is WatchAccountRules.Target.EnsName -> {
                _watchMessage.value = "Resolving ${target.name}…"
                viewModelScope.launch {
                    val resolved = runCatching {
                        com.bawa.wallet.send.EnsResolver.resolve(target.name)
                    }.getOrNull()
                    if (resolved == null) {
                        _watchMessage.value =
                            "${target.name} has no address record, so it can't be watched."
                    } else {
                        finishAddWatch(resolved, name, target.name)
                    }
                }
            }
        }
    }

    private fun finishAddWatch(address: String, name: String, ensName: String?, xpub: String? = null) {
        val stored = WatchAccounts.load(app.prefs)
        when (
            val result = WatchAccountRules.validateNew(
                address = address,
                nameInput = name,
                ensName = ensName,
                derivedAddresses = _accounts.value.map { it.address },
                existingWatch = stored,
                xpub = xpub,
            )
        ) {
            is WatchAccountRules.AddResult.Error -> _watchMessage.value = result.message
            is WatchAccountRules.AddResult.Ok -> {
                val updated = stored + result.data
                WatchAccounts.save(app.prefs, updated)
                _watchAccounts.value = updated.map { it.toUi() }
                // FIX-ALL BH-202/205: adding a watch account
                // in an unlocked session does NOT switch to
                // it — the user stays on their account and
                // taps the watch row to view it. Only the
                // vault-less doorway admits + selects it.
                if (_gate.value == Gate.UNLOCKED) {
                    _watchMessage.value =
                        "Added ${result.data.name}. Tap it to view. " +
                            "Watch-only — this account can't sign."
                } else {
                    _watchMessage.value =
                        "Watching ${result.data.name}. Watch-only — this account can't sign."
                    selectWatchAccount(result.data.address.lowercase())
                }
                // GP-C (§3.2): an add from the Welcome doorway
                // (no vault) admits the watch-only session the
                // add just created — the user lands in the app
                // watching, not back on the doorway. Adds in an
                // unlocked session are unaffected (the policy
                // only moves the doorway state).
                _gate.value = WatchSessionPolicy.gateAfterWatchAdded(
                    _gate.value, app.vaultExists(),
                )
            }
        }
    }

    fun selectWatchAccount(id: String) {
        val target = _watchAccounts.value.firstOrNull { it.id == id } ?: return
        if (_watching.value?.id == id) return
        app.prefs.edit().putString(WatchAccounts.KEY_SELECTED, id).apply()
        _watching.value = target
        _address.value = target.address
        applyAccountSwitch()
    }

    fun renameWatchAccount(id: String, name: String) {
        val stored = WatchAccounts.load(app.prefs)
        val target = stored.firstOrNull { it.address.lowercase() == id } ?: return
        val clean = WatchAccountRules.cleanName(name, target.name)
        val updated = stored.map {
            if (it.address.lowercase() == id) it.copy(name = clean) else it
        }
        WatchAccounts.save(app.prefs, updated)
        _watchAccounts.value = updated.map { it.toUi() }
        val current = _watching.value
        if (current?.id == id) _watching.value = current.copy(name = clean)
    }

    fun removeWatchAccount(id: String) {
        val updated = WatchAccounts.load(app.prefs)
            .filterNot { it.address.lowercase() == id }
        WatchAccounts.save(app.prefs, updated)
        _watchAccounts.value = updated.map { it.toUi() }
        if (_watching.value?.id == id) {
            // Removing the account you are looking at returns
            // you to your own selected account — the full
            // switch, never a half-state with a dead address.
            app.prefs.edit().remove(WatchAccounts.KEY_SELECTED).apply()
            _watching.value = null
            _address.value = _accounts.value.firstOrNull { it.index == _accountIndex.value }?.address
            if (_address.value != null) applyAccountSwitch()
        }
        // GP-C (§3.2): in a vault-less watch session there is
        // no derived account to fall back to — the removal
        // must not strand the session on a dead address.
        // Another watched account takes over; when none
        // remain, the session ends at the doorway.
        if (_gate.value == Gate.WATCH) {
            val remaining = _watchAccounts.value
            when {
                remaining.isEmpty() -> _gate.value = Gate.NEEDS_WALLET
                _watching.value == null -> selectWatchAccount(remaining.first().id)
            }
        }
    }

    /**
     * GP-C (§3.2): admit the watch-only session — the state
     * behind Gate.WATCH. Loads the persisted watch list,
     * restores (or, failing a persisted selection, makes) the
     * selection, and runs the read-only half of afterUnlock's
     * startup: the balance observer, the refresh, the notes
     * observer, the search recents. Nothing here touches the
     * vault — there isn't one — and every signing funnel
     * keeps refusing via requireSignable while watching.
     * Called from the init block when the cold-start policy
     * admitted WATCH, and by resumeWatchSession.
     */
    fun enterWatchSession() {
        loadWatchAccounts()
        restoreWatchSelection()
        if (_watching.value == null) {
            val first = _watchAccounts.value.firstOrNull() ?: return
            // selectWatchAccount runs the account-switch
            // refresh (applyAccountSwitch) for the selection.
            selectWatchAccount(first.id)
        } else {
            // The restored selection: afterUnlock's read-only
            // startup for the address it restored.
            loadHiddenHomeRows()
            refreshPendingCount()
            observeTxNotes()
            restartBalanceObserver()
            viewModelScope.launch {
                refreshAll()
                try {
                    loadAddressBook()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    noteDatabaseFailure(e)
                }
            }
        }
        loadSearchRecents()
        _gate.value = Gate.WATCH
    }

    /**
     * GP-C (§3.2): the doorway's way back in — Welcome's watch
     * stage offers the already-watched accounts when a session
     * was exited (lockNow / the Accounts route). A no-op from
     * any other gate, and for an unknown id.
     */
    fun resumeWatchSession(id: String) {
        if (_gate.value != Gate.NEEDS_WALLET) return
        loadWatchAccounts()
        selectWatchAccount(id)
        if (_watching.value?.id == id) _gate.value = Gate.WATCH
    }

    /**
     * GP-C (§3.2): leave the watch-only session for the
     * doorway — create/import live there. The watch list and
     * its selection stay in prefs; the cold-start policy
     * re-admits the session on a later launch.
     */
    fun exitWatchSession() {
        if (_gate.value != Gate.WATCH) return
        _gate.value = Gate.NEEDS_WALLET
    }

    /** The signer for the currently selected account (B21 threading). */
    fun currentSigner(): com.bawa.wallet.send.WalletCoreSigner {
        // G31: the funnel refuses outright in watch mode —
        // there is no signer for an address-only account.
        requireSignable("sign")
        return com.bawa.wallet.send.WalletCoreSigner(secrets().seedMaterial(), _accountIndex.value)
    }

    // ---------- combined net worth (G28) ----------

    /**
     * The Accounts sheet's all-accounts figure, computed by
     * [NetWorthPolicy] from the Room balance rows of every
     * account and the Room price cache — the same rows and the
     * same price map shape the current account's hero total is
     * computed from, so the breakdown's current-account row and
     * the hero can only differ by the sheet being older, never
     * by a second pricing path. Null until first computed (the
     * Accounts screen asks on entry).
     */
    private val _netWorth = MutableStateFlow<NetWorthPolicy.Combined?>(null)
    val netWorth: StateFlow<NetWorthPolicy.Combined?> = _netWorth.asStateFlow()

    fun loadNetWorth() {
        viewModelScope.launch {
            val accounts = _accounts.value
            if (accounts.isEmpty()) {
                _netWorth.value = null
                return@launch
            }
            // QA-008: the fold inputs are snapshotted together,
            // before the first suspension. The non-EVM entries
            // belong to ONE account (the one on screen when
            // they were read); reading _accountIndex and
            // _nonEvm at combine time — after the Room reads —
            // let a switch that landed mid-computation paint
            // the outgoing account's BTC/SOL figure onto the
            // incoming account's row (the register's $0.06
            // that moved accounts). The publish guard below
            // completes the discipline (the U10 pattern): a
            // result computed for an account no longer on
            // screen is dropped, never published.
            val snapshotAddress = _address.value
            val snapshotIndex = _accountIndex.value
            val snapshotNonEvm = _nonEvm.value
            val prices = mutableMapOf<Pair<Long, String>, BigDecimal>()
            for (chain in Chain.ALL) {
                runCatching { app.priceService.cachedPrices(chain) }
                    .getOrDefault(emptyMap())
                    .forEach { (key, price) -> prices.putIfAbsent(key, price) }
            }
            // The hero's own map construction (updatePricesAndTotal):
            // contract prices plus natives remapped onto their
            // wrapped contracts, fed to the same totalUsd.
            val priceMap = prices.filterKeys { it.second != PriceService.NATIVE_KEY } +
                nativePriceMap(prices)
            val worths = accounts.map { account ->
                // FINAL-TOUR-1 defect 7: balance rows are stored
                // under the LOWERCASE address (BalanceService
                // lowercases on write and on its own reads);
                // account.address is checksummed, so querying
                // it verbatim matched nothing and Total assets
                // sat at "0 of N accounts included" forever.
                val rows = runCatching {
                    app.db.balanceDao().forAccount(account.address.lowercase())
                }
                    .getOrDefault(emptyList())
                NetWorthPolicy.valueAccount(
                    index = account.index,
                    address = account.address,
                    holdings = rows.map {
                        NetWorthPolicy.Holding(
                            chainId = it.chainId,
                            contract = it.tokenContract.ifEmpty { null },
                            rawBalance = BigInteger(it.balanceRaw),
                            decimals = it.decimals,
                        )
                    },
                    prices = priceMap,
                )
            }
            val nonEvmUsd = snapshotNonEvm.fold(BigDecimal.ZERO) { acc, e ->
                acc + (e.usdValue ?: BigDecimal.ZERO)
            }
            // QA-008: each account's last-known total — its
            // newest portfolio snapshot (the P&L machinery's
            // per-account record). Rows with no live figure
            // surface it as last-known instead of claiming
            // nothing was ever loaded.
            val lastKnown = accounts.associate { account ->
                val snapshots = runCatching {
                    app.db.portfolioSnapshotDao().forAccount(account.address)
                }.getOrDefault(emptyList())
                account.index to snapshots.maxByOrNull { it.timestampMillis }
                    ?.totalUsd?.toBigDecimalOrNull()
            }.mapNotNull { (index, total) ->
                // SA-06: drop nulls without force-unwrap.
                total?.let { index to it }
            }.toMap()
            // QA-008 publish guard: the account on screen moved
            // while this computed — drop the result; the
            // switch's own reload recomputes for the new
            // account.
            if (_address.value != snapshotAddress) return@launch
            _netWorth.value = NetWorthPolicy.combine(
                accounts = accounts,
                worths = worths,
                currentIndex = snapshotIndex,
                currentNonEvmUsd = nonEvmUsd,
                // AUD-021: while watching, the account on screen
                // is not one of the derived accounts combined
                // here — the result records the exclusion so
                // the sheet states it instead of silently
                // omitting the watched account.
                watchExcluded = _watching.value != null,
                // FIX-ALL BH-202: every account's own cached
                // leg folds in; current leg counts as known
                // only once it has actually landed.
                nonEvmByIndex = nonEvmByAccount.mapValues { (_, entries) ->
                    entries.fold(BigDecimal.ZERO) { acc, e ->
                        acc + (e.usdValue ?: BigDecimal.ZERO)
                    }
                },
                currentNonEvmKnown = snapshotNonEvm.isNotEmpty(),
                lastKnownByIndex = lastKnown,
            )
        }
    }

    // ---------- custom networks (B25) ----------

    private val _customChains = MutableStateFlow(Chain.customs)
    val customChains: StateFlow<List<Chain>> = _customChains.asStateFlow()

    private val _customNetMessage = MutableStateFlow<String?>(null)
    val customNetMessage: StateFlow<String?> = _customNetMessage.asStateFlow()

    /** BH-704: editing the add-network form clears its stale result line. */
    fun clearCustomNetMessage() { _customNetMessage.value = null }

    // ---------- hide balances (S1) ----------
    // Privacy convenience, not a security control: the toggle only
    // changes what the UI renders. Read from prefs at construction so
    // the choice survives restarts.

    private val _hideBalances =
        MutableStateFlow(app.prefs.safeGetBoolean(BalancePrivacy.PREF_KEY, false))
    val hideBalances: StateFlow<Boolean> = _hideBalances.asStateFlow()

    fun setHideBalances(hidden: Boolean) {
        app.prefs.edit().putBoolean(BalancePrivacy.PREF_KEY, hidden).apply()
        _hideBalances.value = hidden
    }

    // ---------- mini features (C2) ----------
    // Additional features > Mini features: Send to many, News,
    // Positions, NFTs. Display/entry gating only, all default
    // ON (absent pref = shipped behaviour). App-level, not
    // per-account; survives lock/restart/account switch.

    private val _miniFeatures = MutableStateFlow(
        MiniFeatures(
            sendToMany = app.prefs.safeGetBoolean(
                MiniFeaturesPolicy.KEY_SEND_TO_MANY,
                MiniFeaturesPolicy.DEFAULTS.sendToMany,
            ),
            news = app.prefs.safeGetBoolean(
                MiniFeaturesPolicy.KEY_NEWS,
                MiniFeaturesPolicy.DEFAULTS.news,
            ),
            positions = app.prefs.safeGetBoolean(
                MiniFeaturesPolicy.KEY_POSITIONS,
                MiniFeaturesPolicy.DEFAULTS.positions,
            ),
            nfts = app.prefs.safeGetBoolean(
                MiniFeaturesPolicy.KEY_NFTS,
                MiniFeaturesPolicy.DEFAULTS.nfts,
            ),
        ),
    )
    val miniFeatures: StateFlow<MiniFeatures> = _miniFeatures.asStateFlow()

    fun setMiniSendToMany(enabled: Boolean) {
        app.prefs.edit()
            .putBoolean(MiniFeaturesPolicy.KEY_SEND_TO_MANY, enabled).apply()
        _miniFeatures.value = _miniFeatures.value.copy(sendToMany = enabled)
    }

    fun setMiniNews(enabled: Boolean) {
        app.prefs.edit()
            .putBoolean(MiniFeaturesPolicy.KEY_NEWS, enabled).apply()
        _miniFeatures.value = _miniFeatures.value.copy(news = enabled)
    }

    fun setMiniPositions(enabled: Boolean) {
        app.prefs.edit()
            .putBoolean(MiniFeaturesPolicy.KEY_POSITIONS, enabled).apply()
        _miniFeatures.value = _miniFeatures.value.copy(positions = enabled)
    }

    fun setMiniNfts(enabled: Boolean) {
        app.prefs.edit()
            .putBoolean(MiniFeaturesPolicy.KEY_NFTS, enabled).apply()
        _miniFeatures.value = _miniFeatures.value.copy(nfts = enabled)
    }

    // ---------- appearance (VU4) ----------
    // Display-only: the user's System / Light / Dark choice,
    // read from prefs at construction (same pattern as S1) so
    // it survives restarts; AppRoot resolves it against the
    // system setting and hands the theme the effective flag.

    private val _appearanceMode = MutableStateFlow(
        Appearance.fromStored(app.prefs.safeGetString(Appearance.PREF_KEY, null)),
    )
    val appearanceMode: StateFlow<AppearanceMode> = _appearanceMode.asStateFlow()

    fun setAppearanceMode(mode: AppearanceMode) {
        app.prefs.edit().putString(Appearance.PREF_KEY, Appearance.storedValue(mode)).apply()
        _appearanceMode.value = mode
    }

    // ---------- feedback (R4, gap #8) ----------
    // Success sound (default ON, shipped behaviour) and the
    // in-app reduce-motion choice. Display/feedback only;
    // FeedbackPolicy carries the defaults and the scale rule.

    private val _successSound = MutableStateFlow(
        app.prefs.safeGetBoolean(FeedbackPolicy.SOUND_PREF_KEY, FeedbackPolicy.SOUND_DEFAULT),
    )
    val successSound: StateFlow<Boolean> = _successSound.asStateFlow()

    fun setSuccessSound(enabled: Boolean) {
        app.prefs.edit().putBoolean(FeedbackPolicy.SOUND_PREF_KEY, enabled).apply()
        _successSound.value = enabled
    }

    private val _reduceMotion = MutableStateFlow(
        app.prefs.safeGetBoolean(
            FeedbackPolicy.REDUCE_MOTION_PREF_KEY, FeedbackPolicy.REDUCE_MOTION_DEFAULT,
        ),
    )
    val reduceMotion: StateFlow<Boolean> = _reduceMotion.asStateFlow()

    fun setReduceMotion(enabled: Boolean) {
        app.prefs.edit().putBoolean(FeedbackPolicy.REDUCE_MOTION_PREF_KEY, enabled).apply()
        _reduceMotion.value = enabled
    }

    // ---------- fiat currency (S2) ----------
    // Display-only: every amount in the app is computed in USD and
    // converted at render time. fiatCurrency is the user's
    // selection (what Settings shows); fiatDisplay is what screens
    // render with — the selection resolved through FiatMoney's
    // fallback (no known rate -> plain USD, never a guessed
    // conversion). Rates are cached in prefs; fetches happen in
    // the background and never block a render.

    private val _fiatCurrency = MutableStateFlow(
        FiatCurrency.fromCode(app.prefs.safeGetString(FiatMoney.PREF_KEY, null)),
    )
    val fiatCurrency: StateFlow<FiatCurrency> = _fiatCurrency.asStateFlow()

    private val _fiatDisplay = MutableStateFlow(cachedFiatDisplay())
    val fiatDisplay: StateFlow<FiatDisplay> = _fiatDisplay.asStateFlow()

    init {
        // Warm the FX cache when it is missing or stale. The
        // display flow above already holds the cached/USD answer,
        // so nothing waits on this.
        if (FiatMoney.isStale(
                app.prefs.safeGetLong(FiatMoney.RATES_AT_KEY, 0),
                System.currentTimeMillis(),
            )
        ) {
            refreshFxRates()
        }
    }

    private fun cachedRate(currency: FiatCurrency): BigDecimal? =
        app.prefs.safeGetString(FiatMoney.rateKey(currency), null)
            ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
            ?.takeIf { it.signum() > 0 }

    private fun cachedFiatDisplay(): FiatDisplay =
        FiatMoney.displayFor(_fiatCurrency.value, cachedRate(_fiatCurrency.value))

    fun setFiatCurrency(currency: FiatCurrency) {
        app.prefs.edit().putString(FiatMoney.PREF_KEY, currency.code).apply()
        _fiatCurrency.value = currency
        _fiatDisplay.value = cachedFiatDisplay()
        refreshFxRates()
    }

    /** Background refresh: on success the rates are cached and the
     *  display flow re-resolves; on any failure nothing changes
     *  (the cached rate, or USD, keeps showing). */
    fun refreshFxRates() {
        viewModelScope.launch {
            val rates = runCatching { app.fxRateService.fetchRates() }.getOrNull()
            if (rates.isNullOrEmpty()) return@launch
            val edit = app.prefs.edit()
            rates.forEach { (currency, rate) ->
                if (currency != FiatCurrency.USD) {
                    edit.putString(FiatMoney.rateKey(currency), rate.toPlainString())
                }
            }
            edit.putLong(FiatMoney.RATES_AT_KEY, System.currentTimeMillis()).apply()
            _fiatDisplay.value = cachedFiatDisplay()
        }
    }

    fun addCustomNetwork(name: String, chainIdText: String, rpcUrl: String, explorerUrl: String, symbol: String) {
        val result = com.bawa.wallet.chains.CustomChainRules.validate(
            name = name, chainIdText = chainIdText, rpcUrl = rpcUrl,
            explorerUrl = explorerUrl, symbol = symbol,
            existingIds = Chain.ALL.map { it.chainId }.toSet(),
            allowCleartextLocal = (app.applicationInfo.flags and
                android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0,
        )
        when (result) {
            is com.bawa.wallet.chains.CustomChainRules.Result.Error ->
                _customNetMessage.value = result.message
            is com.bawa.wallet.chains.CustomChainRules.Result.Ok -> {
                val chain = result.data.toChain()
                _customNetMessage.value = "Checking ${chain.name}…"
                viewModelScope.launch {
                    // The endpoint must answer and report the chain
                    // ID the user entered (RpcClient enforces the
                    // match) before the network is saved.
                    val verified = runCatching {
                        com.bawa.wallet.chains.RpcClient(chain).chainId()
                    }.getOrNull() == chain.chainId
                    if (!verified) {
                        _customNetMessage.value =
                            "That RPC didn't answer with chain ID ${chain.chainId}. Check the URL and try again."
                        return@launch
                    }
                    val updated = Chain.customs + chain
                    Chain.installCustoms(updated)
                    com.bawa.wallet.chains.CustomChains.save(app.prefs, updated)
                    _customChains.value = Chain.customs
                    _customNetMessage.value = "${chain.name} added."
                    refreshAll()
                }
            }
        }
    }

    fun removeCustomNetwork(chainId: Long) {
        val updated = Chain.customs.filterNot { it.chainId == chainId }
        Chain.installCustoms(updated)
        com.bawa.wallet.chains.CustomChains.save(app.prefs, updated)
        _customChains.value = Chain.customs
        _customNetMessage.value = "Network removed."
        refreshAll()
    }

    // IMPORTEDB8 (A5 + WB #16): per-chain RPC overrides for the
    // built-in networks, written from Settings → Networks
    // and from the onboarding Advanced step through this one
    // path. The endpoint must answer eth_chainId with the
    // chain's own id before anything is stored (the B25
    // rule); a refusal stores nothing.
    // C3 NEW-A: explorer page open inside the wallet
    // (view-only). Null = closed.
    private val _explorerUrl = MutableStateFlow<String?>(null)
    val explorerUrl: StateFlow<String?> = _explorerUrl.asStateFlow()
    fun openExplorer(url: String) {
        if (url.startsWith("https://")) _explorerUrl.value = url
    }
    fun closeExplorer() { _explorerUrl.value = null }

    // C3 item 8: recently opened networks (display only,
    // max 3) — pinned at the top of Settings → Networks.
    private val _recentNetworkIds = MutableStateFlow(
        NetworkListPolicy.parseRecent(
            runCatching {
                app.prefs.getString("recent_network_ids", null)
            }.getOrNull(),
        ),
    )
    val recentNetworkIds: StateFlow<List<Long>> =
        _recentNetworkIds.asStateFlow()

    fun noteRecentNetwork(chainId: Long) {
        val next = NetworkListPolicy.recentAfter(
            _recentNetworkIds.value, chainId,
        )
        _recentNetworkIds.value = next
        app.prefs.edit()
            .putString("recent_network_ids", next.joinToString(","))
            .apply()
    }

    private val _rpcOverrides = MutableStateFlow(
        com.bawa.wallet.chains.RpcOverrides.all(),
    )
    val rpcOverrides: StateFlow<Map<Long, String>> = _rpcOverrides.asStateFlow()
    private val _rpcOverrideMessage = MutableStateFlow<String?>(null)
    val rpcOverrideMessage: StateFlow<String?> = _rpcOverrideMessage.asStateFlow()

    /** BH-704: editing an RPC field clears its stale result line. */
    fun clearRpcOverrideMessage() { _rpcOverrideMessage.value = null }

    fun setRpcOverride(chain: Chain, url: String) {
        val trimmed = url.trim()
        val refusal = com.bawa.wallet.chains.RpcOverrides.validate(
            trimmed,
            allowCleartextLocal = (app.applicationInfo.flags and
                android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0,
        )
        if (refusal != null) {
            _rpcOverrideMessage.value = refusal
            return
        }
        _rpcOverrideMessage.value = "Checking ${chain.name}…"
        viewModelScope.launch {
            // Probe through a chain copy carrying only the
            // candidate endpoint: RpcClient.chainId() verifies
            // the reported id against the chain's own.
            val probe = chain.copy(rpcUrls = listOf(trimmed))
            val verified = runCatching {
                com.bawa.wallet.chains.RpcClient(probe, ignoreOverrides = true).chainId()
            }.getOrNull() == chain.chainId
            if (!verified) {
                _rpcOverrideMessage.value =
                    "That RPC didn't answer with chain ID ${chain.chainId}. Check the URL and try again."
                return@launch
            }
            com.bawa.wallet.chains.RpcOverrides.save(app.prefs, chain.chainId, trimmed)
            val updated = com.bawa.wallet.chains.RpcOverrides.all() +
                (chain.chainId to trimmed)
            com.bawa.wallet.chains.RpcOverrides.install(updated)
            _rpcOverrides.value = updated
            _rpcOverrideMessage.value = "${chain.name} now uses your endpoint first."
            refreshAll()
        }
    }

    /** RECHECK F3 (RSRCH-021): the override set as an export document. */
    fun exportRpcOverrides(): String =
        com.bawa.wallet.chains.RpcOverrides.exportJson(
            com.bawa.wallet.chains.RpcOverrides.all(),
        )

    /**
     * RECHECK F3 (RSRCH-021): imports an overrides document.
     * Every endpoint is chain-id-verified (the setRpcOverride
     * probe) before it is stored; unverified entries are
     * named and skipped, never stored on trust.
     */
    fun importRpcOverrides(text: String) {
        val allowLocal = (app.applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        when (
            val parsed = com.bawa.wallet.chains.RpcOverrides
                .parseImport(text, allowLocal)
        ) {
            is com.bawa.wallet.chains.RpcOverrides.ImportParse.Fail ->
                _rpcOverrideMessage.value = parsed.reason
            is com.bawa.wallet.chains.RpcOverrides.ImportParse.Ok -> {
                if (parsed.overrides.isEmpty()) {
                    _rpcOverrideMessage.value = "That file holds no endpoints."
                    return
                }
                _rpcOverrideMessage.value = "Checking imported endpoints…"
                viewModelScope.launch {
                    val accepted = mutableMapOf<Long, String>()
                    val refused = mutableListOf<String>()
                    for ((chainId, url) in parsed.overrides) {
                        val chain = Chain.BUILT_INS.first { it.chainId == chainId }
                        val probe = chain.copy(rpcUrls = listOf(url))
                        val verified = runCatching {
                            com.bawa.wallet.chains.RpcClient(
                                probe, ignoreOverrides = true,
                            ).chainId()
                        }.getOrNull() == chainId
                        if (verified) accepted[chainId] = url else refused += chain.name
                    }
                    if (accepted.isNotEmpty()) {
                        accepted.forEach { (chainId, url) ->
                            com.bawa.wallet.chains.RpcOverrides.save(app.prefs, chainId, url)
                        }
                        val updated = com.bawa.wallet.chains.RpcOverrides.all() + accepted
                        com.bawa.wallet.chains.RpcOverrides.install(updated)
                        _rpcOverrides.value = updated
                        refreshAll()
                    }
                    _rpcOverrideMessage.value = buildString {
                        append("Imported ${accepted.size} endpoint")
                        append(if (accepted.size == 1) "." else "s.")
                        if (refused.isNotEmpty()) {
                            append(" Refused (wrong chain ID or unreachable): ")
                            append(refused.joinToString(", "))
                            append(".")
                        }
                    }
                }
            }
        }
    }

    fun clearRpcOverride(chain: Chain) {
        com.bawa.wallet.chains.RpcOverrides.clear(app.prefs, chain.chainId)
        val updated = com.bawa.wallet.chains.RpcOverrides.all() - chain.chainId
        com.bawa.wallet.chains.RpcOverrides.install(updated)
        _rpcOverrides.value = updated
        _rpcOverrideMessage.value = "${chain.name} is back on the bundled endpoints."
        refreshAll()
    }

    private fun startAutoLock(v: Vault) {
        autoLock?.stop()
        _lockWarningDeadline.value = null
        // getInt's default applies only when the key is absent, so a
        // stored 0 ("Immediately", S5) round-trips as 0 — never as 2.
        val timeoutMinutes = app.prefs.safeGetInt(AutoLock.PREF_KEY_MINUTES, AutoLock.DEFAULT_MINUTES)
        autoLock = AutoLock(
            v, viewModelScope, AutoLock.timeoutMillisForMinutes(timeoutMinutes),
            // BH-004: warn before the timed lock destroys the
            // screen the user is on; any tap re-arms (and
            // onUserActivity clears this) before it can fire.
            onWarning = { lead ->
                _lockWarningDeadline.value = System.currentTimeMillis() + lead
            },
            // BH-301: flip the gate in the same frame the vault
            // locks — no polling window with the unlocked UI
            // rendered over a locked vault.
            onLocked = {
                _lockWarningDeadline.value = null
                // BH-210: an auto-lock never auto-reopens,
                // even with password-unlock OFF.
                autoOpenAttempted = true
                if (_gate.value == Gate.UNLOCKED) _gate.value = Gate.LOCKED
            },
        ).also { it.onActivity() }
        lockWatchJob?.cancel()
        // Backstop only: catches a vault lock that bypassed
        // AutoLock/lockNow. The normal paths flip synchronously.
        lockWatchJob = viewModelScope.launch {
            while (true) {
                delay(500)
                if (!v.isUnlocked && _gate.value == Gate.UNLOCKED) {
                    _lockWarningDeadline.value = null
                    _gate.value = Gate.LOCKED
                    break
                }
            }
        }
    }

    fun onUserActivity() {
        if (_gate.value == Gate.UNLOCKED) {
            _lockWarningDeadline.value = null
            autoLock?.onActivity()
        }
    }

    /**
     * BH-201: a Settings auto-lock change applies to the
     * running timer NOW — "Immediately" locks on the next
     * backgrounding and a new timed value counts from this
     * moment. (The pref write stays at the Settings call site.)
     */
    fun applyAutoLockMinutes(minutes: Int) {
        _lockWarningDeadline.value = null
        autoLock?.reconfigure(AutoLock.timeoutMillisForMinutes(minutes))
    }

    /**
     * BH-301/BH-118: foreground return (MainActivity.onResume).
     * If the inactivity deadline passed while the process was
     * frozen, lock synchronously before the resumed frame; if
     * the vault is already locked under an unlocked gate, flip
     * the gate now. Never unlocks anything.
     */
    fun onAppResumed() {
        if (_gate.value != Gate.UNLOCKED) return
        val lockedByDeadline = autoLock?.checkDeadlineOnResume() == true
        if (!lockedByDeadline && vault?.isUnlocked == false) {
            _lockWarningDeadline.value = null
            _gate.value = Gate.LOCKED
        }
    }

    /**
     * S5: the app left the foreground (MainActivity.onStop). Only
     * the "Immediately" auto-lock option acts on this signal —
     * timed options keep their inactivity countdown. The lock is
     * the same vault.lock() the countdown performs; the watcher in
     * startAutoLock flips the gate to the unlock screen.
     */
    fun onAppBackgrounded() {
        if (_gate.value == Gate.UNLOCKED) autoLock?.onBackgrounded()
    }

    fun lockNow() {
        // RECHECK F3 (CORE-021): prepared-stake seeds are key
        // material held outside the vault — a lock wipes them
        // with the data key, so nothing signable survives it.
        pendingStake?.let { it.stakeSeed.fill(0); it.ownerSeed.fill(0) }
        pendingStake = null
        _lockWarningDeadline.value = null
        // BH-210: "Lock wallet now" with password-unlock OFF
        // used to bounce straight back Home via the cold-start
        // auto-open. A manual lock always waits for the tap.
        autoOpenAttempted = true
        vault?.lock()
        // RETEST10H SA-06: browser storage cleared on lock.
        com.bawa.wallet.ui.screens.clearInAppBrowserStorage()
        // GP-C (§3.2): locking a watch session exits to the
        // doorway — there is no vault for an unlock screen to
        // unlock. WatchSessionPolicy decides; with a vault
        // this is Gate.LOCKED, exactly as before.
        _gate.value = WatchSessionPolicy.gateAfterLock(_gate.value, app.vaultExists())
    }

    /** Reads the decrypted secrets (call only while unlocked). */
    fun secrets(): WalletSecrets {
        val v = vault ?: throw IllegalStateException("wallet locked")
        return v.withPayload { WalletSecrets.fromPayload(it) }
    }

    fun updateSecrets(transform: (WalletSecrets) -> WalletSecrets) {
        val v = vault ?: return
        val current = v.withPayload { WalletSecrets.fromPayload(it) }
        v.storePayload(transform(current).toPayload())
    }

    /**
     * Q1: the deferred backup is complete — the Settings
     * completion flow's quiz passed. The vault record is
     * rewritten through the same payload path as every
     * secrets update, and the flow is re-read from the
     * stored payload (not merely assumed), so the posture
     * line and the reminder both collapse on the record's
     * own evidence.
     */
    fun markBackupVerified() {
        updateSecrets {
            it.copy(
                backupState = com.bawa.wallet.vault.WalletBackupState.VERIFIED,
                // BUGFIX B4b (DSGN-295/RSRCH-052): every quiz
                // pass — completion or drill — re-stamps.
                backupVerifiedAtMs = System.currentTimeMillis(),
            )
        }
        _backupState.value = runCatching { secrets().backupState }.getOrNull()
        _backupVerifiedAtMs.value =
            runCatching { secrets().backupVerifiedAtMs }.getOrNull() ?: 0L
    }

    fun changePassword(newPassword: CharArray) {
        // RETEST10H SA-03: with password-unlock OFF, the
        // wrapped copy must follow the change — otherwise
        // "Open wallet" unwraps the OLD password forever
        // and stale credential material stays in prefs.
        // Vault.changePassword takes ownership and wipes
        // its array, so keep a copy for the re-wrap.
        val copy = newPassword.copyOf()
        try {
            vault?.changePassword(newPassword)
            if (!_passwordUnlockRequired.value) {
                wrapPasswordForOpen(copy)
            }
        } finally {
            copy.fill('\u0000')
        }
    }

    /** Store [password] wrapped by the device key (password-off
     *  open). B7-02: commit() — apply() could lose the wrap (or,
     *  on the removal leg below, resurrect it) across process
     *  death. Returns the commit result so the switch can
     *  refuse to claim a state the disk does not hold. */
    private fun wrapPasswordForOpen(password: CharArray): Boolean {
        val key = passwordWrapKey()
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
        val ct = cipher.doFinal(String(password).toByteArray(Charsets.UTF_8))
        val b64 = android.util.Base64.NO_WRAP
        return app.prefs.edit()
            .putString(PASSWORD_WRAP_IV, android.util.Base64.encodeToString(cipher.iv, b64))
            .putString(PASSWORD_WRAP_CT, android.util.Base64.encodeToString(ct, b64))
            .putBoolean(PASSWORD_UNLOCK_PREF, false).commit()
    }

    /** B16: password check that does not disturb the unlocked session. */
    fun verifyPassword(password: CharArray): Boolean {
        val loaded = loadedVault()
        if (loaded == null) {
            password.fill('\u0000')
            return false
        }
        return runCatching { loaded.verifyPassword(password) }
            .getOrElse {
                password.fill('\u0000')
                false
            }
    }

    // ---------- RC2: forgot-password recovery + password switch ----------
    //
    // Forgot password: there is no reset and no backdoor. The
    // recovery screen explains that and offers import with the
    // recovery phrase; confirming sets [recoveryReplacePending]
    // and routes to onboarding. The old vault is deleted only
    // inside createWallet, when the new wallet is created.
    var recoveryReplacePending: Boolean = false
        private set

    fun beginRecoveryImport() {
        recoveryReplacePending = true
        _gate.value = Gate.NEEDS_WALLET
    }

    fun cancelRecoveryImport() {
        recoveryReplacePending = false
        if (app.vaultExists()) _gate.value = Gate.LOCKED
    }

    // Password on/off (More): the vault password always exists
    // and the vault stays encrypted at rest. Turning the switch
    // OFF (current password required) stores the password
    // wrapped by a device-bound Keystore key so opening the app
    // needs no password — anyone holding the unlocked phone can
    // open the wallet, which the warning states plainly.
    // Turning it back ON deletes the wrapped copy. Sensitive
    // step-up checks are unchanged.
    private val _passwordUnlockRequired = MutableStateFlow(
        app.prefs.safeGetBoolean(PASSWORD_UNLOCK_PREF, true),
    )
    val passwordUnlockRequired: StateFlow<Boolean> =
        _passwordUnlockRequired.asStateFlow()

    fun setPasswordUnlockRequired(required: Boolean, password: CharArray): Boolean {
        val ok = verifyPassword(password.copyOf())
        if (!ok) {
            password.fill('\u0000')
            return false
        }
        return try {
            // B7-02: commit() both legs, and only flip the
            // in-memory state when the disk holds it — an
            // apply() lost to process death could resurrect
            // the wrapped password after the user turned
            // password-unlock back ON.
            val persisted = if (required) {
                app.prefs.edit()
                    .remove(PASSWORD_WRAP_IV).remove(PASSWORD_WRAP_CT)
                    .putBoolean(PASSWORD_UNLOCK_PREF, true).commit()
            } else {
                wrapPasswordForOpen(password)
            }
            if (!persisted) return false
            _passwordUnlockRequired.value = required
            true
        } catch (e: Exception) {
            false
        } finally {
            password.fill('\u0000')
        }
    }

    private fun passwordWrapKey(): java.security.Key {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(PASSWORD_WRAP_ALIAS, null) as? java.security.Key)?.let { return it }
        val gen = javax.crypto.KeyGenerator.getInstance(
            android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore",
        )
        gen.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                PASSWORD_WRAP_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(
                    android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE,
                )
                .build(),
        )
        return gen.generateKey()
    }

    // NFT-TOUR D7: consume-once cold-start auto-open (see
    // WatchSessionPolicy.autoOpenNoPassword). Process-scoped:
    // a manual/auto lock later in this process never re-arms it.
    private var autoOpenAttempted = false

    fun consumeAutoOpenNoPassword(): Boolean {
        val ok = WatchSessionPolicy.autoOpenNoPassword(
            gate = _gate.value,
            passwordRequired = _passwordUnlockRequired.value,
            alreadyAttempted = autoOpenAttempted,
        )
        if (ok) autoOpenAttempted = true
        return ok
    }

    /** Password-off open: unwrap and unlock. False = fall back to password. */
    fun unlockWithWrappedPasswordAsync(onResult: (Boolean) -> Unit) {
        if (_passwordUnlockRequired.value) {
            onResult(false)
            return
        }
        val iv = app.prefs.safeGetString(PASSWORD_WRAP_IV, null)
        val ct = app.prefs.safeGetString(PASSWORD_WRAP_CT, null)
        if (iv == null || ct == null) {
            onResult(false)
            return
        }
        val password = try {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE, passwordWrapKey(),
                javax.crypto.spec.GCMParameterSpec(
                    128, android.util.Base64.decode(iv, android.util.Base64.NO_WRAP),
                ),
            )
            String(
                cipher.doFinal(android.util.Base64.decode(ct, android.util.Base64.NO_WRAP)),
                Charsets.UTF_8,
            ).toCharArray()
        } catch (e: Exception) {
            onResult(false)
            return
        }
        unlockWithPasswordAsync(password, onResult)
    }

    /** B16: the recovery phrase, read from the decrypted vault payload. */
    fun recoveryPhrase(): String = secrets().mnemonic

    /**
     * BUGFIX B2: whether this wallet also uses an extra word.
     * Surfaces that show the phrase warn that the words alone
     * open a different wallet. The word itself is never
     * handed out by the ViewModel.
     */
    fun hasExtraWord(): Boolean =
        runCatching { secrets().passphrase.isNotEmpty() }.getOrDefault(false)

    /**
     * RECHECK F3 (RSRCH-053): the encrypted backup file text
     * for the current wallet. The Settings funnel verifies the
     * wallet password first; [backupPassword] is the file's
     * own password and is wiped here on every path.
     */
    fun exportEncryptedBackup(backupPassword: CharArray): String {
        try {
            return com.bawa.wallet.vault.EncryptedBackup.export(
                secrets(), backupPassword,
            )
        } finally {
            com.bawa.wallet.vault.VaultCrypto.wipe(backupPassword)
        }
    }

    /**
     * RECHECK F3: decrypts a backup file and validates the
     * phrase it holds, returning the secrets and the first
     * account address for the replace preview. Imports
     * nothing — [applyImportedBackup] is the separate,
     * confirmed step.
     */
    fun previewEncryptedBackup(
        text: String,
        backupPassword: CharArray,
    ): Result<Pair<com.bawa.wallet.vault.WalletSecrets, String>> {
        try {
            return when (
                val result = com.bawa.wallet.vault.EncryptedBackup
                    .import(text, backupPassword)
            ) {
                is com.bawa.wallet.vault.EncryptedBackup.ImportResult.Fail ->
                    Result.failure(IllegalStateException(result.reason))
                is com.bawa.wallet.vault.EncryptedBackup.ImportResult.Ok -> {
                    val mnemonic = result.secrets.mnemonic
                    if (!runCatching { KeyEngine.isValidMnemonic(mnemonic) }
                            .getOrDefault(false)
                    ) {
                        Result.failure(
                            IllegalStateException(
                                "The backup holds an invalid recovery phrase.",
                            ),
                        )
                    } else {
                        Result.success(
                            result.secrets to KeyEngine.evmAddress(result.secrets.seedMaterial(), 0),
                        )
                    }
                }
            }
        } finally {
            com.bawa.wallet.vault.VaultCrypto.wipe(backupPassword)
        }
    }

    /**
     * RECHECK F3: replaces the vault payload with an imported
     * backup's secrets and locks. The wallet password is
     * unchanged (it wraps the data key, not the payload); the
     * next unlock derives the imported wallet's accounts. The
     * Settings funnel verifies the wallet password and shows
     * the preview before this is reachable.
     */
    fun applyImportedBackup(secrets: com.bawa.wallet.vault.WalletSecrets) {
        val v = vault ?: throw IllegalStateException("wallet locked")
        val payload = secrets.copy(
            origin = com.bawa.wallet.vault.WalletOrigin.IMPORTED,
            backupState = null,
        ).toPayload()
        try {
            v.storePayload(payload)
        } finally {
            com.bawa.wallet.vault.VaultCrypto.wipe(payload)
        }
        lockNow()
    }

    // ---------- custom tokens (B16 Add Token screen over the B08 layer) ----------

    suspend fun previewCustomToken(chain: Chain, contract: String, screen: Boolean = true) =
        app.tokenRepository.previewCustomToken(chain, contract, screen)

    suspend fun saveCustomToken(info: TokenInfo) {
        app.tokenRepository.saveCustomToken(info)
        refreshAll()
    }

    /** DEEP-FIX (DL-020): is this contract one of the user's
     *  own added tokens on this chain? (The bundled registry
     *  never counts — bundled tokens cannot be removed.) */
    suspend fun customTokens() = app.tokenRepository.customTokens()

    suspend fun isCustomToken(chainId: Long, contract: String): Boolean =
        app.tokenRepository.isCustomToken(chainId, contract)

    /** DEEP-FIX (DL-020): the token page's remove action —
     *  the repository removal (with its AUD-023 balance-row
     *  cleanup), a portfolio refresh, then the caller's
     *  navigation away from the removed token's page. */
    fun removeCustomToken(asset: AssetRow, onRemoved: () -> Unit) {
        val contract = asset.contract ?: return
        viewModelScope.launch {
            app.tokenRepository.removeCustomToken(asset.chain.chainId, contract)
            refreshAll()
            onRemoved()
        }
    }

    // ---------- DEEPTEST: SPL add-by-mint ----------

    /**
     * Preview a Solana mint for Add Token: validate the mint,
     * read decimals + token program from the mint account
     * itself (existing SolService RPC), identity from the
     * bundled table or Metaplex metadata, price attempted via
     * DexScreener (null = honestly unpriced). Nothing saved.
     */
    suspend fun previewSplCustomToken(
        mintRaw: String,
    ): com.bawa.wallet.nonevm.SplTokenPreview {
        val mint = mintRaw.trim()
        require(com.bawa.wallet.nonevm.SplTokens.isValidMint(mint)) {
            "That isn't a valid Solana mint address."
        }
        val account = app.solService.accountInfoParsed(mint)
            ?: throw IllegalArgumentException(
                "No token mint found at that address on Solana.",
            )
        val mintInfo = com.bawa.wallet.nonevm.SplTokens.parseMintInfo(account)
            ?: throw IllegalArgumentException(
                "That address isn't a Solana token mint. Check the mint address and try again.",
            )
        val known = com.bawa.wallet.nonevm.SplTokens.KNOWN_MINTS[mint]
        var symbol = known?.first
        var name = known?.second
        if (known == null) {
            val metadata = runCatching {
                app.solService.accountData(
                    com.bawa.wallet.nonevm.SplTokens.metadataAddress(mint),
                )?.let { com.bawa.wallet.nonevm.SplTokens.parseMetadata(it) }
            }.onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (metadata != null) {
                name = metadata.first
                symbol = metadata.second
            }
        }
        if (symbol == null || name == null) {
            // fixall Batch B BH-702 (shared-file surgical):
            // search knew this mint's name ("Cartoon Money")
            // while Fetch invented "DTCI" from the mint
            // prefix. Identity fallback: the exact-mint
            // market candidate (DexScreener/GT/CG merge by
            // mint, never by claimed symbol) before honest
            // unnamed. A failure here is not a preview
            // failure — unnamed stands.
            val market = runCatching {
                app.marketService.searchTokens(mint)
            }.onFailure { if (it is CancellationException) throw it }
                .getOrNull()
                ?.firstOrNull { it.contract == mint }
            if (market != null) {
                if (name == null) name = market.name
                if (symbol == null) symbol = market.symbol
            }
        }
        val named = symbol != null && name != null
        return com.bawa.wallet.nonevm.SplTokenPreview(
            token = com.bawa.wallet.nonevm.CustomSplToken(
                mint = mint,
                symbol = symbol ?: com.bawa.wallet.nonevm.SplTokens.UNKNOWN_SYMBOL, // BH-702: never an invented ticker
                name = name
                    ?: com.bawa.wallet.nonevm.SplTokens.unnamedLabel(mint),
                decimals = mintInfo.decimals,
                named = named,
            ),
            tokenProgram = mintInfo.tokenProgram,
            usdPrice = splDexPrice(mint),
        )
    }

    suspend fun saveSplCustomToken(
        token: com.bawa.wallet.nonevm.CustomSplToken,
    ) {
        app.tokenRepository.saveSplCustomToken(token)
        refreshAll()
    }

    suspend fun splCustomTokens() = app.tokenRepository.splCustomTokens()

    fun removeSplCustomToken(mint: String, onRemoved: () -> Unit = {}) {
        viewModelScope.launch {
            app.tokenRepository.removeSplCustomToken(mint)
            refreshAll()
            onRemoved()
        }
    }

    /** DexScreener price attempt for one mint; null = unpriced. */
    private suspend fun splDexPrice(mint: String): java.math.BigDecimal? =
        runCatching {
            val root = com.bawa.wallet.nonevm.NonEvmHttp.parse(
                com.bawa.wallet.nonevm.NonEvmHttp.getText(
                    "https://api.dexscreener.com/latest/dex/tokens/$mint",
                ),
            ).jsonObject
            com.bawa.wallet.nonevm.SplTokens.parseDexPrice(root, mint)
        }.onFailure { if (it is CancellationException) throw it }
            .getOrNull()

    // ---------- portfolio ----------

    private suspend fun observeBalances() {
        val addr = _address.value ?: return
        // B0-CRASH-HARDENING: the first Room open happens in
        // this collect. A migration/identity/corruption
        // failure used to throw inside viewModelScope and kill
        // the process seconds after unlock, every unlock. Now
        // it is the plain database-error state with Retry.
        try {
            app.balanceService.observeBalances(addr).collect { rows ->
                rebuildAssets(rows, addr)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            noteDatabaseFailure(e)
        }
    }

    private suspend fun rebuildAssets(rows: List<BalanceEntity>, owner: String) {
        // AUD-017: drop a publish whose account has moved on —
        // refreshAll's untracked coroutine and the balance
        // observer race across an account switch, and the loser
        // must not land the previous account's asset list and
        // hero total over the new account's.
        if (_address.value?.equals(owner, ignoreCase = true) != true) return
        val tracked = app.tokenRepository.trackedTokens()
        val byKey = tracked.associateBy { it.chainId to it.contract.lowercase() }
        // RETEST fix: user-added custom tokens stay visible at
        // zero balance (memecoins added before buying any).
        val customKeys = runCatching { app.tokenRepository.customTokens() }
            .getOrDefault(emptyList())
            .map { it.chainId to it.contract.lowercase() }.toSet()
        val result = rows.mapNotNull { row ->
            val chain = Chain.ALL.firstOrNull { it.chainId == row.chainId } ?: return@mapNotNull null
            // B0-CRASH-HARDENING: a corrupt stored amount skips
            // its one row (the next refresh rewrites it from
            // the chain) instead of crashing the portfolio.
            val raw = CrashHardeningPolicy.parseBalanceRaw(row.balanceRaw)
                ?: return@mapNotNull null
            if (row.tokenContract.isEmpty()) {
                AssetRow(chain, null, row.symbol, chain.name, null, raw, row.decimals, null, null)
            } else {
                val info = byKey[row.chainId to row.tokenContract.lowercase()]
                AssetRow(chain, info, row.symbol, info?.name ?: row.symbol, row.tokenContract, raw, row.decimals, null, null)
            }
        }.filter {
            CustomTokenVisibility.keepRow(
                it.rawBalance, it.contract,
                (it.chain.chainId to (it.contract?.lowercase() ?: "")) in customKeys,
            )
        }
        // DEEP-LEVEL F-01: the entry guard above is
        // check-then-act — trackedTokens() suspended since it
        // ran, so the owner is re-checked at this publish too
        // (PortfolioPublishPolicy, the NonEvmRefreshPolicy /
        // loadNetWorth publish-time pattern).
        if (!PortfolioPublishPolicy.mayPublish(owner, _address.value)) return
        // RECHECK2 RC-1: never publish unpriced rebuild rows
        // over priced ones — carry previous figures over so
        // a balance emission cannot blank prices on screen
        // (and updatePricesAndTotal's previous-merge floor
        // reads real figures, not the blanked rebuild).
        val presentKeys = result.map {
            it.chain.chainId to (it.contract?.lowercase() ?: "")
        }.toSet()
        val missingCustoms = tracked
            .filter { (it.chainId to it.contract.lowercase()) in customKeys }
            .filter { (it.chainId to it.contract.lowercase()) !in presentKeys }
            .mapNotNull { info ->
                val chain = Chain.ALL.firstOrNull { it.chainId == info.chainId }
                    ?: return@mapNotNull null
                AssetRow(
                    chain, info, info.symbol, info.name, info.contract,
                    BigInteger.ZERO, info.decimals, null, null,
                )
            }
        val carried = PricePublishPolicy.carryOver(
            result + missingCustoms, _assets.value,
        )
        _assets.value = carried
        updatePricesAndTotal(carried, owner)
    }

    private suspend fun updatePricesAndTotal(rows: List<AssetRow>, owner: String) {
        // Price resilience: this publish's generation. A
        // newer updatePricesAndTotal supersedes this one;
        // its publishes are dropped (the F-01 owner guard
        // below covers account switches, this covers
        // same-account overlap).
        val seq = ++priceRefreshSeq
        fun current(): Boolean =
            seq == priceRefreshSeq &&
                PortfolioPublishPolicy.mayPublish(owner, _address.value)
        if (rows.isEmpty()) {
            // F-01: the zero-total publish is a publish — it
            // belongs to the owner this refresh launched for.
            if (!current()) return
            _totalUsd.value = BigDecimal.ZERO
            return
        }
        val contracts = rows.mapNotNull { r -> r.contract?.let { r.chain.chainId to it } }.toSet()
        val entries = rows.map { ValuationEntry(it.chain.chainId, it.contract, it.rawBalance, it.decimals) }
        val chains = rows.map { it.chain }.distinct()
        // Figures already on screen — the merge floor a
        // failed refresh must never blank (PricePublishPolicy).
        val previous = _assets.value

        // RP2-9: cache-first paint. Seed rows and total from
        // the Room price cache — the same cache the net-worth
        // sheet reads — so a cold start shows last-known
        // prices at first composition instead of — on every
        // row until the fetch lands. The seed claims no
        // freshness of its own: the hero's freshness line is
        // fed only by refreshAll's outcome (_lastRefreshAt /
        // _lastRefreshFailed), never by this read, and the
        // fresh fetch below replaces every seeded figure.
        val cached = mutableMapOf<Pair<Long, String>, BigDecimal>()
        for (chain in chains) {
            runCatching { app.priceService.cachedPrices(chain) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrDefault(emptyMap())
                .forEach { (key, price) -> cached.putIfAbsent(key, price) }
        }
        if (cached.isNotEmpty()) {
            // F-01: the cache seed publishes too — re-check
            // the owner after the Room cache reads, before
            // either figure lands.
            if (!current()) return
            val seedPrices = PricePublishPolicy.mergedPrices(cached, emptyMap(), previous)
            _assets.value = PricePublishPolicy.valuedRows(
                rows, seedPrices, emptyMap(), emptyMap(), emptyMap(), previous,
            )
            val cachedContracts = seedPrices.filterKeys { it.second != PriceService.NATIVE_KEY }
            _totalUsd.value = PriceService.totalUsd(entries, cachedContracts + nativePriceMap(seedPrices))
        }

        // Price resilience (15 Dec 2026): the fetch outcome
        // is captured, never swallowed into an empty map.
        // On failure the merged cached/previous figures stay
        // published, _pricesStale tells the home banner, the
        // typed cause is logged, and the enrichment legs +
        // snapshot are skipped — re-firing three more
        // fan-outs at a rate limiter and snapshotting a
        // stale-priced total were both part of the defect.
        val fresh = try {
            app.priceService.fetchPrices(chains, contracts)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w(
                "WalletVM",
                "price fetch failed: ${e.javaClass.simpleName}" +
                    ((e as? com.bawa.wallet.net.HttpStatusException)
                        ?.let { " HTTP ${it.code}" } ?: ""),
            )
            if (!current()) return
            val merged = PricePublishPolicy.mergedPrices(cached, emptyMap(), previous)
            _assets.value = PricePublishPolicy.valuedRows(
                rows, merged, emptyMap(), emptyMap(), emptyMap(), previous,
            )
            val mergedContracts = merged.filterKeys { it.second != PriceService.NATIVE_KEY }
            _totalUsd.value = PriceService.totalUsd(entries, mergedContracts + nativePriceMap(merged))
            // FIX-ALL BH-307: latch the banner only when a
            // nonzero holding actually has no price to show.
            // Cached/previous prices covering every holding
            // are last-known figures, not a banner that
            // survives recovery under a restored total.
            val pricedKeys = mergedContracts + nativePriceMap(merged)
            _pricesStale.value = entries.any { entry ->
                entry.rawAmount.signum() > 0 &&
                    (entry.chainId to (
                        entry.contract?.lowercase()
                            ?: PriceService.wrappedNative(entry.chainId)
                                ?.lowercase() ?: ""
                        )) !in pricedKeys
            }
            return
        }
        // Publish prices the moment they land — the change/
        // sparkline/icon legs are cache reads in the normal
        // flow, but on a cold stash they fan out, and the
        // headline figures must not wait behind them.
        // Batch 9: subtract dropped uncorroborated native
        // prices (CELO $800 class) — the merge floor must
        // not resurrect a figure fetchPrices just refused.
        val merged = PricePublishPolicy.mergedPrices(cached, fresh, previous)
            .filterKeys { it !in app.priceService.lastDroppedUncorroborated }
        if (!current()) return
        _assets.value = PricePublishPolicy.valuedRows(
            rows, merged, emptyMap(), emptyMap(), emptyMap(), previous,
        )
        val mergedContracts = merged.filterKeys { it.second != PriceService.NATIVE_KEY }
        _totalUsd.value = PriceService.totalUsd(entries, mergedContracts + nativePriceMap(merged))
        _pricesStale.value = false
        _pricesUpdatedAt.value = System.currentTimeMillis()

        // S8: 24h changes — fetchPrices already stashed them from
        // its own payload, so this is a cache read in the normal
        // flow (see PriceService.fetchChanges for the discipline).
        // A failed leg keeps the previous figures (merge),
        // never strips them.
        val changes = runCatching {
            app.priceService.fetchChanges(chains, contracts)
        }.onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyMap())
        // VU2: sparkline series — stashed by the same payloads,
        // so this is likewise a cache read in the normal flow
        // (see PriceService.fetchSparkSeries for the discipline).
        val sparks = runCatching {
            app.priceService.fetchSparkSeries(chains, contracts)
        }.onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyMap())
        // RP2-3: pair images — stashed by the same payloads,
        // so this is likewise a cache read in the normal flow
        // (see PriceService.fetchIcons for the discipline).
        val icons = runCatching {
            app.priceService.fetchIcons(chains, contracts)
        }.onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyMap())
        // DEEP-LEVEL F-01: the publish-time re-check the
        // AUD-017 entry guard never had. The fetches above
        // suspended repeatedly; if the account switched
        // mid-fetch, this refresh publishes NOTHING and runs
        // NO snapshot — recordSnapshotAndPnl reads the current
        // _address with the just-published _totalUsd, so an
        // unguarded call here would snapshot the previous
        // account's total under the new account. The incoming
        // account's own refresh supplies its figures.
        if (!current()) return
        _assets.value = PricePublishPolicy.valuedRows(
            rows, merged, changes, sparks, icons, previous,
        )
        recordSnapshotAndPnl()
    }

    /**
     * U8: snapshot the displayed total and re-evaluate the P&L line.
     *
     * The snapshotted value is exactly what the hero shows — the
     * EVM total plus the BTC/SOL USD values — so the line compares
     * the same quantity at both ends. Called when either leg of a
     * refresh lands fresh values; the policy's 15-minute throttle
     * makes it at most one stored row per window whichever leg
     * fires first (the other leg's values are the ones currently
     * displayed, which is the honest reading of "the total now").
     * A combined total of zero is evaluated but never stored: an
     * empty portfolio has no baseline worth keeping, and a later
     * deposit must not read as a gain against a stored zero.
     * Storage failures leave the previous P&L state untouched.
     */
    private suspend fun recordSnapshotAndPnl() {
        val address = _address.value ?: return
        val evmTotal = _totalUsd.value ?: return
        val combined = _nonEvm.value.fold(evmTotal) { acc, e ->
            acc + (e.usdValue ?: BigDecimal.ZERO)
        }
        runCatching {
            val dao = app.db.portfolioSnapshotDao()
            val now = System.currentTimeMillis()
            if (combined.signum() > 0 &&
                com.bawa.wallet.data.PortfolioSnapshotPolicy.shouldInsert(dao.latestTs(address), now)
            ) {
                dao.insert(
                    com.bawa.wallet.data.PortfolioSnapshotEntity(
                        account = address,
                        accountIndex = _accountIndex.value,
                        timestampMillis = now,
                        totalUsd = combined.toPlainString(),
                    ),
                )
                dao.deleteOlderThan(
                    address,
                    com.bawa.wallet.data.PortfolioSnapshotPolicy.pruneBeforeMillis(now),
                )
            }
            val points = dao.forAccount(address).map {
                com.bawa.wallet.data.PortfolioSnapshotPolicy.SnapshotPoint(
                    it.timestampMillis,
                    BigDecimal(it.totalUsd),
                )
            }
            val pnlState =
                com.bawa.wallet.data.PortfolioSnapshotPolicy.evaluate(points, combined, now)
            _portfolioPnl.value = pnlState
        }
    }

    private fun nativePriceMap(prices: Map<Pair<Long, String>, BigDecimal>): Map<Pair<Long, String>, BigDecimal> {
        val extra = mutableMapOf<Pair<Long, String>, BigDecimal>()
        for ((key, price) in prices) {
            if (key.second == PriceService.NATIVE_KEY) {
                PriceService.wrappedNative(key.first)?.let { extra[key.first to it.lowercase()] = price }
            }
        }
        return extra
    }

    fun refreshAll() {
        val addr = _address.value ?: return
        // Price resilience: one in-flight refresh per
        // account. Pull-to-refresh during the observer's
        // refresh (or a double pull) previously launched a
        // second full balance+price fan-out racing the
        // first; the generation guard kept publishes
        // ordered, but the network paid twice. A different
        // account (switch mid-refresh) still refreshes.
        synchronized(this) {
            if (refreshInFlightFor == addr) {
                // FIX-ALL BH-307/805: queue one rerun — a
                // pull during a hung fan-out was a silent
                // no-op for minutes after going back online.
                refreshQueuedFor = addr
                return
            }
            refreshInFlightFor = addr
            refreshJobs += 1
        }
        viewModelScope.launch {
            _refreshing.value = true
            try {
                val refs = app.tokenRepository.trackedRefs()
                val chainResults = app.balanceService.refresh(addr, refs)
                rebuildAssets(app.balanceService.cachedBalances(addr), addr)
                // AUD-017: the freshness publish belongs to the
                // account this refresh was for, too.
                if (_address.value == addr) {
                    if (PortfolioPublishPolicy.refreshFailed(chainResults)) {
                        // Step 4 round 2: every chain failed
                        // (airplane mode) — banner + Retry, and
                        // the old freshness stamp stays; never
                        // "Updated now" over unrefreshed rows.
                        _lastRefreshFailed.value = true
                    } else {
                        // G1: the refresh landed — the hero's
                        // freshness line and the header's
                        // Cached tag read this.
                        _lastRefreshAt.value = System.currentTimeMillis()
                        _lastRefreshFailed.value = false
                    }
                }
            } catch (e: CancellationException) {
                // House discipline: cancellation is not a
                // failure — it propagates, never lands in the
                // failure flag below.
                throw e
            } catch (e: Throwable) {
                // B0: an Error from the database/native layer
                // is a failed refresh, not process death.
                // DEEP-LEVEL F-02: the failure publish is
                // owner-guarded like the success publish
                // above — a stale refresh for the previous
                // account must not mark the NEW account's
                // hero as failed.
                if (PortfolioPublishPolicy.mayPublish(addr, _address.value)) {
                    _lastRefreshFailed.value = true
                }
            } finally {
                val rerun = synchronized(this@WalletViewModel) {
                    refreshJobs -= 1
                    if (refreshInFlightFor == addr) refreshInFlightFor = null
                    _refreshing.value = refreshJobs > 0
                    val queued = refreshQueuedFor == addr &&
                        _address.value == addr
                    if (queued) refreshQueuedFor = null
                    queued
                }
                if (rerun) refreshAll()
            }
        }
        refreshNonEvm()
        refreshHomeStatus()
    }

    // ---------- home status strip + hidden rows (G2/G3) ----------

    private fun refreshPendingCount() {
        _pendingCount.value = Chain.ALL.sumOf { pendingHashes(it.chainId).size }
    }

    /**
     * G2: refreshes the strip's three sources. Fees re-sample on
     * every call (the band ages out in two minutes anyway);
     * approvals are the expensive read (B23's log scan), so they
     * re-check only when never checked for this account, when the
     * account changed, or when the last check is over 15 minutes
     * old — the staleness the cell's "Last seen" wording reports.
     * The fees sample is taken on Ethereum and the cell is
     * labelled with its chain: a band is only ever shown for the
     * network it was actually sampled on.
     */
    fun refreshHomeStatus() {
        val addr = _address.value ?: return
        refreshPendingCount()
        viewModelScope.launch {
            runCatching {
                val history = com.bawa.wallet.chains.RpcClient(Chain.ETHEREUM)
                    .feeHistory(blockCount = 20)
                val baseFees = (history["baseFeePerGas"] as? JsonArray)
                    ?.map { Hex.parseQuantity(it.jsonPrimitive.content) }
                    ?: throw IllegalArgumentException("feeHistory missing baseFeePerGas")
                val rewards = (history["reward"] as? JsonArray)
                    ?.map { row ->
                        row.jsonArray.firstOrNull()
                            ?.let { Hex.parseQuantity(it.jsonPrimitive.content) }
                            ?: BigInteger.ZERO
                    }
                    ?: throw IllegalArgumentException("feeHistory missing reward")
                _homeFeeSample.value = HomeFeeSample(
                    totals = FeeBandPolicy.totals(baseFees, rewards),
                    sampledAtMillis = System.currentTimeMillis(),
                    chainName = Chain.ETHEREUM.name,
                )
            }
        }
        val current = _homeApprovals.value
        if (current is ApprovalsCheck.Checking) return
        val stale = (current as? ApprovalsCheck.Result)?.let {
            HomeStripPolicy.approvalsRecheckDue(it, System.currentTimeMillis())
        } ?: false
        if (current is ApprovalsCheck.Result && homeApprovalsAddress == addr && !stale) return
        _homeApprovals.value = ApprovalsCheck.Checking
        homeApprovalsAddress = addr
        viewModelScope.launch {
            val result = runCatching {
                val tokens = app.tokenRepository.trackedTokens()
                val chains = tokens.map { it.chainId }.distinct()
                    .mapNotNull { id -> Chain.ALL.firstOrNull { it.chainId == id } }
                // QA2-005: the per-chain scans run CONCURRENTLY
                // under one overall deadline. They used to run
                // strictly one chain at a time, so the strip sat
                // on "Checking…" for the sum of every chain's
                // scan latency. Each scan lands its result in
                // the shared list the moment IT finishes, so
                // when the deadline expires the chains that
                // finished still count and the check publishes
                // as the definite "Check incomplete" state
                // instead of hanging. The accumulation is
                // unchanged — a scan that throws or reports
                // partial marks the check incomplete and
                // contributes nothing beyond that (AUD-009).
                val landed = java.util.Collections.synchronizedList(
                    mutableListOf<com.bawa.wallet.approvals.ApprovalsScan?>(),
                )
                val allDone = kotlinx.coroutines.withTimeoutOrNull(
                    HomeStripPolicy.APPROVALS_CHECK_TIMEOUT_MILLIS,
                ) {
                    kotlinx.coroutines.coroutineScope {
                        chains.forEach { chain ->
                            launch {
                                landed.add(
                                    runCatching {
                                        app.approvalsService.scan(
                                            chain, addr,
                                            tokens.filter { it.chainId == chain.chainId },
                                        )
                                    }.getOrNull(),
                                )
                            }
                        }
                    }
                } != null
                val scans = synchronized(landed) { landed.toList() }
                var complete = allDone && scans.size == chains.size
                var live = 0
                var unlimited = 0
                scans.forEach { scan ->
                    if (scan == null) {
                        complete = false
                    } else {
                        if (!scan.complete) complete = false
                        live += scan.entries.size
                        unlimited += scan.entries.count { it.unlimited }
                    }
                }
                ApprovalsCheck.Result(
                    unlimitedCount = unlimited,
                    liveCount = live,
                    chainsChecked = chains.size,
                    checkedAtMillis = System.currentTimeMillis(),
                    complete = complete,
                )
            }.getOrElse {
                ApprovalsCheck.Result(0, 0, 0, System.currentTimeMillis(), complete = false)
            }
            // An account switch mid-scan discards the result —
            // one account's approvals never render as another's.
            if (_address.value == addr) {
                _homeApprovals.value = result
            } else {
                _homeApprovals.value = ApprovalsCheck.NotChecked
                homeApprovalsAddress = null
            }
        }
    }

    // ---------- G12: per-token approvals (token page footer) ----------

    private val _tokenApprovals = MutableStateFlow<TokenApprovalsUi?>(null)
    val tokenApprovals: StateFlow<TokenApprovalsUi?> = _tokenApprovals.asStateFlow()
    private var tokenApprovalsKey: String? = null
    private var tokenApprovalsOwner: String? = null
    private var tokenApprovalsAtMillis: Long = 0L

    /**
     * Loads (or reuses) the open token's approvals scan for the
     * footer's row. Throttled to one scan per token per
     * 15 minutes — the G2 home-strip discipline — and keyed by
     * token AND account: an account switch rescans, and a result
     * that lands after a switch is discarded rather than shown
     * under the wrong account.
     */
    fun loadTokenApprovals(asset: AssetRow) {
        val contract = asset.contract ?: return
        val owner = _address.value ?: return
        val key = "${asset.chain.chainId}:${contract.lowercase()}"
        val now = System.currentTimeMillis()
        val current = _tokenApprovals.value
        if (tokenApprovalsKey == key && tokenApprovalsOwner == owner &&
            current?.scan != null &&
            ChangeCache.isFresh(tokenApprovalsAtMillis, now, 15 * 60_000L)
        ) {
            return
        }
        // AUD-019: capture the carry BEFORE the owner field is
        // reassigned below — the carried scan is only valid if
        // it was produced for this same owner.
        val carriedScan = current?.takeIf {
            it.assetKey == key && tokenApprovalsOwner == owner
        }?.scan
        tokenApprovalsKey = key
        tokenApprovalsOwner = owner
        val token = com.bawa.wallet.tokens.TokenRegistry.find(asset.chain.chainId, contract)
            ?: com.bawa.wallet.tokens.TokenInfo(
                asset.chain.chainId, contract, asset.symbol, asset.name, asset.decimals,
            )
        viewModelScope.launch {
            _tokenApprovals.value = TokenApprovalsUi(
                assetKey = key,
                checking = true,
                scan = carriedScan,
            )
            val result = runCatching {
                app.approvalsService.scanToken(asset.chain, owner, token)
            }.getOrElse { com.bawa.wallet.approvals.TokenApprovalScan.Failed }
            tokenApprovalsAtMillis = System.currentTimeMillis()
            if (tokenApprovalsKey == key && tokenApprovalsOwner == owner && _address.value == owner) {
                _tokenApprovals.value = TokenApprovalsUi(key, checking = false, scan = result)
            }
        }
    }

    // ---------- G30: cost basis + PnL ----------

    private val _tokenPnl = MutableStateFlow<TokenPnlUi?>(null)
    val tokenPnl: StateFlow<TokenPnlUi?> = _tokenPnl.asStateFlow()
    private var tokenPnlKey: String? = null
    private var tokenPnlOwner: String? = null
    private var tokenPnlAtMillis: Long = 0L

    /**
     * Loads (or reuses) the open token's cost-basis report for the
     * position card's PnL block. Same discipline as loadTokenApprovals
     * (G12): throttled to one full pipeline run per token per
     * 15 minutes, keyed by token AND account, switch-safe discard.
     * The pipeline itself (refresh + one-time crawl + backfill +
     * rebuild) lives in AccountingService; a failure degrades to the
     * NONE report rather than an exception in the page.
     */
    fun loadCostBasis(asset: AssetRow) {
        val owner = _address.value ?: return
        val key = "${asset.chain.chainId}:${asset.contract?.lowercase() ?: "native"}"
        val now = System.currentTimeMillis()
        val current = _tokenPnl.value
        if (tokenPnlKey == key && tokenPnlOwner == owner &&
            current?.report != null &&
            ChangeCache.isFresh(tokenPnlAtMillis, now, 15 * 60_000L)
        ) {
            return
        }
        // AUD-020: capture the carry BEFORE the owner field is
        // reassigned below — the carried report is only valid
        // if it was produced for this same owner.
        val carriedReport = current?.takeIf {
            it.assetKey == key && tokenPnlOwner == owner
        }?.report
        tokenPnlKey = key
        tokenPnlOwner = owner
        val ownAddresses = _accounts.value.map { it.address }.toSet()
        viewModelScope.launch {
            _tokenPnl.value = TokenPnlUi(
                assetKey = key,
                loading = true,
                report = carriedReport,
            )
            val report = runCatching {
                app.accountingService.loadPool(
                    account = owner,
                    chain = asset.chain,
                    assetKey = key,
                    balanceRaw = asset.rawBalance,
                    decimals = asset.decimals,
                    ownAddresses = ownAddresses,
                    currentPriceUsd = asset.usdPrice,
                )
            }.getOrNull()
            tokenPnlAtMillis = System.currentTimeMillis()
            if (tokenPnlKey == key && tokenPnlOwner == owner && _address.value == owner) {
                _tokenPnl.value = TokenPnlUi(key, loading = false, report = report)
            }
        }
    }

    /**
     * G30 journal (§7.2): records an in-app EVM send at broadcast
     * time, beside notePendingHash. The fiat price is the one the
     * review screen itself used (the AssetRow's); the fee is left
     * for the backfill's history fill — the intent's worst-case fee
     * is not the fee paid. Journalling must never break a send:
     * every failure is swallowed.
     */
    fun recordJournalSend(
        chain: Chain,
        asset: AssetRow,
        rawAmount: BigInteger,
        recipient: String,
        hash: String,
    ) {
        val owner = _address.value ?: return
        val own = _accounts.value.map { it.address.lowercase() }.toSet()
        viewModelScope.launch {
            runCatching {
                app.accountingService.recordJournal(
                    com.bawa.wallet.accounting.JournalEvents.send(
                        account = owner,
                        family = com.bawa.wallet.accounting.Family.EVM,
                        chainId = chain.chainId,
                        txHash = hash,
                        timestampMillis = System.currentTimeMillis(),
                        assetKey = com.bawa.wallet.accounting.AssetKeys.evm(chain.chainId, asset.contract),
                        amountRaw = rawAmount,
                        unitPriceUsd = asset.usdPrice,
                        recipientIsOwnAccount = recipient.lowercase() in own,
                    )
                )
            }
        }
    }

    /**
     * G30 journal (§7.2): records an in-app LI.FI swap at broadcast
     * time. Both legs derive from the quote's single from-side fiat
     * figure (the §2.5 pairing identity); a quote without one
     * journals both legs unpriced rather than two independent reads.
     */
    fun recordJournalSwap(
        from: AssetRow,
        to: com.bawa.wallet.swap.PickerOption,
        fromAmountRaw: BigInteger,
        toAmountRaw: BigInteger,
        fromTotalUsd: BigDecimal?,
        hash: String,
    ) {
        val owner = _address.value ?: return
        viewModelScope.launch {
            runCatching {
                app.accountingService.recordJournal(
                    com.bawa.wallet.accounting.JournalEvents.swap(
                        account = owner,
                        family = com.bawa.wallet.accounting.Family.EVM,
                        chainId = from.chain.chainId,
                        txHash = hash,
                        timestampMillis = System.currentTimeMillis(),
                        fromAssetKey = com.bawa.wallet.accounting.AssetKeys.evm(from.chain.chainId, from.contract),
                        fromAmountRaw = fromAmountRaw,
                        fromDecimals = from.decimals,
                        toAssetKey = com.bawa.wallet.accounting.AssetKeys.evm(to.key.chainId, to.key.contract),
                        toAmountRaw = toAmountRaw,
                        toDecimals = to.decimals,
                        fromTotalUsd = fromTotalUsd,
                    )
                )
            }
        }
    }

    /** The current account's SOL address (journal account key for the
     *  SOL family), or null when the vault is locked. */
    private fun solJournalAccount(): String? = runCatching {
        KeyEngine.solAddress(secrets().seedMaterial(), _accountIndex.value)
    }.getOrNull()

    /** SOL's USD spot for journal fee/reward pricing; null when unread. */
    private suspend fun solSpotUsd(): BigDecimal? =
        runCatching { com.bawa.wallet.nonevm.SpotPrices.usd("SOLUSDT") }.getOrNull()

    /** Journals a confirmed SOL-family fee-only event (§2.6). */
    private fun recordJournalSolFee(solAccount: String, signature: String, feeLamports: Long) {
        viewModelScope.launch {
            runCatching {
                val spot = solSpotUsd()
                val feeUsd = spot?.let {
                    BigDecimal(feeLamports).scaleByPowerOfTen(-9) * it
                }
                app.accountingService.recordJournal(
                    com.bawa.wallet.accounting.JournalEvents.feeOnly(
                        account = solAccount,
                        family = com.bawa.wallet.accounting.Family.SOL,
                        chainId = com.bawa.wallet.accounting.AssetKeys.SOL_CHAIN_ID,
                        txHash = signature,
                        timestampMillis = System.currentTimeMillis(),
                        feeAssetKey = com.bawa.wallet.accounting.AssetKeys.SOL,
                        feeAmountRaw = BigInteger.valueOf(feeLamports),
                        feeUsd = feeUsd,
                    )
                )
            }
        }
    }

    /** Journals a confirmed SOL staking reward at a closing withdraw (§2.7/Q9). */
    private fun recordJournalSolReward(solAccount: String, signature: String, rewardLamports: Long) {
        viewModelScope.launch {
            runCatching {
                app.accountingService.recordJournal(
                    com.bawa.wallet.accounting.JournalEvents.reward(
                        account = solAccount,
                        txHash = signature,
                        timestampMillis = System.currentTimeMillis(),
                        amountRaw = BigInteger.valueOf(rewardLamports),
                        unitPriceUsd = solSpotUsd(),
                    )
                )
            }
        }
    }

    /**
     * G30 journal for a confirmed Jupiter swap (Q2: SOL family is
     * journal-only in v1). Both legs derive from the input leg's single
     * fiat figure when its price and both mints' decimals are known
     * (§2.5's pairing identity); otherwise only the disposal is
     * journalled, at its known price or unpriced — the acquisition then
     * stays UNKNOWN rather than being priced from a second read. The
     * network fee rides as a fee-only event under the same signature.
     */
    private suspend fun journalJupiterSwap(
        owner: String,
        quote: com.bawa.wallet.swap.JupiterClient.Quote,
        signature: String,
        feeLamports: Long,
    ) {
        val wsolMint = "So11111111111111111111111111111111111111112"
        fun poolKey(mint: String): String =
            if (mint == wsolMint) com.bawa.wallet.accounting.AssetKeys.SOL
            else com.bawa.wallet.accounting.AssetKeys.spl(mint)
        fun decimalsOf(mint: String): Int? = when {
            mint == wsolMint -> 9
            else -> _splHoldings.value.firstOrNull { it.account.mint == mint }?.account?.decimals
        }
        val spot = solSpotUsd()
        fun priceOf(mint: String): BigDecimal? = when {
            mint == wsolMint -> spot
            else -> _splHoldings.value.firstOrNull { it.account.mint == mint }?.usdPrice
        }
        val now = System.currentTimeMillis()
        val inPrice = priceOf(quote.inputMint)
        val inDecimals = decimalsOf(quote.inputMint)
        val outDecimals = decimalsOf(quote.outputMint)
        val legs = if (inPrice != null && inDecimals != null && outDecimals != null) {
            val totalUsd = BigDecimal(quote.inAmount).scaleByPowerOfTen(-inDecimals) * inPrice
            com.bawa.wallet.accounting.JournalEvents.swap(
                account = owner,
                family = com.bawa.wallet.accounting.Family.SOL,
                chainId = com.bawa.wallet.accounting.AssetKeys.SOL_CHAIN_ID,
                txHash = signature,
                timestampMillis = now,
                fromAssetKey = poolKey(quote.inputMint),
                fromAmountRaw = quote.inAmount,
                fromDecimals = inDecimals,
                toAssetKey = poolKey(quote.outputMint),
                toAmountRaw = quote.outAmount,
                toDecimals = outDecimals,
                fromTotalUsd = totalUsd,
            )
        } else {
            com.bawa.wallet.accounting.JournalEvents.send(
                account = owner,
                family = com.bawa.wallet.accounting.Family.SOL,
                chainId = com.bawa.wallet.accounting.AssetKeys.SOL_CHAIN_ID,
                txHash = signature,
                timestampMillis = now,
                assetKey = poolKey(quote.inputMint),
                amountRaw = quote.inAmount,
                unitPriceUsd = inPrice,
                recipientIsOwnAccount = false,
            )
        }
        val fee = com.bawa.wallet.accounting.JournalEvents.feeOnly(
            account = owner,
            family = com.bawa.wallet.accounting.Family.SOL,
            chainId = com.bawa.wallet.accounting.AssetKeys.SOL_CHAIN_ID,
            txHash = signature,
            timestampMillis = now,
            feeAssetKey = com.bawa.wallet.accounting.AssetKeys.SOL,
            feeAmountRaw = BigInteger.valueOf(feeLamports),
            feeUsd = spot?.let { BigDecimal(feeLamports).scaleByPowerOfTen(-9) * it },
        )
        app.accountingService.recordJournal(legs + fee)
    }

    // ---------- G29: DeFi positions (scoped) ----------

    private val _positions = MutableStateFlow<PositionsUi?>(null)
    val positions: StateFlow<PositionsUi?> = _positions.asStateFlow()
    private var positionsJob: Job? = null

    /**
     * Loads the current account's scoped DeFi positions
     * (Aave v3 / Lido / Uniswap v3 on Ethereum). Read on open
     * and on the screen's Retry — positions are live reads,
     * never cached, so there is no stale figure to label. A
     * load that lands after an account switch is discarded
     * rather than shown under the wrong account (G12's rule).
     * The tracked-token contracts ride along so the screen can
     * print its count-once notice for the Lido wrappers.
     */
    fun loadPositions() {
        val owner = _address.value ?: return
        loadCosmosStaking()
        if (positionsJob?.isActive == true && _positions.value?.owner == owner) return
        val previous = _positions.value?.takeIf { it.owner == owner }?.snapshot
            ?: com.bawa.wallet.positions.PositionsSnapshotStore.decode(
                owner,
                app.prefs.safeGetString(
                    com.bawa.wallet.positions.PositionsSnapshotStore.PREF_KEY, null,
                ),
            )
        val previousStale = _positions.value?.takeIf { it.owner == owner }?.stale ?: true
        _positions.value = PositionsUi(
            owner, loading = true, snapshot = previous,
            stale = previous != null && previousStale,
        )
        positionsJob = viewModelScope.launch {
            val tracked = runCatching { app.tokenRepository.trackedRefs() }
                .getOrDefault(emptyList())
                .filter { it.chainId == com.bawa.wallet.chains.Chain.ETHEREUM.chainId }
                .map { it.contract }
            // RECHECK F1: bounded — an unbounded RPC failover
            // held the skeleton past 20s; expiry settles as the
            // honest "Couldn't check positions" + Retry state.
            val snapshot = LoadDeadlinePolicy.bounded(
                LoadDeadlinePolicy.POSITIONS_MS,
            ) { app.positionsService.load(owner, tracked) }.getOrNull()
            if (_address.value == owner) {
                if (snapshot != null) {
                    app.prefs.edit().putString(
                        com.bawa.wallet.positions.PositionsSnapshotStore.PREF_KEY,
                        com.bawa.wallet.positions.PositionsSnapshotStore
                            .encode(owner, snapshot),
                    ).apply()
                    _positions.value = PositionsUi(owner, loading = false, snapshot = snapshot)
                } else {
                    // Fresh read failed: keep the last-known
                    // snapshot, labelled stale by the screen.
                    _positions.value = PositionsUi(
                        owner, loading = false, snapshot = previous,
                        stale = previous != null,
                    )
                }
            }
        }
    }

    // IMPORTEDB8 (R11): Cosmos staking reads for the Positions
    // screen — delegations + claimable rewards per chain,
    // keyed by derivation index. Read-only: delegate/
    // undelegate actions are BLOCKED in this batch (only
    // MsgSend is proven end-to-end; a MsgDelegate broadcast
    // proof needs funded mainnet coins or a testnet route
    // the app does not carry — see the IMPORTEDB8 branch file).
    private val _cosmosStaking = MutableStateFlow<CosmosStakingUi?>(null)
    val cosmosStaking: StateFlow<CosmosStakingUi?> = _cosmosStaking.asStateFlow()
    private var cosmosStakingJob: Job? = null

    private fun loadCosmosStaking() {
        // Watch mode has no mnemonic to derive Cosmos
        // addresses from — the section simply does not exist.
        if (_watching.value != null) {
            _cosmosStaking.value = null
            return
        }
        val index = _accountIndex.value
        if (cosmosStakingJob?.isActive == true &&
            _cosmosStaking.value?.accountIndex == index
        ) return
        val previous = _cosmosStaking.value?.takeIf { it.accountIndex == index }?.chains
            ?: emptyList()
        _cosmosStaking.value = CosmosStakingUi(index, loading = true, chains = previous)
        cosmosStakingJob = viewModelScope.launch {
            val mnemonic = runCatching { secrets().seedMaterial() }.getOrNull()
            if (mnemonic == null) {
                if (_accountIndex.value == index) _cosmosStaking.value = null
                return@launch
            }
            // RECHECK F1: chains read CONCURRENTLY, each under
            // a deadline. The old strictly-sequential map
            // (8 chains x 2 reads x failover hosts, no bound)
            // held "Checking delegations…" past 20s on a
            // healthy network. A chain that misses its
            // deadline settles failed — named in the section,
            // never rendered as no delegations.
            val chains = coroutineScope {
                com.bawa.wallet.nonevm.CosmosChains.ALL.map { chain ->
                    async {
                        val address = com.bawa.wallet.engine.KeyEngine
                            .cosmosAddressForKind(mnemonic, index, chain.kind)
                        val service = app.cosmosServiceByKind.getValue(chain.kind)
                        val read = LoadDeadlinePolicy.bounded(
                            LoadDeadlinePolicy.COSMOS_CHAIN_MS,
                        ) {
                            val delegations = service.delegations(address)
                            val rewards = service.stakingRewards(address)
                            val unbonding = service.unbondingDelegations(address)
                            Triple(delegations, rewards, unbonding)
                        }
                        CosmosStakingChainUi(
                            kind = chain.kind,
                            name = chain.name,
                            symbol = chain.symbol,
                            decimals = chain.decimals,
                            delegations = read.getOrNull()?.first ?: emptyList(),
                            rewardsRaw = read.getOrNull()?.second
                                ?: java.math.BigDecimal.ZERO,
                            unbonding = read.getOrNull()?.third ?: emptyList(),
                            // Either read failing (or the
                            // deadline expiring) marks the chain
                            // failed — a half-read staking
                            // position must not render complete.
                            failed = read.isFailure,
                        )
                    }
                }.map { it.await() }
            }
            if (_accountIndex.value == index && _watching.value == null) {
                _cosmosStaking.value = CosmosStakingUi(index, loading = false, chains = chains)
            }
        }
    }

    private fun hiddenRowsKey(address: String) = "hidden_home_rows_${address.lowercase()}"
    private fun loadHiddenHomeRows() {
        val addr = _address.value ?: return
        val stored =
            app.prefs.safeGetStringSet(hiddenRowsKey(addr), emptySet()) ?: emptySet()
        // Batch 2: old unified:/member hide keys migrate to
        // the one family:<id> key (AssetFamily), persisted
        // once so Home/detail/manage can never disagree.
        val migrated = AssetFamily.migrateHideKeys(stored)
        _hiddenHomeRows.value = migrated
        if (migrated != stored) {
            app.prefs.edit().putStringSet(hiddenRowsKey(addr), migrated).apply()
        }
    }

    /** G3: hide one home row (long-press / token page). Reversible via Undo. */
    fun hideHomeRow(id: String) {
        val addr = _address.value ?: return
        val next = _hiddenHomeRows.value + AssetFamily.migrateHideKey(id)
        _hiddenHomeRows.value = next
        app.prefs.edit().putStringSet(hiddenRowsKey(addr), next).apply()
    }

    fun unhideHomeRow(id: String) {
        val addr = _address.value ?: return
        val next = _hiddenHomeRows.value - AssetFamily.migrateHideKey(id)
        _hiddenHomeRows.value = next
        app.prefs.edit().putStringSet(hiddenRowsKey(addr), next).apply()
    }

    fun unhideAllHomeRows() {
        val addr = _address.value ?: return
        _hiddenHomeRows.value = emptySet()
        app.prefs.edit().remove(hiddenRowsKey(addr)).apply()
    }

    // ---------- Bitcoin / Solana (B24) ----------

    data class NonEvmUi(
        val kind: String, // "BTC", "SOL", "SPL", an R7 UTXO kind, or an R1 Cosmos kind
        val name: String,
        val symbol: String,
        val address: String,
        val balanceRaw: java.math.BigInteger,
        val decimals: Int,
        val usdPrice: java.math.BigDecimal?,
        val usdValue: java.math.BigDecimal?,
        // S8: 24h market change in percent (Binance 24hr ticker),
        // null when the source returned nothing for this asset.
        val changeH24: java.math.BigDecimal? = null,
        // G22: the SPL mint for kind == "SPL" entries (identity +
        // send routing); null for the BTC/SOL native entries.
        val mint: String? = null,
        // AUD-016: false when the balance read failed and no
        // previous figure exists — the entry's balanceRaw is a
        // placeholder and the UI renders the balance as
        // unavailable, never as zero. True for every entry the
        // refresh actually read (and for SPL entries, which
        // only exist when read).
        val balanceKnown: Boolean = true,
    )

    private val _nonEvm = MutableStateFlow<List<NonEvmUi>>(emptyList())
    val nonEvm: StateFlow<List<NonEvmUi>> = _nonEvm.asStateFlow()

    /** Derives the selected account's BTC/SOL addresses and loads balances + prices. */
    fun refreshNonEvm() {
        if (_gate.value != Gate.UNLOCKED) return
        // G31: a watch-only account is an EVM address — it has
        // no derived BTC/SOL addresses, so this section stays
        // empty while watching (cleared at the switch).
        if (_watching.value != null) return
        // AUD-001: the account this refresh is FOR, captured at
        // launch. The publish at the end is guarded on it (see
        // NonEvmRefreshPolicy) — the loadActivity/loadPositions
        // rule, applied here: an account switch mid-refresh
        // discards this refresh entirely rather than landing
        // the old account's rows (and its snapshot) under the
        // new account.
        val launchedAddress = _address.value
        val launchedIndex = _accountIndex.value
        viewModelScope.launch {
            // DEEPENING L7: the non-EVM leg counts as
            // refreshing — its balances are part of the hero
            // total, so "Updating…" must cover its ~18s
            // sequential fan-out, not just the EVM leg.
            synchronized(this@WalletViewModel) {
                refreshJobs += 1
                _refreshing.value = true
            }
            try {
            runCatching {
                val mnemonic = secrets().seedMaterial()
                val index = launchedIndex
                val btcAddress = com.bawa.wallet.engine.KeyEngine.btcAddress(mnemonic, index)
                val solAddress = com.bawa.wallet.engine.KeyEngine.solAddress(mnemonic, index)
                // R7 (UPSTREAM-DATA Batch 3): the five UTXO chains
                // derive from the same mnemonic + account index.
                val bchAddress = com.bawa.wallet.engine.KeyEngine.bchAddress(mnemonic, index)
                val ltcAddress = com.bawa.wallet.engine.KeyEngine.ltcAddress(mnemonic, index)
                val dogeAddress = com.bawa.wallet.engine.KeyEngine.dogeAddress(mnemonic, index)
                val dashAddress = com.bawa.wallet.engine.KeyEngine.dashAddress(mnemonic, index)
                val zecAddress = com.bawa.wallet.engine.KeyEngine.zecAddress(mnemonic, index)
                // R1 (UPSTREAM-DATA Batch 4a): the eight Cosmos
                // chains derive from the same mnemonic +
                // account index.
                val cosmosAddresses =
                    com.bawa.wallet.nonevm.CosmosChains.ALL.associate { chain ->
                        chain.kind to com.bawa.wallet.engine.KeyEngine
                            .cosmosAddressForKind(mnemonic, index, chain.kind)
                    }
                // R2/R3 (UPSTREAM-DATA Batch 4b): TON and Tron
                // derive from the same mnemonic + account
                // index.
                val tonAddress = com.bawa.wallet.engine.KeyEngine.tonAddress(mnemonic, index)
                val tronAddress = com.bawa.wallet.engine.KeyEngine.tronAddress(mnemonic, index)
                // R4/R5 (UPSTREAM-DATA Batch 4c): Sui and Aptos
                // derive from the same mnemonic + account
                // index (m/44'/784' and m/44'/637').
                val suiAddress = com.bawa.wallet.engine.KeyEngine.suiAddress(mnemonic, index)
                val aptosAddress = com.bawa.wallet.engine.KeyEngine.aptosAddress(mnemonic, index)
                // R6 (UPSTREAM-DATA Batch 4d): the six singles
                // derive from the same mnemonic + account
                // index (see SinglesChains for the paths).
                val singlesAddresses =
                    com.bawa.wallet.nonevm.SinglesChains.ALL.associate { chain ->
                        chain.kind to com.bawa.wallet.engine.KeyEngine
                            .singlesAddressForKind(mnemonic, index, chain.kind)
                    }
                val dotPublicKey = com.bawa.wallet.engine.KeyEngine.dotPublicKeyBytes(mnemonic, index)
                // Batch 8 perf: the balance reads run
                // gated-parallel (PrivacySplitting cap,
                // the BalanceService discipline) instead
                // of ~24 sequential reads, and every spot
                // price comes from ONE batched Binance
                // call instead of ~25 sequential singles.
                // Measured before: Home "Updating" 30.4s
                // on the emulator (19 Dec). Failure
                // semantics unchanged: a failed read is
                // an unknown balance (AUD-016), a failed
                // price is unpriced — never fabricated.
                val readGate = kotlinx.coroutines.sync.Semaphore(
                    com.bawa.wallet.net.PrivacySplitting.MAX_CONCURRENT,
                )
                suspend fun <T> read(
                    block: suspend () -> T,
                ): T? {
                    readGate.acquire()
                    try {
                        return runCatching { block() }
                            .onFailure {
                                if (it is CancellationException) throw it
                            }.getOrNull()
                    } finally {
                        readGate.release()
                    }
                }
                val spotPairs = listOf(
                    "BTCUSDT", "SOLUSDT", "BCHUSDT", "LTCUSDT",
                    "DOGEUSDT", "DASHUSDT", "ZECUSDT",
                    "TONUSDT", "TRXUSDT", "SUIUSDT", "APTUSDT",
                ) + com.bawa.wallet.nonevm.CosmosChains.ALL
                    .mapNotNull { it.binancePair } +
                    com.bawa.wallet.nonevm.SinglesChains.ALL
                        .map { it.binancePair }
                data class Reads(
                    val btc: java.math.BigInteger?,
                    val sol: java.math.BigInteger?,
                    val bch: java.math.BigInteger?,
                    val ltc: java.math.BigInteger?,
                    val doge: java.math.BigInteger?,
                    val dash: java.math.BigInteger?,
                    val zec: java.math.BigInteger?,
                    val ton: java.math.BigInteger?,
                    val tron: java.math.BigInteger?,
                    val sui: java.math.BigInteger?,
                    val aptos: java.math.BigInteger?,
                    val cosmos: Map<String, java.math.BigInteger?>,
                    val singles: Map<String, java.math.BigInteger?>,
                    val spots: Map<String, java.math.BigDecimal>,
                )
                val (
                    btcBal, solBal, bchBal, ltcBal, dogeBal,
                    dashBal, zecBal, tonBal, tronBal, suiBal,
                    aptosBal, cosmosBals, singlesBals, spotPrices,
                ) = coroutineScope {
                    val btc = async { read { app.btcService.balanceSats(btcAddress) } }
                    val sol = async { read { app.solService.balanceLamports(solAddress) } }
                    val bch = async { read { app.bchService.balanceSats("bitcoin-cash", bchAddress) } }
                    val ltc = async { read { app.ltcService.balanceSats(ltcAddress) } }
                    val doge = async { read { app.dogeService.balanceSats(dogeAddress) } }
                    val dash = async { read { app.dashService.balanceSats(dashAddress) } }
                    val zec = async { read { app.zecService.balanceSats("ZEC", zecAddress) } }
                    val ton = async { read { app.tonService.balanceNano(tonAddress) } }
                    val tron = async { read { app.tronService.balanceSun(tronAddress) } }
                    val sui = async { read { app.suiService.balanceMist(suiAddress) } }
                    val aptos = async { read { app.aptosService.balanceOctas(aptosAddress) } }
                    // R1: one LCD balance read per Cosmos
                    // chain (failed = unknown, AUD-016).
                    val cosmos = com.bawa.wallet.nonevm
                        .CosmosChains.ALL.map { chain ->
                            chain.kind to async {
                                read {
                                    app.cosmosServiceByKind
                                        .getValue(chain.kind)
                                        .balanceBaseUnits(
                                            cosmosAddresses
                                                .getValue(chain.kind),
                                        )
                                }
                            }
                        }
                    // R6: one balance read per single;
                    // each service maps its absent-account
                    // answer to a real zero (service
                    // headers), balance in smallest unit.
                    val singles = com.bawa.wallet.nonevm
                        .SinglesChains.ALL.map { chain ->
                            chain.kind to async {
                                read {
                                    when (chain.kind) {
                                        "XRP" -> app.xrpService.accountInfo(
                                            singlesAddresses.getValue(chain.kind),
                                        ).balanceDrops
                                        "NEAR" -> app.nearService.viewAccount(
                                            singlesAddresses.getValue(chain.kind),
                                        ).amountYocto
                                        "XLM" -> java.math.BigInteger.valueOf(
                                            app.stellarService.account(
                                                singlesAddresses.getValue(chain.kind),
                                            ).balanceStroops,
                                        )
                                        "ALGO" -> java.math.BigInteger.valueOf(
                                            app.algorandService.account(
                                                singlesAddresses.getValue(chain.kind),
                                            ).amountMicroAlgos,
                                        )
                                        "DOT" -> app.polkadotService
                                            .accountInfo(dotPublicKey).freePlancks
                                        "ADA" -> java.math.BigInteger.valueOf(
                                            app.cardanoService.addressInfo(
                                                singlesAddresses.getValue(chain.kind),
                                            ).balanceLovelace,
                                        )
                                        else -> throw IllegalArgumentException(
                                            "not an R6 singles kind: ${chain.kind}",
                                        )
                                    }
                                }
                            }
                        }
                    val spots = async {
                        com.bawa.wallet.nonevm.SpotPrices
                            .usdBatch(spotPairs)
                    }
                    Reads(
                        btc.await(), sol.await(), bch.await(),
                        ltc.await(), doge.await(), dash.await(),
                        zec.await(), ton.await(), tron.await(),
                        sui.await(), aptos.await(),
                        cosmos.associate { it.first to it.second.await() },
                        singles.associate { it.first to it.second.await() },
                        spots.await(),
                    )
                }
                val btcPrice = spotPrices["BTCUSDT"]
                val solPrice = spotPrices["SOLUSDT"]
                val bchPrice = spotPrices["BCHUSDT"]
                val ltcPrice = spotPrices["LTCUSDT"]
                val dogePrice = spotPrices["DOGEUSDT"]
                val dashPrice = spotPrices["DASHUSDT"]
                val zecPrice = spotPrices["ZECUSDT"]
                // R1: Cosmos spots from the same batch.
                // CACAO has no pair (null) — priced from
                // the Maya ETH.USDC pool on mayanode
                // (RECHECK F2); null stays unpriced.
                val cosmosPrices =
                    com.bawa.wallet.nonevm.CosmosChains.ALL.associate { chain ->
                        chain.kind to chain.binancePair?.let {
                            spotPrices[it]
                        }
                    }.toMutableMap().apply {
                        put(
                            "CACAO",
                            com.bawa.wallet.nonevm.MayaPrice.cacaoUsd(),
                        )
                    }
                val tonPrice = spotPrices["TONUSDT"]
                val tronPrice = spotPrices["TRXUSDT"]
                val suiPrice = spotPrices["SUIUSDT"]
                val aptosPrice = spotPrices["APTUSDT"]
                val singlesPrices =
                    com.bawa.wallet.nonevm.SinglesChains.ALL.associate { chain ->
                        chain.kind to spotPrices[chain.binancePair]
                    }
                // S8: both 24h changes from ONE batched Binance call.
                val nonEvmChanges = com.bawa.wallet.nonevm.SpotPrices
                    .changesH24(
                        listOf(
                            "BTCUSDT", "SOLUSDT", "BCHUSDT", "LTCUSDT",
                            "DOGEUSDT", "DASHUSDT", "ZECUSDT",
                            // R1: the seven priced Cosmos pairs
                            // (CACAO has no pair).
                            "ATOMUSDT", "OSMOUSDT", "TIAUSDT", "INJUSDT",
                            "SEIUSDT", "RUNEUSDT", "USDCUSDT",
                            // R2/R3: TON and Tron.
                            "TONUSDT", "TRXUSDT",
                            // R4/R5: Sui and Aptos.
                            "SUIUSDT", "APTUSDT",
                            // R6: the six singles.
                            "XRPUSDT", "NEARUSDT", "XLMUSDT",
                            "ALGOUSDT", "DOTUSDT", "ADAUSDT",
                        ),
                    )
                fun value(raw: java.math.BigInteger?, decimals: Int, price: java.math.BigDecimal?) =
                    if (raw != null && price != null) {
                        java.math.BigDecimal(raw).movePointLeft(decimals) * price
                    } else {
                        null
                    }
                // G22: SPL holdings ride the same refresh; a
                // failed SPL read keeps the native entries and
                // simply adds nothing (never a fabricated zero).
                val splEntries = runCatching {
                    loadSplHoldings(solAddress) {
                        NonEvmRefreshPolicy.mayPublish(
                            launchedAddress, launchedIndex,
                            _address.value, _accountIndex.value,
                        )
                    }.second
                }.getOrDefault(emptyList())
                // AUD-001: the publish boundary. If the account
                // moved on while the reads were in flight, this
                // refresh publishes nothing and writes no
                // snapshot — the incoming account's own refresh
                // (applyAccountSwitch → refreshAll) supplies its
                // rows.
                if (!NonEvmRefreshPolicy.mayPublish(
                        launchedAddress, launchedIndex, _address.value, _accountIndex.value,
                    )
                ) {
                    return@runCatching
                }
                // AUD-016: a failed native read keeps the
                // previous entry for the same address, or
                // publishes an explicitly unknown balance —
                // never a fabricated zero (the SPL rule, now
                // applied to the native entries too).
                val previous = _nonEvm.value
                val landed = listOf(
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "BTC" },
                        kind = "BTC", name = "Bitcoin", symbol = "BTC",
                        address = btcAddress, balanceRaw = btcBal, decimals = 8,
                        usdPrice = btcPrice, usdValue = value(btcBal, 8, btcPrice),
                        changeH24 = nonEvmChanges["BTCUSDT"],
                    ),
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "SOL" },
                        kind = "SOL", name = "Solana", symbol = "SOL",
                        address = solAddress, balanceRaw = solBal, decimals = 9,
                        usdPrice = solPrice, usdValue = value(solBal, 9, solPrice),
                        changeH24 = nonEvmChanges["SOLUSDT"],
                    ),
                    // R7: the five UTXO chains publish as native
                    // entries under the same AUD-016 discipline —
                    // a failed read keeps the previous entry or
                    // publishes an explicitly unknown balance.
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "BCH" },
                        kind = "BCH", name = "Bitcoin Cash", symbol = "BCH",
                        address = bchAddress, balanceRaw = bchBal, decimals = 8,
                        usdPrice = bchPrice, usdValue = value(bchBal, 8, bchPrice),
                        changeH24 = nonEvmChanges["BCHUSDT"],
                    ),
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "LTC" },
                        kind = "LTC", name = "Litecoin", symbol = "LTC",
                        address = ltcAddress, balanceRaw = ltcBal, decimals = 8,
                        usdPrice = ltcPrice, usdValue = value(ltcBal, 8, ltcPrice),
                        changeH24 = nonEvmChanges["LTCUSDT"],
                    ),
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "DOGE" },
                        kind = "DOGE", name = "Dogecoin", symbol = "DOGE",
                        address = dogeAddress, balanceRaw = dogeBal, decimals = 8,
                        usdPrice = dogePrice, usdValue = value(dogeBal, 8, dogePrice),
                        changeH24 = nonEvmChanges["DOGEUSDT"],
                    ),
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "DASH" },
                        kind = "DASH", name = "Dash", symbol = "DASH",
                        address = dashAddress, balanceRaw = dashBal, decimals = 8,
                        usdPrice = dashPrice, usdValue = value(dashBal, 8, dashPrice),
                        changeH24 = nonEvmChanges["DASHUSDT"],
                    ),
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "ZEC" },
                        kind = "ZEC", name = "Zcash", symbol = "ZEC",
                        address = zecAddress, balanceRaw = zecBal, decimals = 8,
                        usdPrice = zecPrice, usdValue = value(zecBal, 8, zecPrice),
                        changeH24 = nonEvmChanges["ZECUSDT"],
                    ),
                ) + com.bawa.wallet.nonevm.CosmosChains.ALL.map { chain ->
                    // R1: the eight Cosmos chains publish as
                    // native entries under the same AUD-016
                    // discipline — a failed read keeps the
                    // previous entry or publishes an explicitly
                    // unknown balance. The change key is the
                    // chain's Binance pair (null for CACAO —
                    // its row carries no 24h figure).
                    val price = cosmosPrices.getValue(chain.kind)
                    val bal = cosmosBals.getValue(chain.kind)
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == chain.kind },
                        kind = chain.kind, name = chain.name, symbol = chain.symbol,
                        address = cosmosAddresses.getValue(chain.kind),
                        balanceRaw = bal, decimals = chain.decimals,
                        usdPrice = price, usdValue = value(bal, chain.decimals, price),
                        changeH24 = chain.binancePair?.let { nonEvmChanges[it] },
                    )
                } + listOf(
                    // R2: TON publishes as a native entry under
                    // the same AUD-016 discipline.
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "TON" },
                        kind = "TON", name = "The Open Network", symbol = "TON",
                        address = tonAddress, balanceRaw = tonBal, decimals = 9,
                        usdPrice = tonPrice, usdValue = value(tonBal, 9, tonPrice),
                        changeH24 = nonEvmChanges["TONUSDT"],
                    ),
                    // R3: Tron publishes as a native entry under
                    // the same AUD-016 discipline.
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "TRX" },
                        kind = "TRX", name = "TRON", symbol = "TRX",
                        address = tronAddress, balanceRaw = tronBal, decimals = 6,
                        usdPrice = tronPrice, usdValue = value(tronBal, 6, tronPrice),
                        changeH24 = nonEvmChanges["TRXUSDT"],
                    ),
                    // R4: Sui publishes as a native entry under
                    // the same AUD-016 discipline (9 decimals).
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "SUI" },
                        kind = "SUI", name = "Sui", symbol = "SUI",
                        address = suiAddress, balanceRaw = suiBal, decimals = 9,
                        usdPrice = suiPrice, usdValue = value(suiBal, 9, suiPrice),
                        changeH24 = nonEvmChanges["SUIUSDT"],
                    ),
                    // R5: Aptos publishes as a native entry
                    // under the same AUD-016 discipline
                    // (8 decimals).
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == "APT" },
                        kind = "APT", name = "Aptos", symbol = "APT",
                        address = aptosAddress, balanceRaw = aptosBal, decimals = 8,
                        usdPrice = aptosPrice, usdValue = value(aptosBal, 8, aptosPrice),
                        changeH24 = nonEvmChanges["APTUSDT"],
                    ),
                ) + com.bawa.wallet.nonevm.SinglesChains.ALL.map { chain ->
                    // R6: the six singles publish as native
                    // entries under the same AUD-016
                    // discipline — a failed read keeps the
                    // previous entry or publishes an
                    // explicitly unknown balance. The change
                    // key is the chain's Binance pair.
                    val price = singlesPrices.getValue(chain.kind)
                    val bal = singlesBals.getValue(chain.kind)
                    NonEvmRefreshPolicy.nativeEntry(
                        previous = previous.firstOrNull { it.kind == chain.kind },
                        kind = chain.kind, name = chain.name, symbol = chain.symbol,
                        address = singlesAddresses.getValue(chain.kind),
                        balanceRaw = bal, decimals = chain.decimals,
                        usdPrice = price, usdValue = value(bal, chain.decimals, price),
                        changeH24 = nonEvmChanges[chain.binancePair],
                    )
                } + splEntries
                _nonEvm.value = landed
                // FIX-ALL BH-202: cache this account's leg
                // for switch-back + Manage wallet fold.
                nonEvmByAccount[launchedIndex] = landed
                // U8: the non-EVM leg of the refresh also feeds the
                // snapshot/P&L evaluation (see recordSnapshotAndPnl).
                // AUD-001: reached only past the publish guard —
                // a stale refresh never folds its values into
                // the new account's snapshot.
                recordSnapshotAndPnl()
            }
            } finally {
                synchronized(this@WalletViewModel) {
                    refreshJobs -= 1
                    _refreshing.value = refreshJobs > 0
                }
            }
        }
    }

    // ---------- SPL tokens (G22) ----------

    private val _splHoldings =
        MutableStateFlow<List<com.bawa.wallet.nonevm.SplHolding>>(emptyList())
    val splHoldings: StateFlow<List<com.bawa.wallet.nonevm.SplHolding>> =
        _splHoldings.asStateFlow()

    /**
     * The SPL leg of the non-EVM refresh: token accounts for the
     * SOL address across both token programs, identities from the
     * bundled table or the mint's Metaplex metadata, prices from
     * DexScreener. Any failure leaves the previous holdings in
     * place rather than blanking them (a failed read is not a
     * zero balance).
     */
    private suspend fun loadSplHoldings(
        solAddress: String,
        // AUD-001: the caller's publish guard — the holdings
        // flow is only republished while the account this
        // refresh launched for is still current (the returned
        // entries are guarded again by the caller).
        mayPublish: () -> Boolean = { true },
    ): Pair<List<com.bawa.wallet.nonevm.SplHolding>, List<NonEvmUi>> {
        // JOB5-WAVE2G NE-02: tokenAccounts now THROWS when both
        // token-program reads fail (unknown ≠ "holds no
        // tokens"). The throw must NOT be flattened to an empty
        // list here — that would republish an empty holdings
        // list as fact. It propagates to the refresh's existing
        // runCatching, which keeps the previous holdings and
        // adds nothing, exactly as this leg's doc above states.
        val accounts = app.solService.tokenAccounts(solAddress)
        val holdings = accounts.map { account ->
            val known = com.bawa.wallet.nonevm.SplTokens.KNOWN_MINTS[account.mint]
            var named = known != null
            var symbol = known?.first
            var name = known?.second
            if (known == null) {
                val metadata = runCatching {
                    app.solService.accountData(
                        com.bawa.wallet.nonevm.SplTokens.metadataAddress(account.mint),
                    )?.let { com.bawa.wallet.nonevm.SplTokens.parseMetadata(it) }
                }.getOrNull()
                if (metadata != null) {
                    symbol = metadata.second
                    name = metadata.first
                    named = true
                }
            }
            // Price resilience: a failed SPL price read
            // keeps the holding's last-known price instead
            // of republishing it blank (the EVM merge rule).
            val price = splDexPrice(account.mint)
                ?: _splHoldings.value
                    .firstOrNull { it.account.mint == account.mint }?.usdPrice
            com.bawa.wallet.nonevm.SplHolding(
                account = account,
                symbol = symbol ?: com.bawa.wallet.nonevm.SplTokens.UNKNOWN_SYMBOL, // BH-702
                name = name ?: com.bawa.wallet.nonevm.SplTokens.unnamedLabel(account.mint),
                named = named,
                usdPrice = price,
            )
        }
        // DEEPTEST: user-added mints merge in — held ones
        // flagged custom, unheld ones as honest zero rows
        // with a price attempt (null stays unpriced). A
        // customs read failure keeps the discovered list
        // rather than blanking it.
        val customs = runCatching { app.tokenRepository.splCustomTokens() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyList())
        val heldMints = holdings.map { it.account.mint }.toSet()
        val zeroPrices = customs
            .filter { it.mint !in heldMints }
            .associate { token ->
                token.mint to (splDexPrice(token.mint)
                    ?: _splHoldings.value
                        .firstOrNull { it.account.mint == token.mint }?.usdPrice)
            }
        val merged = com.bawa.wallet.nonevm.SplTokens.mergeCustomHoldings(
            discovered = holdings,
            customs = customs,
            owner = solAddress,
            priceFor = { zeroPrices[it] },
        )
        if (mayPublish()) {
            _splHoldings.value = merged
        }
        val entries = merged
            // Zero rows show only for user-added mints (the
            // point of adding one); discovered zero-balance
            // accounts stay unlisted as before.
            .filter { it.account.rawAmount.signum() > 0 || it.custom }
            .map { holding ->
                NonEvmUi(
                    kind = "SPL",
                    name = holding.name,
                    symbol = holding.symbol,
                    address = solAddress,
                    balanceRaw = holding.account.rawAmount,
                    decimals = holding.account.decimals,
                    usdPrice = holding.usdPrice,
                    usdValue = holding.usdValue,
                    changeH24 = null,
                    mint = holding.account.mint,
                )
            }
        return merged to entries
    }

    /** Sends an SPL token to a wallet address (their ATA is created if needed). */
    fun splSend(
        holding: com.bawa.wallet.nonevm.SplHolding,
        toWalletAddress: String,
        rawAmount: java.math.BigInteger,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    requireSignable("send")
                    // PR-8: the step-up gate, priced from the
                    // holding's own price (see StepUpPolicy).
                    requireStepUp(
                        "send",
                        holding.usdPrice?.let { price ->
                            StepUpValue.Priced(
                                java.math.BigDecimal(rawAmount)
                                    .movePointLeft(holding.account.decimals) * price,
                            )
                        } ?: StepUpValue.Unpriceable,
                    )
                    val mnemonic = secrets().seedMaterial()
                    val index = _accountIndex.value
                    val owner = com.bawa.wallet.engine.KeyEngine.solAddress(mnemonic, index)
                    val seed = com.bawa.wallet.engine.KeyEngine.solPrivateKeyBytes(mnemonic, index)
                    try {
                        val mint = holding.account.mint
                        val program = holding.account.tokenProgram
                        val recipientAta = com.bawa.wallet.nonevm.SplTokens
                            .ataAddress(toWalletAddress, mint, program)
                        val instructions = mutableListOf<com.bawa.wallet.nonevm.SolanaInstruction>()
                        val recipientExists = runCatching {
                            app.solService.accountData(recipientAta)
                        }.getOrNull() != null
                        if (!recipientExists) {
                            instructions += com.bawa.wallet.nonevm.SplTokens
                                .createAtaIdempotentInstruction(
                                    payer = com.bawa.wallet.nonevm.Base58.decode(owner),
                                    ata = com.bawa.wallet.nonevm.Base58.decode(recipientAta),
                                    owner = com.bawa.wallet.nonevm.Base58.decode(toWalletAddress),
                                    mint = com.bawa.wallet.nonevm.Base58.decode(mint),
                                    tokenProgram = com.bawa.wallet.nonevm.Base58.decode(program),
                                )
                        }
                        instructions += com.bawa.wallet.nonevm.SplTokens
                            .transferCheckedInstruction(
                                source = com.bawa.wallet.nonevm.Base58.decode(holding.account.address),
                                mint = com.bawa.wallet.nonevm.Base58.decode(mint),
                                destination = com.bawa.wallet.nonevm.Base58.decode(recipientAta),
                                owner = com.bawa.wallet.nonevm.Base58.decode(owner),
                                rawAmount = rawAmount,
                                decimals = holding.account.decimals,
                                tokenProgram = com.bawa.wallet.nonevm.Base58.decode(program),
                            )
                        val blockhash = com.bawa.wallet.nonevm.Base58
                            .decode(app.solService.latestBlockhash())
                        val compiled = com.bawa.wallet.nonevm.SolanaMessageCompiler.compile(
                            feePayer = com.bawa.wallet.nonevm.Base58.decode(owner),
                            instructions = instructions,
                            recentBlockhash = blockhash,
                        )
                        val tx = com.bawa.wallet.nonevm.SolanaMessageCompiler.signTransaction(
                            compiled, mapOf(owner to seed),
                        )
                        val signature = app.solService.sendTransaction(
                            android.util.Base64.encodeToString(tx, android.util.Base64.NO_WRAP),
                        )
                        app.solService.awaitSignature(signature)
                        // G30 journal (§7.2): the confirmed SPL send,
                        // priced at the holding's own price; the fee is
                        // the protocol-fixed 5000 lamports.
                        runCatching {
                            val own = _accounts.value.map {
                                KeyEngine.solAddress(mnemonic, it.index)
                            }.toSet()
                            val spot = runCatching {
                                com.bawa.wallet.nonevm.SpotPrices.usd("SOLUSDT")
                            }.getOrNull()
                            app.accountingService.recordJournal(
                                com.bawa.wallet.accounting.JournalEvents.send(
                                    account = owner,
                                    family = com.bawa.wallet.accounting.Family.SOL,
                                    chainId = com.bawa.wallet.accounting.AssetKeys.SOL_CHAIN_ID,
                                    txHash = signature,
                                    timestampMillis = System.currentTimeMillis(),
                                    assetKey = com.bawa.wallet.accounting.AssetKeys.spl(mint),
                                    amountRaw = rawAmount,
                                    unitPriceUsd = holding.usdPrice,
                                    recipientIsOwnAccount = toWalletAddress in own,
                                    feeAssetKey = com.bawa.wallet.accounting.AssetKeys.SOL,
                                    feeAmountRaw = BigInteger.valueOf(5_000L),
                                    feeUsd = spot?.let {
                                        BigDecimal(5_000L).scaleByPowerOfTen(-9) * it
                                    },
                                )
                            )
                        }
                        refreshNonEvm()
                        signature
                    } finally {
                        seed.fill(0)
                    }
                },
            )
        }
    }

    // ---------- SOL staking (G23) ----------

    data class StakeUi(
        val info: com.bawa.wallet.nonevm.StakeAccountInfo,
        val state: com.bawa.wallet.nonevm.StakeState,
        val locked: Boolean,
        /**
         * The stake program's own accounting split for this account
         * at the current epoch (G23 withdraw fix); null when the
         * stake-history read failed, in which case no withdrawable
         * amount is known and none is offered.
         */
        val activation: com.bawa.wallet.nonevm.StakeActivation? = null,
        /** Lamports a Withdraw may take right now; null = unknown, never offer. */
        val withdrawableLamports: Long? = null,
    )

    private val _stakeAccounts = MutableStateFlow<List<StakeUi>>(emptyList())
    val stakeAccounts: StateFlow<List<StakeUi>> = _stakeAccounts.asStateFlow()

    private val _validators =
        MutableStateFlow<List<com.bawa.wallet.nonevm.ValidatorInfo>>(emptyList())
    val validators: StateFlow<List<com.bawa.wallet.nonevm.ValidatorInfo>> =
        _validators.asStateFlow()

    /** Loads the account's stake accounts (withdraw authority = our SOL address). */
    fun refreshStaking() {
        if (_gate.value != Gate.UNLOCKED) return
        viewModelScope.launch {
            runCatching {
                val solAddress = com.bawa.wallet.engine.KeyEngine
                    .solAddress(secrets().seedMaterial(), _accountIndex.value)
                val accounts = app.solService.stakeAccounts(solAddress)
                val epoch = runCatching { app.solService.epochInfo() }.getOrNull()
                val nowSeconds = System.currentTimeMillis() / 1000
                // Stake-history accounting (G23 withdraw fix): one
                // shared read per refresh. The rate-epoch read keeps
                // its Result — a failed read must stay "unknown",
                // never collapse into "feature inactive".
                val history = runCatching { app.solService.stakeHistory() }.getOrNull()
                val rateEpoch = runCatching {
                    app.solService.newWarmupCooldownRateEpoch()
                }
                _stakeAccounts.value = accounts.map { info ->
                    val currentEpoch = epoch?.epoch
                    val activation = if (currentEpoch != null && history != null &&
                        rateEpoch.isSuccess
                    ) {
                        com.bawa.wallet.nonevm.StakePolicy.activation(
                            info, currentEpoch, history, rateEpoch.getOrNull(),
                        )
                    } else {
                        null
                    }
                    val withdrawable = if (activation != null && currentEpoch != null &&
                        history != null
                    ) {
                        com.bawa.wallet.nonevm.StakePolicy.withdrawableLamports(
                            info, currentEpoch, history, rateEpoch.getOrNull(),
                        )
                    } else {
                        null
                    }
                    StakeUi(
                        info = info,
                        state = if (activation != null) {
                            com.bawa.wallet.nonevm.StakePolicy
                                .stateOf(info, activation)
                        } else {
                            com.bawa.wallet.nonevm.StakePolicy
                                .stateOf(info, currentEpoch ?: 0L)
                        },
                        locked = epoch != null && com.bawa.wallet.nonevm.StakePolicy
                            .isLocked(info, nowSeconds, epoch.epoch),
                        activation = activation,
                        withdrawableLamports = withdrawable,
                    )
                }
            }
        }
    }

    fun loadValidators() {
        viewModelScope.launch {
            runCatching {
                _validators.value = com.bawa.wallet.nonevm.ValidatorPolicy
                    .pickerOrder(app.solService.voteAccounts())
            }
        }
    }

    /** (network fee, stake rent, minimum delegation) for the stake form's MAX line. */
    fun solStakeCosts(onResult: (Result<Triple<Long?, Long, Long>>) -> Unit) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    val owner = com.bawa.wallet.engine.KeyEngine
                        .solAddress(secrets().seedMaterial(), _accountIndex.value)
                    val ownerBytes = com.bawa.wallet.nonevm.Base58.decode(owner)
                    // A throwaway compiled message with the real
                    // instruction shapes (2 signers) prices the fee;
                    // the stake account key here is a placeholder —
                    // fees do not depend on which key it is.
                    val blockhash = com.bawa.wallet.nonevm.Base58
                        .decode(app.solService.latestBlockhash())
                    val dummy = com.bawa.wallet.nonevm.SolanaMessageCompiler.compile(
                        feePayer = ownerBytes,
                        instructions = listOf(
                            com.bawa.wallet.nonevm.StakeInstructions.createAccount(
                                ownerBytes, ownerBytes, 0L,
                                com.bawa.wallet.nonevm.StakeInstructions.STAKE_ACCOUNT_SPACE,
                                com.bawa.wallet.nonevm.SolanaPrograms.STAKE,
                            ),
                            com.bawa.wallet.nonevm.StakeInstructions.initialize(ownerBytes, ownerBytes),
                            com.bawa.wallet.nonevm.StakeInstructions.delegate(
                                ownerBytes, ownerBytes, ownerBytes,
                            ),
                        ),
                        recentBlockhash = blockhash,
                    )
                    val fee = app.solService.feeForMessage(
                        android.util.Base64.encodeToString(dummy.bytes, android.util.Base64.NO_WRAP),
                    )
                    val rent = app.solService.minimumBalanceForRentExemption(
                        com.bawa.wallet.nonevm.StakeInstructions.STAKE_ACCOUNT_SPACE,
                    )
                    val minimum = app.solService.stakeMinimumDelegation()
                    Triple(fee, rent, minimum)
                },
            )
        }
    }

    data class StakeReviewUi(
        val stakeAccount: String,
        val validatorVote: String,
        val amountLamports: Long,
        val feeLamports: Long,
        val rentLamports: Long,
        val totalDebit: Long,
        val activationText: String,
        val cooldownText: String,
    )

    /** A prepared stake: the compiled message + the ephemeral stake keypair seed. */
    private class PendingStake(
        val review: StakeReviewUi,
        val message: ByteArray,
        val stakeSeed: ByteArray,
        val owner: String,
        val ownerSeed: ByteArray,
    )

    @Volatile
    private var pendingStake: PendingStake? = null

    /**
     * Builds (but does not sign) the create+initialize+delegate
     * transaction and prices it for review. The stake account is a
     * fresh ephemeral keypair: after creation it is controlled by
     * the wallet's stake/withdraw authorities, so its seed is
     * needed only to co-sign this one transaction and is wiped at
     * execution.
     */
    fun prepareSolStake(
        validatorVote: String,
        amountLamports: Long,
        onResult: (Result<StakeReviewUi>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    requireSignable("stake")
                    val mnemonic = secrets().seedMaterial()
                    val index = _accountIndex.value
                    val owner = com.bawa.wallet.engine.KeyEngine.solAddress(mnemonic, index)
                    val ownerSeed = com.bawa.wallet.engine.KeyEngine
                        .solPrivateKeyBytes(mnemonic, index)
                    val stakeSeed = ByteArray(32)
                    java.security.SecureRandom().nextBytes(stakeSeed)
                    val stakePub = com.bawa.wallet.nonevm.SolanaKeys.publicKey(stakeSeed)
                    val ownerBytes = com.bawa.wallet.nonevm.Base58.decode(owner)
                    val rent = app.solService.minimumBalanceForRentExemption(
                        com.bawa.wallet.nonevm.StakeInstructions.STAKE_ACCOUNT_SPACE,
                    )
                    val blockhash = com.bawa.wallet.nonevm.Base58
                        .decode(app.solService.latestBlockhash())
                    val compiled = com.bawa.wallet.nonevm.SolanaMessageCompiler.compile(
                        feePayer = ownerBytes,
                        instructions = listOf(
                            com.bawa.wallet.nonevm.StakeInstructions.createAccount(
                                ownerBytes, stakePub, rent + amountLamports,
                                com.bawa.wallet.nonevm.StakeInstructions.STAKE_ACCOUNT_SPACE,
                                com.bawa.wallet.nonevm.SolanaPrograms.STAKE,
                            ),
                            com.bawa.wallet.nonevm.StakeInstructions.initialize(stakePub, ownerBytes),
                            com.bawa.wallet.nonevm.StakeInstructions.delegate(
                                stakePub,
                                com.bawa.wallet.nonevm.Base58.decode(validatorVote),
                                ownerBytes,
                            ),
                        ),
                        recentBlockhash = blockhash,
                    )
                    val fee = app.solService.feeForMessage(
                        android.util.Base64.encodeToString(compiled.bytes, android.util.Base64.NO_WRAP),
                    ) ?: throw IllegalStateException("Couldn't load staking costs. Try again.")
                    val epoch = runCatching { app.solService.epochInfo() }.getOrNull()
                    val samples = runCatching { app.solService.recentPerformanceSamples() }
                        .getOrDefault(emptyList())
                    val secondsPerSlot =
                        com.bawa.wallet.nonevm.EpochTimingPolicy.medianSecondsPerSlot(samples)
                    val (activationText, cooldownText) = if (epoch != null) {
                        val remainingSlots = epoch.slotsInEpoch - epoch.slotIndex
                        val activation = "Earliest: next epoch (" +
                            com.bawa.wallet.nonevm.EpochTimingPolicy.formatDays(
                                com.bawa.wallet.nonevm.EpochTimingPolicy
                                    .daysForSlots(remainingSlots, secondsPerSlot),
                            ) + " away). Full activation can take longer."
                        val cooldown = "After deactivation the stake unlocks " +
                            "gradually, epoch by epoch: the first part after " +
                            com.bawa.wallet.nonevm.EpochTimingPolicy.formatDays(
                                com.bawa.wallet.nonevm.EpochTimingPolicy
                                    .daysForSlots(epoch.slotsInEpoch, secondsPerSlot),
                            ) + ", the rest over the following epochs."
                        activation to cooldown
                    } else {
                        "Timing estimate unavailable; stake changes follow epoch boundaries." to
                            "Timing estimate unavailable; stake changes follow epoch boundaries."
                    }
                    val review = StakeReviewUi(
                        stakeAccount = com.bawa.wallet.nonevm.Base58.encode(stakePub),
                        validatorVote = validatorVote,
                        amountLamports = amountLamports,
                        feeLamports = fee,
                        rentLamports = rent,
                        totalDebit = amountLamports + fee + rent,
                        activationText = activationText,
                        cooldownText = cooldownText,
                    )
                    pendingStake?.let { it.stakeSeed.fill(0); it.ownerSeed.fill(0) }
                    pendingStake = PendingStake(review, compiled.bytes, stakeSeed, owner, ownerSeed)
                    review
                },
            )
        }
    }

    /** Signs and broadcasts the prepared stake transaction. */
    fun executeSolStake(onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val pendingSnapshot = pendingStake
            val result = runCatching {
                    requireSignable("stake")
                    val pending = pendingStake
                        ?: throw IllegalStateException("Nothing to stake — prepare the stake again.")
                    // PR-8: the step-up gate on the stake's
                    // own amount, priced at the SOL spot read.
                    val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd("SOLUSDT")
                    requireStepUp(
                        "stake",
                        stepUpSpot?.let { spot ->
                            StepUpValue.Priced(
                                java.math.BigDecimal(pending.review.amountLamports)
                                    .movePointLeft(9) * spot,
                            )
                        } ?: StepUpValue.Unpriceable,
                    )
                    try {
                        // Sign directly: the prepared message's signer
                        // order is [wallet, stake account] by
                        // construction of the compile step.
                        val sigWallet = com.bawa.wallet.nonevm.SolanaKeys
                            .sign(pending.ownerSeed, pending.message)
                        val sigStake = com.bawa.wallet.nonevm.SolanaKeys
                            .sign(pending.stakeSeed, pending.message)
                        val tx = mutableListOf<Byte>()
                        tx.addAll(
                            com.bawa.wallet.nonevm.Shortvec.encode(2).toList(),
                        )
                        sigWallet.forEach { tx.add(it) }
                        sigStake.forEach { tx.add(it) }
                        pending.message.forEach { tx.add(it) }
                        val signature = app.solService.sendTransaction(
                            android.util.Base64.encodeToString(
                                tx.toByteArray(), android.util.Base64.NO_WRAP,
                            ),
                        )
                        app.solService.awaitSignature(signature)
                        signature
                    } finally {
                        pending.stakeSeed.fill(0)
                        pending.ownerSeed.fill(0)
                        pendingStake = null
                    }
            }
            onResult(result)
            if (result.isSuccess && pendingSnapshot != null) {
                // G30 (§2.7/Q9): remember the delegated principal —
                // a later closing withdraw separates it from the
                // rewards the stake account accrues — and journal
                // the creation fee as a fee-only event (§2.6). The
                // delegation itself is NOT a disposal (§2.4).
                app.prefs.edit().putLong(
                    "stake_principal_${pendingSnapshot.review.stakeAccount}",
                    pendingSnapshot.review.amountLamports,
                ).apply()
                recordJournalSolFee(
                    pendingSnapshot.owner,
                    result.getOrThrow(),
                    pendingSnapshot.review.feeLamports,
                )
            }
            refreshStaking()
            refreshNonEvm()
        }
    }

    /** Deactivates a stake account (step 1 of the two-step exit). */
    fun deactivateStake(stakeAccount: String, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                    requireSignable("stake")
                    signAndSendStakeInstructions(stakeAccount) { ownerBytes, accountBytes ->
                        listOf(
                            com.bawa.wallet.nonevm.StakeInstructions
                                .deactivate(accountBytes, ownerBytes),
                        )
                    }
            }
            onResult(result)
            if (result.isSuccess) {
                // G30 (§2.6): deactivation is a fee-only event.
                solJournalAccount()?.let { owner ->
                    recordJournalSolFee(owner, result.getOrThrow(), 5_000L)
                }
            }
            refreshStaking()
            refreshNonEvm()
        }
    }

    /**
     * Withdraws what the stake program will actually release right
     * now (step 2 of the exit — repeatable while a balance remains).
     *
     * The amount is recomputed at action time from fresh reads — the
     * stake account, the current epoch, the StakeHistory sysvar and
     * the warmup/cooldown rate epoch — through the program's own
     * accounting ([com.bawa.wallet.nonevm.StakePolicy.withdrawableLamports]),
     * never from the row's cached figures and never the bare balance:
     * one epoch after deactivation most of a delegation is typically
     * still cooling down, and a full-balance withdraw there is
     * refused by the program (InsufficientFunds). The exact
     * transaction is then simulated unsigned; only a simulation the
     * cluster accepts is signed, and the signed bytes are the
     * simulated message.
     */
    fun withdrawStake(stakeAccount: String, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            // G30: the figures a confirmed withdraw is journalled
            // from — captured inside the action, used only on success.
            var withdrawnAmount: Long? = null
            var stakeBalanceBefore: Long? = null
            var stakeRentReserve: Long? = null
            val result = runCatching {
                    requireSignable("stake")
                    val accountInfo = app.solService.accountInfoParsed(stakeAccount)
                        ?: throw IllegalStateException("Stake account not found.")
                    val accountElement = accountInfo.jsonObject["account"]
                        ?: throw IllegalStateException("Stake account not found.")
                    val parsed = com.bawa.wallet.nonevm.StakePolicy
                        .parseStakeAccount(stakeAccount, accountElement)
                        ?: throw IllegalStateException("Couldn't read the stake account.")
                    val epoch = app.solService.epochInfo()
                    val nowSeconds = System.currentTimeMillis() / 1000
                    if (com.bawa.wallet.nonevm.StakePolicy
                            .isLocked(parsed, nowSeconds, epoch.epoch)
                    ) {
                        throw IllegalStateException("This stake account is locked.")
                    }
                    val history = app.solService.stakeHistory()
                        ?: throw IllegalStateException(
                            "Couldn't read the network's stake history, so the " +
                                "withdrawable amount can't be confirmed. Nothing was sent.",
                        )
                    val rateEpoch = app.solService.newWarmupCooldownRateEpoch()
                    val amount = com.bawa.wallet.nonevm.StakePolicy
                        .withdrawableLamports(parsed, epoch.epoch, history, rateEpoch)
                        ?: throw IllegalStateException(
                            "Couldn't work out the withdrawable amount. Nothing was sent.",
                        )
                    if (amount <= 0L) {
                        throw IllegalStateException(
                            "Nothing is withdrawable yet — this stake is still " +
                                "cooling down. More unlocks at each epoch boundary.",
                        )
                    }
                    withdrawnAmount = amount
                    stakeBalanceBefore = parsed.lamports
                    stakeRentReserve = parsed.rentExemptReserve
                    simulateThenSendWithdraw(stakeAccount, amount)
            }
            onResult(result)
            if (result.isSuccess) {
                // G30 (§2.6/§2.7, Q9): the withdraw's fee is a
                // fee-only event; a CLOSING withdraw (the whole
                // account balance came back) recognises the growth
                // over the recorded principal + rent reserve as a
                // reward acquisition. A partial withdraw recognises
                // nothing — the growth stays unaccounted until the
                // account closes, exactly as §2.7 specifies.
                solJournalAccount()?.let { owner ->
                    recordJournalSolFee(owner, result.getOrThrow(), 5_000L)
                    val amount = withdrawnAmount
                    val balanceBefore = stakeBalanceBefore
                    val rent = stakeRentReserve
                    if (amount != null && balanceBefore != null && rent != null &&
                        amount >= balanceBefore
                    ) {
                        val principal = app.prefs.getLong("stake_principal_$stakeAccount", -1L)
                        if (principal >= 0L) {
                            val reward = amount - rent - principal
                            if (reward > 0L) {
                                recordJournalSolReward(owner, result.getOrThrow(), reward)
                            }
                            app.prefs.edit().remove("stake_principal_$stakeAccount").apply()
                        }
                    }
                }
            }
            refreshStaking()
            refreshNonEvm()
        }
    }

    /**
     * Builds the withdraw transaction for exactly [amount], simulates
     * the unsigned transaction, and only then signs the SAME compiled
     * message and broadcasts it. A simulation error means the chain
     * would refuse the withdrawal: nothing is signed or sent.
     */
    private suspend fun simulateThenSendWithdraw(stakeAccount: String, amount: Long): String {
        val mnemonic = secrets().seedMaterial()
        val index = _accountIndex.value
        val owner = com.bawa.wallet.engine.KeyEngine.solAddress(mnemonic, index)
        val seed = com.bawa.wallet.engine.KeyEngine.solPrivateKeyBytes(mnemonic, index)
        try {
            val ownerBytes = com.bawa.wallet.nonevm.Base58.decode(owner)
            val accountBytes = com.bawa.wallet.nonevm.Base58.decode(stakeAccount)
            val blockhash = com.bawa.wallet.nonevm.Base58
                .decode(app.solService.latestBlockhash())
            val compiled = com.bawa.wallet.nonevm.SolanaMessageCompiler.compile(
                feePayer = ownerBytes,
                instructions = listOf(
                    com.bawa.wallet.nonevm.StakeInstructions.withdraw(
                        accountBytes, ownerBytes, ownerBytes, amount,
                    ),
                ),
                recentBlockhash = blockhash,
            )
            val unsigned = com.bawa.wallet.nonevm.Shortvec.encode(compiled.signerCount) +
                ByteArray(compiled.signerCount * 64) + compiled.bytes
            val simulation = app.solService.simulateTransaction(
                android.util.Base64.encodeToString(unsigned, android.util.Base64.NO_WRAP),
            )
            if (simulation.error != null) {
                throw IllegalStateException(
                    "The network would refuse this withdrawal right now, so " +
                        "nothing was sent. The stake is still cooling down — " +
                        "try again after the next epoch boundary.",
                )
            }
            val tx = com.bawa.wallet.nonevm.SolanaMessageCompiler.signTransaction(
                compiled, mapOf(owner to seed),
            )
            val signature = app.solService.sendTransaction(
                android.util.Base64.encodeToString(tx, android.util.Base64.NO_WRAP),
            )
            app.solService.awaitSignature(signature)
            return signature
        } finally {
            seed.fill(0)
        }
    }

    /** Compiles, signs (wallet authority only) and broadcasts one stake action. */
    private suspend fun signAndSendStakeInstructions(
        stakeAccount: String,
        build: (ownerBytes: ByteArray, accountBytes: ByteArray) -> List<com.bawa.wallet.nonevm.SolanaInstruction>,
    ): String {
        val mnemonic = secrets().seedMaterial()
        val index = _accountIndex.value
        val owner = com.bawa.wallet.engine.KeyEngine.solAddress(mnemonic, index)
        val seed = com.bawa.wallet.engine.KeyEngine.solPrivateKeyBytes(mnemonic, index)
        try {
            val ownerBytes = com.bawa.wallet.nonevm.Base58.decode(owner)
            val accountBytes = com.bawa.wallet.nonevm.Base58.decode(stakeAccount)
            val blockhash = com.bawa.wallet.nonevm.Base58
                .decode(app.solService.latestBlockhash())
            val compiled = com.bawa.wallet.nonevm.SolanaMessageCompiler.compile(
                feePayer = ownerBytes,
                instructions = build(ownerBytes, accountBytes),
                recentBlockhash = blockhash,
            )
            val tx = com.bawa.wallet.nonevm.SolanaMessageCompiler.signTransaction(
                compiled, mapOf(owner to seed),
            )
            val signature = app.solService.sendTransaction(
                android.util.Base64.encodeToString(tx, android.util.Base64.NO_WRAP),
            )
            app.solService.awaitSignature(signature)
            return signature
        } finally {
            seed.fill(0)
        }
    }

    // ---------- Jupiter swaps (G24) ----------

    fun jupiterQuote(
        inputMint: String,
        outputMint: String,
        amountRaw: java.math.BigInteger,
        slippageBps: Int,
        onResult: (Result<com.bawa.wallet.swap.JupiterClient.Quote>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    val quote = app.jupiterClient.quote(inputMint, outputMint, amountRaw, slippageBps)
                    check(
                        com.bawa.wallet.swap.JupiterPolicy
                            .matchesRequest(quote, inputMint, outputMint, amountRaw, slippageBps),
                    ) { "Jupiter's quote did not match the request. Nothing was signed." }
                    quote
                },
            )
        }
    }

    data class JupiterPreparedUi(
        val transactionBase64: String,
        val prioritizationFeeLamports: Long?,
        val lastValidBlockHeight: Long,
    )

    /**
     * Builds the swap transaction with Jupiter for review: the
     * prioritization fee Jupiter put inside it is a review figure,
     * shown before anything is signed (the wallet's standing rule).
     */
    fun jupiterPrepare(
        quote: com.bawa.wallet.swap.JupiterClient.Quote,
        onResult: (Result<JupiterPreparedUi>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    requireSignable("swap")
                    val owner = com.bawa.wallet.engine.KeyEngine
                        .solAddress(secrets().seedMaterial(), _accountIndex.value)
                    val swap = app.jupiterClient.swapTransaction(quote, owner)
                    JupiterPreparedUi(
                        transactionBase64 = swap.transactionBase64,
                        prioritizationFeeLamports = swap.prioritizationFeeLamports,
                        lastValidBlockHeight = swap.lastValidBlockHeight,
                    )
                },
            )
        }
    }

    /**
     * Signs the prepared Jupiter transaction as-is and broadcasts
     * it. Refuses when the blockhash has expired since the review —
     * the user re-quotes rather than signing a dead transaction.
     */
    fun jupiterSendPrepared(
        prepared: JupiterPreparedUi,
        quote: com.bawa.wallet.swap.JupiterClient.Quote? = null,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    requireSignable("swap")
                    // PR-8: the step-up gate (see
                    // jupiterStepUpValue for the pricing rule).
                    requireStepUp("swap", jupiterStepUpValue(quote))
                    val mnemonic = secrets().seedMaterial()
                    val index = _accountIndex.value
                    val seed = com.bawa.wallet.engine.KeyEngine
                        .solPrivateKeyBytes(mnemonic, index)
                    try {
                        val height = runCatching { app.solService.blockHeight() }.getOrNull()
                        if (height != null && !com.bawa.wallet.swap.JupiterPolicy
                                .blockhashAlive(prepared.lastValidBlockHeight, height)
                        ) {
                            throw IllegalStateException(
                                "This quote expired before it could be sent. Get a new quote.",
                            )
                        }
                        val raw = android.util.Base64.decode(
                            prepared.transactionBase64, android.util.Base64.DEFAULT,
                        )
                        // AR01/B21 decode-before-sign: the
                        // provider transaction must be shaped
                        // like the reviewed swap (fee payer,
                        // no authority-theft instructions,
                        // outflows within the quoted input,
                        // prioritisation fee capped), and it
                        // must simulate cleanly, before any
                        // signature is made.
                        val reviewedQuote = quote
                            ?: throw IllegalStateException(
                                "This swap has no reviewed quote. Get a new quote.",
                            )
                        val nativeInput = reviewedQuote.inputMint ==
                            "So11111111111111111111111111111111111111112"
                        val rentAllowance = java.math.BigInteger.valueOf(20_000_000L)
                        com.bawa.wallet.nonevm.ExternalTransactionSigner
                            .assertSafeToSign(
                                raw,
                                com.bawa.wallet.nonevm.SolanaKeys.publicKey(seed),
                                maxNativeOutLamports = if (nativeInput) {
                                    reviewedQuote.inAmount + rentAllowance
                                } else {
                                    rentAllowance
                                },
                                maxTokenOutRaw = reviewedQuote.inAmount,
                                expectedInputMint = runCatching {
                                    com.bawa.wallet.nonevm.Base58
                                        .decode(reviewedQuote.inputMint)
                                        .takeIf { it.size == 32 }
                                }.getOrNull(),
                            )
                        val simulation = app.solService.simulateTransaction(
                            prepared.transactionBase64,
                        )
                        if (simulation.error != null) {
                            throw IllegalStateException(
                                "Simulation shows this swap would fail, so it was not signed. Get a new quote.",
                            )
                        }
                        val signed = com.bawa.wallet.nonevm.ExternalTransactionSigner
                            .sign(raw, seed)
                        val signature = app.solService.sendTransaction(
                            android.util.Base64.encodeToString(signed, android.util.Base64.NO_WRAP),
                        )
                        app.solService.awaitSignature(signature)
                        // G30 journal (§7.2/Q2): the confirmed Jupiter
                        // swap. The fee is the base 5000 lamports plus
                        // the prioritisation fee Jupiter embedded.
                        if (quote != null) {
                            runCatching {
                                journalJupiterSwap(
                                    owner = KeyEngine.solAddress(mnemonic, index),
                                    quote = quote,
                                    signature = signature,
                                    feeLamports = 5_000L +
                                        (prepared.prioritizationFeeLamports ?: 0L),
                                )
                            }
                        }
                        refreshNonEvm()
                        signature
                    } finally {
                        seed.fill(0)
                    }
                },
            )
        }
    }

    /** Sends SOL from the selected account; reports (signature or error). */
    fun solSend(toAddress: String, lamports: Long, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    requireSignable("send")
                    // PR-8: the step-up gate, priced at the
                    // SOL spot read (the journal's own source).
                    val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd("SOLUSDT")
                    requireStepUp(
                        "send",
                        stepUpSpot?.let { spot ->
                            StepUpValue.Priced(
                                java.math.BigDecimal(lamports).movePointLeft(9) * spot,
                            )
                        } ?: StepUpValue.Unpriceable,
                    )
                    val blockhash = app.solService.latestBlockhash()
                    val encoded = com.bawa.wallet.nonevm.NonEvmSigner.signSolTransfer(
                        secrets().seedMaterial(), _accountIndex.value, toAddress, lamports, blockhash,
                    )
                    val signature = app.solService.sendTransaction(encoded)
                    app.solService.awaitSignature(signature)
                    // G30 journal (§7.2): the confirmed SOL send, priced
                    // at the spot the app itself reads; the fee is the
                    // protocol-fixed 5000 lamports for this
                    // one-signature transaction.
                    runCatching {
                        val mnemonic = secrets().seedMaterial()
                        val owner = KeyEngine.solAddress(mnemonic, _accountIndex.value)
                        val own = _accounts.value.map {
                            KeyEngine.solAddress(mnemonic, it.index)
                        }.toSet()
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd("SOLUSDT")
                        }.getOrNull()
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = owner,
                                family = com.bawa.wallet.accounting.Family.SOL,
                                chainId = com.bawa.wallet.accounting.AssetKeys.SOL_CHAIN_ID,
                                txHash = signature,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = com.bawa.wallet.accounting.AssetKeys.SOL,
                                amountRaw = BigInteger.valueOf(lamports),
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = toAddress in own,
                                feeAssetKey = com.bawa.wallet.accounting.AssetKeys.SOL,
                                feeAmountRaw = BigInteger.valueOf(5_000L),
                                feeUsd = spot?.let {
                                    BigDecimal(5_000L).scaleByPowerOfTen(-9) * it
                                },
                            )
                        )
                    }
                    refreshNonEvm()
                    signature
                },
            )
        }
    }

    /** G30: what a prepared UTXO spend must journal once its broadcast
     *  confirms — utxoBroadcast only sees the signed hex, so the plan's
     *  economics wait here keyed by the plan's own txId. */
    private data class PendingUtxoJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountSats: Long,
        val feeSats: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingUtxoJournal = mutableMapOf<String, PendingUtxoJournal>()

    /** Plans + signs a BTC spend for review; returns (feeSats, signedHex, txId). */
    suspend fun btcPrepare(
        fromAddress: String,
        toAddress: String,
        amountSats: Long,
    ): Triple<Long, String, String> = utxoPrepare("BTC", fromAddress, toAddress, amountSats)

    /**
     * R7: plans + signs a UTXO spend for review (BTC + the five
     * R7 chains); returns (feeSats, signedHex, txId). The chain
     * resolves its UTXOs + fee rate from its own keyless
     * explorer; a chain whose send path is disabled (ZEC — no
     * live-verifiable broadcast endpoint) refuses here, before
     * any signing, and the form explains it instead of offering
     * a confirm button.
     */
    suspend fun utxoPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountSats: Long,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = if (kind == "BTC") {
            com.bawa.wallet.nonevm.UtxoChains.BTC
        } else {
            com.bawa.wallet.nonevm.UtxoChains.byKind(kind)
                ?: throw IllegalArgumentException("not a UTXO kind: $kind")
        }
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        // PR-8: the step-up gate sits at prepare — the
        // signing moment for UTXO chains (broadcast of the
        // prepared hex is the same user action and is not
        // re-gated). Priced at the chain's spot read (the
        // journal's source).
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountSats).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val utxos = when (kind) {
            "BTC" -> app.btcService.utxos(fromAddress)
            "LTC" -> app.ltcService.utxos(fromAddress)
            "BCH" -> app.bchService.utxos("bitcoin-cash", fromAddress)
            "DOGE" -> app.dogeService.utxos(fromAddress)
            "DASH" -> app.dashService.utxos(fromAddress)
            "ZEC" -> app.bchService.utxos("zcash", fromAddress)
            else -> throw IllegalStateException("no UTXO source for $kind")
        }
        val rate = when (kind) {
            "BTC" -> app.btcService.feeRateSatPerVb()
            "LTC" -> app.ltcService.feeRateSatPerVb()
            "BCH" -> com.bawa.wallet.nonevm.UtxoChains.BCH_FEE_SAT_PER_VB
            "DOGE" -> app.dogeService.feeRateSatPerVb()
            "DASH" -> app.dashService.feeRateSatPerVb()
            "ZEC" -> com.bawa.wallet.nonevm.UtxoChains.ZEC_FEE_ZAT_PER_BYTE
            else -> throw IllegalStateException("no fee source for $kind")
        }
        // B15 wave 2: BTC inputs are verified against their
        // previous transactions before any key is used.
        // Other UTXO chains keep the rate cap and fee
        // ceiling in the signer; their explorers do not
        // share the esplora prevout shape.
        if (kind == "BTC") {
            app.btcService.verifyPrevouts(fromAddress, utxos)
        }
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.planAndSignUtxo(
                secrets().seedMaterial(), _accountIndex.value, chain, fromAddress, toAddress,
                amountSats, rate, utxos,
            )
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { account ->
                when (kind) {
                    "BTC" -> KeyEngine.btcAddress(mnemonic, account.index)
                    "BCH" -> KeyEngine.bchAddress(mnemonic, account.index)
                    "LTC" -> KeyEngine.ltcAddress(mnemonic, account.index)
                    "DOGE" -> KeyEngine.dogeAddress(mnemonic, account.index)
                    "DASH" -> KeyEngine.dashAddress(mnemonic, account.index)
                    "ZEC" -> KeyEngine.zecAddress(mnemonic, account.index)
                    else -> ""
                }
            }.toSet()
        }.getOrDefault(emptySet())
        pendingUtxoJournal[plan.txId] = PendingUtxoJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountSats = amountSats,
            feeSats = plan.feeSats,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(plan.feeSats, plan.signedTxHex, plan.txId)
    }

    /** Broadcasts a previously prepared BTC transaction. */
    fun btcBroadcast(signedHex: String, expectedTxId: String, onResult: (Result<String>) -> Unit) =
        utxoBroadcast("BTC", signedHex, expectedTxId, onResult)

    /** R7: broadcasts a previously prepared UTXO transaction. */
    fun utxoBroadcast(
        kind: String,
        signedHex: String,
        expectedTxId: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                    requireSignable("send")
                    val txid = when (kind) {
                        "BTC" -> app.btcService.broadcast(signedHex)
                        "LTC" -> app.ltcService.broadcast(signedHex)
                        "BCH" -> app.bchService.broadcast("bitcoin-cash", signedHex)
                        "DOGE" -> app.dogeService.broadcast(signedHex)
                        "DASH" -> app.dashService.broadcast(signedHex)
                        "ZEC" -> app.bchService.broadcast("zcash", signedHex)
                        else -> throw IllegalStateException("no broadcast endpoint for $kind")
                    }
                    // G30 journal (§7.2/Q2): the confirmed UTXO send,
                    // priced at the spot the app reads; the fee is
                    // the one our own plan chose at prepare time.
                    pendingUtxoJournal.remove(txid)?.let { pending ->
                        runCatching {
                            val chain = if (pending.kind == "BTC") {
                                com.bawa.wallet.nonevm.UtxoChains.BTC
                            } else {
                                com.bawa.wallet.nonevm.UtxoChains.byKind(pending.kind)
                            } ?: return@let
                            val spot = runCatching {
                                com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
                            }.getOrNull()
                            val family = when (pending.kind) {
                                "BTC" -> com.bawa.wallet.accounting.Family.BTC
                                "BCH" -> com.bawa.wallet.accounting.Family.BCH
                                "LTC" -> com.bawa.wallet.accounting.Family.LTC
                                "DOGE" -> com.bawa.wallet.accounting.Family.DOGE
                                "DASH" -> com.bawa.wallet.accounting.Family.DASH
                                "ZEC" -> com.bawa.wallet.accounting.Family.ZEC
                                else -> return@let
                            }
                            val chainId = if (pending.kind == "BTC") {
                                com.bawa.wallet.accounting.AssetKeys.BTC_CHAIN_ID
                            } else {
                                com.bawa.wallet.nonevm.UtxoChains.chainIdFor(pending.kind)
                            }
                            val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                            app.accountingService.recordJournal(
                                com.bawa.wallet.accounting.JournalEvents.send(
                                    account = pending.account,
                                    family = family,
                                    chainId = chainId,
                                    txHash = txid,
                                    timestampMillis = System.currentTimeMillis(),
                                    assetKey = assetKey,
                                    amountRaw = BigInteger.valueOf(pending.amountSats),
                                    unitPriceUsd = spot,
                                    recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                    feeAssetKey = assetKey,
                                    feeAmountRaw = BigInteger.valueOf(pending.feeSats),
                                    feeUsd = spot?.let {
                                        BigDecimal(pending.feeSats)
                                            .scaleByPowerOfTen(-chain.decimals) * it
                                    },
                                )
                            )
                        }
                    }
                    refreshNonEvm()
                    txid
            }
            // DEEP-FIX (DL-239): a failed broadcast never
            // reaches the journal write above — drop the
            // prepare's journal entry instead of leaking it
            // for the process lifetime.
            if (outcome.isFailure) pendingUtxoJournal.remove(expectedTxId)
            onResult(outcome)
        }
    }

    /**
     * PR-6 (plan 4.9): the confirmation count for a broadcast
     * BTC transaction, from the esplora status + tip reads —
     * null whenever the count cannot be derived (an unreadable
     * status, a confirmed tx whose tip read failed). The
     * caller renders BtcConfirmations.line over the result;
     * null renders no line, never a guessed figure.
     */
    suspend fun btcConfirmations(txid: String): Long? = utxoConfirmations("BTC", txid)

    /**
     * R7: the confirmation count for a broadcast UTXO
     * transaction — esplora status + tip for BTC/LTC,
     * BlockCypher's transaction read for DOGE/DASH. BCH has no
     * verified confirmations read in this batch, so it returns
     * null (no line, never a guessed figure — the PR-6 rule).
     */
    suspend fun utxoConfirmations(kind: String, txid: String): Long? = when (kind) {
        "BTC" -> {
            val status = runCatching { app.btcService.txStatus(txid) }.getOrNull() ?: return null
            val tip = runCatching { app.btcService.tipHeight() }.getOrNull()
            com.bawa.wallet.nonevm.BtcConfirmations.count(status, tip)
        }
        "LTC" -> {
            val status = runCatching { app.ltcService.txStatus(txid) }.getOrNull() ?: return null
            val tip = runCatching { app.ltcService.tipHeight() }.getOrNull()
            com.bawa.wallet.nonevm.BtcConfirmations.count(status, tip)
        }
        "DOGE" -> runCatching { app.dogeService.confirmations(txid) }.getOrNull()
        "DASH" -> runCatching { app.dashService.confirmations(txid) }.getOrNull()
        "ZEC" -> app.bchService.confirmations("zcash", txid)
        else -> null
    }

    // ---------- Cosmos (R1, UPSTREAM-DATA Batch 4a) ----------

    /** G30: what a prepared Cosmos spend must journal once its broadcast
     *  confirms — cosmosBroadcast only sees the signed tx, so the plan's
     *  economics wait here keyed by the plan's own tx hash. */
    private data class PendingCosmosJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountBaseUnits: java.math.BigInteger,
        val feeBaseUnits: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingCosmosJournal = mutableMapOf<String, PendingCosmosJournal>()

    /**
     * R1: plans + signs a Cosmos spend for review; returns
     * (feeBaseUnits, signedTxBase64, txHash). The chain's LCD
     * supplies the account number + sequence the SignDoc
     * needs; a chain whose send path is disabled refuses
     * here, before any signing, and the form explains it
     * instead of offering a confirm button.
     */
    suspend fun cosmosPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountBaseUnits: java.math.BigInteger,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.CosmosChains.byKind(kind)
            ?: throw IllegalArgumentException("not a Cosmos kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        // PR-8: the step-up gate sits at prepare — the
        // signing moment for Cosmos chains (broadcast of the
        // prepared tx is the same user action and is not
        // re-gated). Priced at the chain's spot read (the
        // journal's source); an unpriced chain (CACAO) gates
        // as Unpriceable.
        val stepUpSpot = chain.binancePair?.let {
            com.bawa.wallet.nonevm.SpotPrices.usd(it)
        }
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountBaseUnits).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.cosmosServiceByKind.getValue(kind)
        val account = service.account(fromAddress)
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signCosmosTransfer(
                secrets().seedMaterial(), _accountIndex.value, chain, fromAddress, toAddress,
                amountBaseUnits, account.accountNumber, account.sequence,
            )
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.cosmosAddressForKind(
                    mnemonic, accountEntry.index, kind,
                )
            }.toSet()
        }.getOrDefault(emptySet())
        pendingCosmosJournal[plan.txHash] = PendingCosmosJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountBaseUnits = amountBaseUnits,
            feeBaseUnits = plan.feeBaseUnits,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(plan.feeBaseUnits, plan.signedTxBase64, plan.txHash)
    }

    /** R1: broadcasts a previously prepared Cosmos transaction. */
    fun cosmosBroadcast(
        kind: String,
        signedTxBase64: String,
        expectedTxHash: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val service = app.cosmosServiceByKind.getValue(kind)
                val txHash = service.broadcast(signedTxBase64)
                // G30 journal (§7.2/Q2): the confirmed Cosmos
                // send, priced at the spot the app reads; the
                // fee is the one our own plan chose at prepare
                // time. The lookup takes the broadcast's hash
                // first and the prepared hash second — the two
                // are the same hash of the same bytes, and a
                // mismatch journals nothing rather than a wrong
                // entry.
                (pendingCosmosJournal.remove(txHash)
                    ?: pendingCosmosJournal.remove(expectedTxHash))?.let { pending ->
                    runCatching {
                        val chain = com.bawa.wallet.nonevm.CosmosChains.byKind(pending.kind)
                            ?: return@let
                        val spot = runCatching {
                            chain.binancePair?.let {
                                com.bawa.wallet.nonevm.SpotPrices.usd(it)
                            }
                        }.getOrNull()
                        val family = when (pending.kind) {
                            "ATOM" -> com.bawa.wallet.accounting.Family.ATOM
                            "OSMO" -> com.bawa.wallet.accounting.Family.OSMO
                            "TIA" -> com.bawa.wallet.accounting.Family.TIA
                            "INJ" -> com.bawa.wallet.accounting.Family.INJ
                            "SEI" -> com.bawa.wallet.accounting.Family.SEI_COSMOS
                            "RUNE" -> com.bawa.wallet.accounting.Family.RUNE
                            "CACAO" -> com.bawa.wallet.accounting.Family.CACAO
                            "NOBLE" -> com.bawa.wallet.accounting.Family.NOBLE
                            else -> return@let
                        }
                        val chainId = com.bawa.wallet.nonevm.CosmosChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = family,
                                chainId = chainId,
                                txHash = txHash,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountBaseUnits,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeBaseUnits),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeBaseUnits)
                                        .scaleByPowerOfTen(-chain.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txHash
            }
            // DEEP-FIX (DL-239): a failed broadcast never
            // reaches the journal write above — drop the
            // prepare's journal entry instead of leaking it
            // for the process lifetime.
            if (outcome.isFailure) pendingCosmosJournal.remove(expectedTxHash)
            onResult(outcome)
        }
    }

    /**
     * R1: the confirmation count for a broadcast Cosmos
     * transaction, from the LCD tx query + tip reads — null
     * whenever the count cannot be derived. The caller
     * renders BtcConfirmations.line over the result; null
     * renders no line, never a guessed figure (the PR-6 rule).
     */
    suspend fun cosmosConfirmations(kind: String, txHash: String): Long? {
        val service = app.cosmosServiceByKind[kind] ?: return null
        return runCatching { service.confirmations(txHash) }.getOrNull()
    }

    // ---------- Cosmos staking actions (OP-R11-ACTIONS) ----------

    /**
     * A prepared staking action, ready for the review sheet:
     * the signed transaction plus every figure the review
     * shows. [amountBaseUnits] is null only for a claim (the
     * chain pays what accrued; [claimableRaw] is the fresh
     * per-validator read's total, decimal base units).
     */
    data class CosmosStakeReviewUi(
        val kind: String,
        val action: com.bawa.wallet.nonevm.CosmosStakeAction,
        val fromAddress: String,
        val validatorAddress: String?,
        val destinationValidatorAddress: String?,
        val claimValidatorCount: Int,
        val amountBaseUnits: java.math.BigInteger?,
        val claimableRaw: java.math.BigDecimal?,
        val feeBaseUnits: Long,
        val gasLimit: Long,
        val signedTxBase64: String,
        val txHash: String,
    )

    /** What a prepared staking action must journal once its
     *  broadcast is accepted, keyed by the plan's tx hash
     *  (the PendingCosmosJournal discipline, a separate map:
     *  staking is not a send and must never journal as one). */
    private data class PendingCosmosStakeJournal(
        val kind: String,
        val account: String,
        val action: com.bawa.wallet.nonevm.CosmosStakeAction,
        val feeBaseUnits: Long,
        /** Claim only: the claimable total read fresh at
         *  prepare, floored to base units — the REWARD leg. */
        val claimAmountRaw: java.math.BigInteger?,
    )

    private val pendingCosmosStakeJournal =
        mutableMapOf<String, PendingCosmosStakeJournal>()

    /** The current account's Cosmos address for [kind], derived
     *  here so no caller can prepare against another account. */
    private fun cosmosAddressFor(kind: String): String =
        com.bawa.wallet.engine.KeyEngine.cosmosAddressForKind(
            secrets().seedMaterial(), _accountIndex.value, kind,
        )

    /** Bonded validators for the picker (read-only; the service
     *  refuses unsupported kinds before any request). */
    suspend fun cosmosValidators(
        kind: String,
    ): List<com.bawa.wallet.nonevm.CosmosValidator> =
        app.cosmosServiceByKind.getValue(kind).validators()

    /** Claimable rewards per validator, fresh (read-only). */
    suspend fun cosmosRewardsByValidator(
        kind: String,
    ): List<com.bawa.wallet.nonevm.CosmosValidatorReward> =
        app.cosmosServiceByKind.getValue(kind)
            .rewardsByValidator(cosmosAddressFor(kind))

    /** Unbonding entries, fresh (read-only). */
    suspend fun cosmosUnbonding(
        kind: String,
    ): List<com.bawa.wallet.nonevm.CosmosUnbonding> =
        app.cosmosServiceByKind.getValue(kind)
            .unbondingDelegations(cosmosAddressFor(kind))

    /** Re-reads the Positions staking section (after a stake
     *  broadcast settles; the load's own guards apply). */
    fun refreshCosmosStaking() {
        loadCosmosStaking()
    }

    /**
     * OP-R11-ACTIONS: plans + signs a staking action for
     * review, mirroring [cosmosPrepare]'s gate order —
     * [requireSignable] first, [requireStepUp] priced at the
     * action amount (or the claimable total for a claim),
     * Unpriceable when the chain has no spot — then fresh
     * account / balance / bonded reads and the signature on
     * Dispatchers.Default. The one read before the step-up
     * gate is a claim's rewards list: the gate is priced at
     * its total, so the figure must exist first; it is a
     * read, nothing signs before the gate. A
     * CosmosStakeException's message is plain copy already
     * and is rendered as-is by the review.
     */
    suspend fun cosmosStakePrepare(
        kind: String,
        request: com.bawa.wallet.nonevm.CosmosStakeRequest,
    ): CosmosStakeReviewUi {
        requireSignable("stake")
        val chain = com.bawa.wallet.nonevm.CosmosChains.byKind(kind)
            ?: throw IllegalArgumentException("not a Cosmos kind: $kind")
        require(com.bawa.wallet.nonevm.CosmosStakingPolicy.isSupported(chain)) {
            "Staking isn't available for ${chain.symbol} in this wallet."
        }
        val service = app.cosmosServiceByKind.getValue(kind)
        val fromAddress = cosmosAddressFor(kind)
        val claimableRaw = if (
            request.action ==
            com.bawa.wallet.nonevm.CosmosStakeAction.CLAIM_REWARDS
        ) {
            // Priced (and journalled) from the validators the
            // request actually claims, read fresh — a stale
            // section figure never prices the gate.
            val wanted = request.claimValidatorAddresses
                .map { it.trim().lowercase() }.toSet()
            service.rewardsByValidator(fromAddress)
                .filter { it.validatorAddress.trim().lowercase() in wanted }
                .fold(java.math.BigDecimal.ZERO) { acc, r -> acc + r.rawAmount }
        } else {
            null
        }
        if (claimableRaw != null && claimableRaw.signum() <= 0) {
            throw com.bawa.wallet.nonevm.CosmosStakeException(
                "No rewards to claim yet. Rewards appear here once they build up.",
            )
        }
        val pricedRaw = claimableRaw
            ?: request.amountBaseUnits?.let { java.math.BigDecimal(it) }
            ?: java.math.BigDecimal.ZERO
        val stepUpSpot = chain.binancePair?.let {
            com.bawa.wallet.nonevm.SpotPrices.usd(it)
        }
        requireStepUp(
            "stake",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    pricedRaw.movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val account = service.account(fromAddress)
        val balance = service.balanceBaseUnits(fromAddress)
        val bonded = if (
            request.action ==
            com.bawa.wallet.nonevm.CosmosStakeAction.UNDELEGATE ||
            request.action ==
            com.bawa.wallet.nonevm.CosmosStakeAction.REDELEGATE
        ) {
            val source = request.validatorAddress?.trim()?.lowercase()
            service.delegations(fromAddress)
                .firstOrNull { it.validatorAddress.trim().lowercase() == source }
                ?.rawAmount ?: java.math.BigInteger.ZERO
        } else {
            null
        }
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.CosmosStaking.signWithSeed(
                secrets().seedMaterial(), _accountIndex.value, chain,
                fromAddress, request, account.accountNumber,
                account.sequence, balance, bonded,
            )
        }
        pendingCosmosStakeJournal[plan.txHash] = PendingCosmosStakeJournal(
            kind = kind,
            account = fromAddress,
            action = request.action,
            feeBaseUnits = plan.feeBaseUnits,
            claimAmountRaw = claimableRaw?.toBigInteger(),
        )
        return CosmosStakeReviewUi(
            kind = kind,
            action = request.action,
            fromAddress = fromAddress,
            validatorAddress = request.validatorAddress,
            destinationValidatorAddress = request.destinationValidatorAddress,
            claimValidatorCount = request.claimValidatorAddresses.size,
            amountBaseUnits = request.amountBaseUnits,
            claimableRaw = claimableRaw,
            feeBaseUnits = plan.feeBaseUnits,
            gasLimit = plan.gasLimit,
            signedTxBase64 = plan.signedTxBase64,
            txHash = plan.txHash,
        )
    }

    /**
     * OP-R11-ACTIONS: broadcasts a prepared staking action.
     * Journal (§2.6/§2.7): delegate / undelegate / redelegate
     * are stake mechanics — a FEE_ONLY event, never a disposal;
     * a claim is reward income — a REWARD acquisition carrying
     * its fee fields. The send journal is never reused here.
     * On failure the raw node wording rides the Result for the
     * review's Details line; the primary line is
     * CosmosStakingErrors.plain at the call site.
     */
    fun cosmosStakeBroadcast(
        review: CosmosStakeReviewUi,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("stake")
                val service = app.cosmosServiceByKind.getValue(review.kind)
                val txHash = service.broadcast(review.signedTxBase64)
                (pendingCosmosStakeJournal.remove(txHash)
                    ?: pendingCosmosStakeJournal.remove(review.txHash))
                    ?.let { pending ->
                        runCatching {
                            journalCosmosStake(pending, txHash)
                        }
                    }
                refreshNonEvm()
                loadCosmosStaking()
                txHash
            }
            if (outcome.isFailure) {
                pendingCosmosStakeJournal.remove(review.txHash)
            }
            onResult(outcome)
        }
    }

    /** The staking journal write (see [cosmosStakeBroadcast]). */
    private suspend fun journalCosmosStake(
        pending: PendingCosmosStakeJournal,
        txHash: String,
    ) {
        val chain = com.bawa.wallet.nonevm.CosmosChains
            .byKind(pending.kind) ?: return
        val family = cosmosFamilyForKind(pending.kind) ?: return
        val spot = runCatching {
            chain.binancePair?.let {
                com.bawa.wallet.nonevm.SpotPrices.usd(it)
            }
        }.getOrNull()
        val chainId = com.bawa.wallet.nonevm.CosmosChains
            .chainIdFor(pending.kind)
        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
        val feeUsd = spot?.let {
            java.math.BigDecimal(pending.feeBaseUnits)
                .scaleByPowerOfTen(-chain.decimals) * it
        }
        val events = if (
            pending.action ==
            com.bawa.wallet.nonevm.CosmosStakeAction.CLAIM_REWARDS &&
            pending.claimAmountRaw != null &&
            pending.claimAmountRaw.signum() > 0
        ) {
            // REWARD, the JournalEvents.reward shape for this
            // family (that builder is SOL-keyed): recognised at
            // claim, unit cost = market value at recognition,
            // fee fields on the same event.
            com.bawa.wallet.accounting.AccountingEvents
                .assignLegIndexes(
                    listOf(
                        com.bawa.wallet.accounting.AccountingEvent(
                            account = pending.account.lowercase(),
                            family = family,
                            chainId = chainId,
                            txHash = txHash,
                            legIndex = 0,
                            timestampMillis = System.currentTimeMillis(),
                            kind = com.bawa.wallet.accounting
                                .EventKind.REWARD,
                            assetKey = assetKey,
                            amountRaw = pending.claimAmountRaw,
                            unitPriceUsd = spot,
                            priceTier = if (spot != null) {
                                com.bawa.wallet.accounting
                                    .PriceTier.EXACT
                            } else {
                                com.bawa.wallet.accounting
                                    .PriceTier.UNKNOWN
                            },
                            provenance = com.bawa.wallet.accounting
                                .Provenance.JOURNAL,
                            feeAssetKey = assetKey,
                            feeAmountRaw = java.math.BigInteger
                                .valueOf(pending.feeBaseUnits),
                            feeUsd = feeUsd,
                        ),
                    ),
                )
        } else {
            com.bawa.wallet.accounting.JournalEvents.feeOnly(
                account = pending.account,
                family = family,
                chainId = chainId,
                txHash = txHash,
                timestampMillis = System.currentTimeMillis(),
                feeAssetKey = assetKey,
                feeAmountRaw = java.math.BigInteger
                    .valueOf(pending.feeBaseUnits),
                feeUsd = feeUsd,
            )
        }
        app.accountingService.recordJournal(events)
    }

    // ---------- TON (R2) + Tron (R3, UPSTREAM-DATA Batch 4b) ----------

    /** G30: what a prepared TON spend must journal once its broadcast confirms. */
    private data class PendingTonJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountNano: java.math.BigInteger,
        val feeNano: Long,
        val recipientIsOwnAccount: Boolean,
        // OP-TON-CONF: the signed seqno, persisted with the
        // from-address at broadcast for tonConfirmations.
        val sequenceNumber: Long,
    )

    private val pendingTonJournal = mutableMapOf<String, PendingTonJournal>()

    /** G30: what a prepared Tron spend must journal once its broadcast confirms. */
    private data class PendingTronJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountSun: java.math.BigInteger,
        val feeSun: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingTronJournal = mutableMapOf<String, PendingTronJournal>()

    /**
     * R2: plans + signs a TON spend for review; returns
     * (feeNano, signedBocBase64, txHash). The sequence
     * number and balance come from the live reads; the fee
     * is the toncenter estimateFee simulation of the exact
     * signed message, falling back to the documented
     * 0.05-TON pin when the estimate read fails (see
     * TonChains). The prepare refuses when amount + fee
     * exceeds the live balance — the node's rejection is
     * the backstop, not the gate.
     */
    suspend fun tonPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountNano: java.math.BigInteger,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.TonChains.byKind(kind)
            ?: throw IllegalArgumentException("not a TON kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        // PR-8: the step-up gate sits at prepare — the
        // signing moment for TON (broadcast of the prepared
        // BOC is the same user action and is not re-gated).
        // Priced at the chain's spot read (the journal's source).
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountNano).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.tonService
        val sequence = service.seqno(fromAddress)
        val balance = service.balanceNano(fromAddress)
        val expireAt = System.currentTimeMillis() / 1000 +
            com.bawa.wallet.nonevm.TonChains.MESSAGE_TTL_SECONDS
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signTonTransfer(
                secrets().seedMaterial(), _accountIndex.value, toAddress,
                amountNano, sequence, expireAt,
            )
        }
        val feeNano = service.estimateFee(fromAddress, plan.signedBocBase64)
            ?: com.bawa.wallet.nonevm.TonChains.TON_FEE_FALLBACK_NANO
        require(amountNano + java.math.BigInteger.valueOf(feeNano) <= balance) {
            "Insufficient TON balance."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.tonTronAddressForKind(
                    mnemonic, accountEntry.index, kind,
                )
            }.toSet()
        }.getOrDefault(emptySet())
        pendingTonJournal[plan.txHash] = PendingTonJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountNano = amountNano,
            feeNano = feeNano,
            recipientIsOwnAccount = toAddress in ownAddresses,
            sequenceNumber = sequence,
        )
        return Triple(feeNano, plan.signedBocBase64, plan.txHash)
    }

    /** R2: broadcasts a previously prepared TON message. */
    fun tonBroadcast(
        kind: String,
        signedBocBase64: String,
        expectedTxHash: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txHash = app.tonService.broadcast(signedBocBase64, expectedTxHash)
                // G30 journal (§7.2/Q2): the confirmed TON
                // send, priced at the spot the app reads; the
                // fee is the one the prepare read at review
                // time. The lookup takes the broadcast's hash
                // first and the prepared hash second — a
                // mismatch journals nothing rather than a wrong
                // entry.
                (pendingTonJournal.remove(txHash)
                    ?: pendingTonJournal.remove(expectedTxHash))?.let { pending ->
                    persistTonConfirmation(
                        txHash, pending.account, pending.sequenceNumber,
                    )
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.TonChains.TON.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.TonChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.TON,
                                chainId = chainId,
                                txHash = txHash,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountNano,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeNano),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeNano)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.TonChains.TON.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txHash
            }
            // DEEP-FIX (DL-239): a failed broadcast never
            // reaches the journal write above — drop the
            // prepare's journal entry instead of leaking it
            // for the process lifetime.
            if (outcome.isFailure) pendingTonJournal.remove(expectedTxHash)
            onResult(outcome)
        }
    }

    /**
     * OP-TON-CONF: TON has no height-based count, but
     * inclusion is observable (TonConfirmationReader: the
     * indexer's transaction verdict, else the wallet seqno
     * advancing past the signed one). 1 = final, 0 =
     * pending/failed, null = unknown — including a hash with
     * no persisted anchor (broadcast before this wiring, or
     * evicted), which renders no line, never a guess.
     */
    suspend fun tonConfirmations(kind: String, txHash: String): Long? {
        if (kind != "TON") return null
        val anchor = TonConfirmationStore.decode(
            app.prefs.safeGetString(TonConfirmationStore.key(txHash), null),
        ) ?: return null
        return runCatching {
            com.bawa.wallet.nonevm.TonConfirmationReader(app.tonService)
                .status(txHash, anchor.first, anchor.second)
                .confirmations
        }.getOrNull()
    }

    // ---------- TON Jettons (PB-R2) ----------

    /** A prepared Jetton send, ready for review: the signed
     *  message plus every figure the review shows. The
     *  attached TON is refundable excess, never a fee;
     *  [feeNano] is the estimate the journal records. */
    data class TonJettonReviewUi(
        val symbol: String,
        val decimals: Int,
        val masterAddress: String,
        val fromAddress: String,
        val toOwner: String,
        val amountRaw: java.math.BigInteger,
        val attachedNano: Long,
        val feeNano: Long,
        val signedBocBase64: String,
        val txHash: String,
        val sequenceNumber: Long,
    )

    private data class PendingTonJettonJournal(
        val account: String,
        val toOwner: String,
        val masterAddress: String,
        val amountRaw: java.math.BigInteger,
        val feeNano: Long,
        val recipientIsOwnAccount: Boolean,
        val sequenceNumber: Long,
    )

    private val pendingTonJettonJournal =
        mutableMapOf<String, PendingTonJettonJournal>()

    /**
     * PB-R2: plans + signs a Jetton send for review, behind
     * the same gates as [tonPrepare] — [requireSignable]
     * first, [requireStepUp] Unpriceable (a Jetton's fiat
     * value is not a figure this wallet reads, so an enabled
     * step-up is never silently skipped). The Jetton balance
     * and the TON balance are re-read fresh and judged by
     * TonJettonSendPolicy before the signer is touched; the
     * signed plan must name this account as its sender.
     */
    suspend fun tonJettonPrepare(
        fromAddress: String,
        jetton: com.bawa.wallet.nonevm.JettonBalance,
        toOwner: String,
        amountRaw: java.math.BigInteger,
    ): TonJettonReviewUi {
        requireSignable("send")
        require(com.bawa.wallet.nonevm.TonAddress.isValid(toOwner.trim())) {
            "That isn't a valid TON address. Check it and try again."
        }
        requireStepUp("send", StepUpValue.Unpriceable)
        val fresh = if (jetton.masterAddress.isBlank()) {
            null
        } else {
            com.bawa.wallet.nonevm.TonJettons
                .balance(fromAddress, jetton.masterAddress)
        } ?: throw IllegalStateException(
            "This Jetton balance couldn't be verified. Refresh and try again.",
        )
        val tonBalance = runCatching {
            app.tonService.balanceNano(fromAddress)
        }.getOrNull()
        com.bawa.wallet.nonevm.TonJettonSendPolicy
            .refusal(fresh, amountRaw, tonBalance)
            ?.let { throw IllegalArgumentException(it) }
        val sequence = app.tonService.seqno(fromAddress)
        val expireAt = System.currentTimeMillis() / 1000 +
            com.bawa.wallet.nonevm.TonChains.MESSAGE_TTL_SECONDS
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.TonWalletSigner.signJettonTransfer(
                secrets().seedMaterial(), _accountIndex.value,
                com.bawa.wallet.nonevm.TonWalletVersion.V4R2,
                fresh.walletAddress, toOwner.trim(), amountRaw,
                sequence, expireAt,
            )
        }
        check(plan.fromAddress == fromAddress) {
            "TON Jetton plan sender does not match this account"
        }
        val feeNano = app.tonService.estimateFee(fromAddress, plan.signedBocBase64)
            ?: com.bawa.wallet.nonevm.TonChains.TON_FEE_FALLBACK_NANO
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine
                    .tonTronAddressForKind(mnemonic, accountEntry.index, "TON")
            }.toSet()
        }.getOrDefault(emptySet())
        pendingTonJettonJournal[plan.txHash] = PendingTonJettonJournal(
            account = fromAddress,
            toOwner = toOwner.trim(),
            masterAddress = fresh.masterAddress,
            amountRaw = amountRaw,
            feeNano = feeNano,
            recipientIsOwnAccount = toOwner.trim() in ownAddresses,
            sequenceNumber = plan.sequenceNumber,
        )
        return TonJettonReviewUi(
            symbol = fresh.symbol,
            decimals = fresh.decimals,
            masterAddress = fresh.masterAddress,
            fromAddress = fromAddress,
            toOwner = toOwner.trim(),
            amountRaw = amountRaw,
            attachedNano =
                com.bawa.wallet.nonevm.TonWalletSigner.JETTON_ATTACHED_NANO,
            feeNano = feeNano,
            signedBocBase64 = plan.signedBocBase64,
            txHash = plan.txHash,
            sequenceNumber = plan.sequenceNumber,
        )
    }

    /**
     * PB-R2: broadcasts a prepared Jetton send. Journal: a
     * disposal of the Jetton (its own pool, keyed by master —
     * the SPL-mint precedent), unpriced (no Jetton price is
     * read), with the TON fee estimate on the same event.
     * The confirmation anchor persists at broadcast, exactly
     * as the native path.
     */
    fun tonJettonBroadcast(
        review: TonJettonReviewUi,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txHash = app.tonService
                    .broadcast(review.signedBocBase64, review.txHash)
                (pendingTonJettonJournal.remove(txHash)
                    ?: pendingTonJettonJournal.remove(review.txHash))
                    ?.let { pending ->
                        persistTonConfirmation(
                            txHash, pending.account, pending.sequenceNumber,
                        )
                        runCatching {
                            val chainId = com.bawa.wallet.nonevm
                                .TonChains.chainIdFor("TON")
                            val spot = runCatching {
                                com.bawa.wallet.nonevm.SpotPrices.usd(
                                    com.bawa.wallet.nonevm
                                        .TonChains.TON.binancePair,
                                )
                            }.getOrNull()
                            app.accountingService.recordJournal(
                                com.bawa.wallet.accounting
                                    .JournalEvents.send(
                                        account = pending.account,
                                        family = com.bawa.wallet
                                            .accounting.Family.TON,
                                        chainId = chainId,
                                        txHash = txHash,
                                        timestampMillis =
                                            System.currentTimeMillis(),
                                        assetKey = "$chainId:" +
                                            pending.masterAddress,
                                        amountRaw = pending.amountRaw,
                                        unitPriceUsd = null,
                                        recipientIsOwnAccount =
                                            pending.recipientIsOwnAccount,
                                        feeAssetKey = com.bawa.wallet
                                            .accounting.AssetKeys
                                            .utxo(chainId),
                                        feeAmountRaw = java.math.BigInteger
                                            .valueOf(pending.feeNano),
                                        feeUsd = spot?.let {
                                            java.math.BigDecimal(pending.feeNano)
                                                .scaleByPowerOfTen(
                                                    -com.bawa.wallet
                                                        .nonevm.TonChains
                                                        .TON.decimals,
                                                ) * it
                                        },
                                    ),
                            )
                        }
                    }
                refreshNonEvm()
                txHash
            }
            if (outcome.isFailure) {
                pendingTonJettonJournal.remove(review.txHash)
            }
            onResult(outcome)
        }
    }


    // ---------- TON swap (STON.fi, executable-autoroutes) ----------

    data class TonSwapAssetUi(
        val symbol: String,
        val decimals: Int,
        /** Null = native TON. */
        val masterAddress: String?,
        val verified: Boolean,
        val balanceRaw: java.math.BigInteger?,
    ) {
        val isNative: Boolean get() = masterAddress == null
        val stonAddress: String
            get() = masterAddress
                ?: com.bawa.wallet.swap.StonFiClient.TON_ADDRESS
    }

    data class TonSwapReviewUi(
        val offer: TonSwapAssetUi,
        val ask: TonSwapAssetUi,
        val quote: com.bawa.wallet.swap.StonFiClient.Quote,
        val attachedNano: java.math.BigInteger,
        val feeNano: Long,
        val signedBocBase64: String,
        val txHash: String,
        val sequenceNumber: Long,
        val queryId: Long,
        val fromAddress: String,
    )

    suspend fun tonSwapQuote(
        offer: TonSwapAssetUi,
        ask: TonSwapAssetUi,
        amountRaw: java.math.BigInteger,
        slippageBps: Int,
    ): com.bawa.wallet.swap.StonFiClient.Quote {
        val tonSpot = runCatching {
            com.bawa.wallet.nonevm.SpotPrices.usd(
                com.bawa.wallet.nonevm.TonChains.TON.binancePair,
            )
        }.getOrNull()
        return com.bawa.wallet.swap.StonFiClient.simulate(
            com.bawa.wallet.swap.StonFiClient.QuoteRequest(
                offerAddress = offer.stonAddress,
                askAddress = ask.stonAddress,
                units = amountRaw,
                slippageTolerance = java.math.BigDecimal(slippageBps)
                    .movePointLeft(4),
                offerSymbol = offer.symbol,
                askSymbol = ask.symbol,
                askDecimals = ask.decimals,
                askUsdPrice = if (ask.isNative) tonSpot else null,
                tonUsdPrice = tonSpot,
            ),
        )
    }

    /**
     * Signs a STON.fi swap for review behind step-up.
     * Fresh balances, independent ask-wallet read (tonapi),
     * locally built payload, decode-back of body + signed
     * message — all before the review can broadcast.
     */
    suspend fun tonSwapPrepare(
        fromAddress: String,
        offer: TonSwapAssetUi,
        ask: TonSwapAssetUi,
        quote: com.bawa.wallet.swap.StonFiClient.Quote,
    ): TonSwapReviewUi {
        requireSignable("swap")
        requireStepUp("swap", StepUpValue.Unpriceable)
        require(quote.executable) {
            quote.cross.limitation ?: "This STON.fi route can't be executed."
        }
        // Quote freshness: simulate older than 60s re-quotes.
        require(
            System.currentTimeMillis() - quote.fetchedAtMillis <= 60_000,
        ) { "Quote expired. Get a new quote." }
        val tonBalance = runCatching {
            app.tonService.balanceNano(fromAddress)
        }.getOrNull() ?: throw IllegalStateException(
            "TON balance unknown. Refresh and try again.",
        )
        var userOfferWallet: String? = null
        if (offer.isNative) {
            require(tonBalance > quote.cross.fromAmount) {
                "Not enough TON for this swap and its gas."
            }
        } else {
            val fresh = com.bawa.wallet.nonevm.TonJettons
                .balance(fromAddress, offer.masterAddress!!)
                ?: throw IllegalStateException(
                    "This Jetton balance couldn't be verified. Refresh and try again.",
                )
            require(quote.cross.fromAmount <= fresh.balanceRaw) {
                "Amount exceeds your ${offer.symbol} balance."
            }
            userOfferWallet = fresh.walletAddress
        }
        val verifiedAskWallet = if (ask.isNative) {
            null
        } else {
            com.bawa.wallet.nonevm.TonJettons
                .balance(quote.routerAddress, ask.masterAddress!!)
                ?.walletAddress
                ?: throw IllegalStateException(
                    "STON.fi route couldn't be verified. Try again.",
                )
        }
        val queryId = (System.currentTimeMillis() and
            0x3fff_ffff_ffffL) + 1
        val nowSec = System.currentTimeMillis() / 1000
        val plan = com.bawa.wallet.nonevm.TonStonSwap.buildPlan(
            quote = quote,
            ownerAddress = fromAddress,
            offerIsNative = offer.isNative,
            askIsNative = ask.isNative,
            userOfferWallet = userOfferWallet,
            verifiedAskWallet = verifiedAskWallet,
            queryId = queryId,
            nowSec = nowSec,
        )
        require(tonBalance >= plan.attachedNano +
            java.math.BigInteger.valueOf(
                com.bawa.wallet.nonevm.TonChains.TON_FEE_FALLBACK_NANO,
            )) {
            "Not enough TON for this swap and its gas."
        }
        com.bawa.wallet.nonevm.TonStonSwap.verifyBody(
            plan.body, quote, fromAddress, offer.isNative,
            queryId, plan.deadlineSec,
        )
        val sequence = app.tonService.seqno(fromAddress)
        val expireAt = nowSec +
            com.bawa.wallet.nonevm.TonChains.MESSAGE_TTL_SECONDS
        val signed = kotlinx.coroutines.withContext(
            kotlinx.coroutines.Dispatchers.Default,
        ) {
            com.bawa.wallet.nonevm.TonWalletSigner.signCustomBody(
                secrets().seedMaterial(), _accountIndex.value,
                com.bawa.wallet.nonevm.TonWalletVersion.V4R2,
                plan.destAddress, plan.attachedNano,
                plan.bodyBocBase64, sequence, expireAt,
            )
        }
        check(signed.fromAddress == fromAddress) {
            "TON swap plan sender does not match this account"
        }
        com.bawa.wallet.nonevm.TonStonSwap.verifySigned(
            signed.signedBocBase64, fromAddress, plan,
        )
        val feeNano = app.tonService.estimateFee(
            fromAddress, signed.signedBocBase64,
        ) ?: com.bawa.wallet.nonevm.TonChains.TON_FEE_FALLBACK_NANO
        return TonSwapReviewUi(
            offer = offer, ask = ask, quote = quote,
            attachedNano = plan.attachedNano,
            feeNano = feeNano,
            signedBocBase64 = signed.signedBocBase64,
            txHash = signed.txHash,
            sequenceNumber = sequence,
            queryId = queryId,
            fromAddress = fromAddress,
        )
    }

    fun tonSwapBroadcast(
        review: TonSwapReviewUi,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("swap")
                // Seqno freshness: a moved seqno means the
                // signed message can never land as reviewed.
                val currentSeqno = app.tonService.seqno(review.fromAddress)
                require(currentSeqno == review.sequenceNumber) {
                    "Quote expired. Get a new quote."
                }
                val txHash = app.tonService.broadcast(
                    review.signedBocBase64, review.txHash,
                )
                persistTonConfirmation(
                    txHash, review.fromAddress, review.sequenceNumber,
                )
                // Tracked swap record for status polling
                // across process death: hash|router|owner|queryId.
                val key = "ston_swaps"
                val existing = app.prefs.safeGetStringSet(key, emptySet())
                    ?: emptySet()
                val record = listOf(
                    txHash, review.quote.routerAddress,
                    review.fromAddress, review.queryId.toString(),
                ).joinToString("|")
                app.prefs.edit()
                    .putStringSet(key, (existing.toList() + record).takeLast(20).toSet())
                    .apply()
                runCatching {
                    val chainId = com.bawa.wallet.nonevm.TonChains
                        .chainIdFor("TON")
                    fun assetKey(asset: TonSwapAssetUi): String =
                        if (asset.isNative) {
                            com.bawa.wallet.accounting.AssetKeys
                                .utxo(chainId)
                        } else {
                            "$chainId:${asset.masterAddress}"
                        }
                    app.accountingService.recordJournal(
                        com.bawa.wallet.accounting.JournalEvents.swap(
                            account = review.fromAddress,
                            family = com.bawa.wallet.accounting.Family.TON,
                            chainId = chainId,
                            txHash = txHash,
                            timestampMillis = System.currentTimeMillis(),
                            fromAssetKey = assetKey(review.offer),
                            fromAmountRaw = review.quote.cross.fromAmount,
                            fromDecimals = review.offer.decimals,
                            toAssetKey = assetKey(review.ask),
                            toAmountRaw = review.quote.cross.toAmount,
                            toDecimals = review.ask.decimals,
                            fromTotalUsd = null,
                        ),
                    )
                }
                refreshNonEvm()
                txHash
            }
            onResult(outcome)
        }
    }

    suspend fun tonSwapStatus(
        review: TonSwapReviewUi,
    ): com.bawa.wallet.swap.StonFiClient.SwapStatus =
        com.bawa.wallet.swap.StonFiClient.swapStatus(
            review.quote.routerAddress, review.fromAddress,
            review.queryId,
        )

    /** One tracked STON.fi swap persisted at broadcast. */
    data class TonTrackedSwap(
        val hash: String,
        val routerAddress: String,
        val ownerAddress: String,
        val queryId: Long,
    )

    /** Tracked STON.fi swaps across process death
     *  (hash|router|owner|queryId records written at
     *  broadcast). Malformed records are dropped, never
     *  guessed. */
    fun tonTrackedSwaps(): List<TonTrackedSwap> =
        (app.prefs.safeGetStringSet("ston_swaps", emptySet())
            ?: emptySet()).mapNotNull { record ->
            val parts = record.split("|")
            if (parts.size != 4) return@mapNotNull null
            val queryId = parts[3].toLongOrNull()
                ?: return@mapNotNull null
            if (parts[0].isBlank() || parts[1].isBlank() ||
                parts[2].isBlank() || queryId <= 0
            ) {
                return@mapNotNull null
            }
            TonTrackedSwap(parts[0], parts[1], parts[2], queryId)
        }

    /** Poll every tracked STON.fi swap once; failures
     *  read UNKNOWN, never success. */
    suspend fun tonTrackedSwapStatuses():
        Map<String, com.bawa.wallet.swap.StonFiClient.SwapStatus> =
        tonTrackedSwaps().associate { tracked ->
            tracked.hash to runCatching {
                com.bawa.wallet.swap.StonFiClient.swapStatus(
                    tracked.routerAddress, tracked.ownerAddress,
                    tracked.queryId,
                )
            }.getOrDefault(
                com.bawa.wallet.swap.StonFiClient.SwapStatus.UNKNOWN,
            )
        }

    /**
     * OP-TON-CONF: persists a broadcast message's
     * confirmation anchor (from-address + signed seqno) so
     * [tonConfirmations] works after process death. The index
     * is capped; the oldest anchors are evicted with it.
     */
    private fun persistTonConfirmation(
        txHash: String,
        fromAddress: String,
        signedSeqno: Long,
    ) {
        runCatching {
            val existing = app.prefs.safeGetString(
                TonConfirmationStore.INDEX_KEY, null,
            )?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
            val (kept, evicted) =
                TonConfirmationStore.updatedIndex(existing, txHash)
            val editor = app.prefs.edit()
                .putString(
                    TonConfirmationStore.key(txHash),
                    TonConfirmationStore.encode(fromAddress, signedSeqno),
                )
                .putString(TonConfirmationStore.INDEX_KEY, kept.joinToString(","))
            evicted.forEach { editor.remove(TonConfirmationStore.key(it)) }
            editor.apply()
        }
    }

    /**
     * R3: plans + signs a Tron spend for review; returns
     * (feeSun, signedJson, txId). The tip block, balance,
     * bandwidth and chain parameters come from the live
     * reads; the fee is computed from the actual signed
     * transaction's size (see TronFees). The prepare
     * refuses when amount + fee exceeds the live balance.
     */
    suspend fun tronPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountSun: java.math.BigInteger,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.TronChains.byKind(kind)
            ?: throw IllegalArgumentException("not a Tron kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountSun <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) {
            "Amount exceeds the largest TRX transfer this wallet signs."
        }
        // PR-8: the step-up gate sits at prepare — the
        // signing moment for Tron (broadcast of the prepared
        // transaction is the same user action and is not
        // re-gated). Priced at the chain's spot read (the
        // journal's source).
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountSun).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.tronService
        val block = service.nowBlock()
        val balance = service.balanceSun(fromAddress)
        val bandwidth = service.bandwidth(fromAddress)
        val params = service.chainParameters()
        val recipientExists = service.accountExists(toAddress)
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signTronTransfer(
                secrets().seedMaterial(), _accountIndex.value, fromAddress, toAddress,
                amountSun.toLong(), block,
            )
        }
        val units = com.bawa.wallet.nonevm.TronFees.unitsFor(plan.rawDataBytes)
        val feeSun = com.bawa.wallet.nonevm.TronFees.feeSun(
            units, recipientExists, bandwidth, params,
        )
        require(amountSun + java.math.BigInteger.valueOf(feeSun) <= balance) {
            "Insufficient TRX balance."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.tonTronAddressForKind(
                    mnemonic, accountEntry.index, kind,
                )
            }.toSet()
        }.getOrDefault(emptySet())
        pendingTronJournal[plan.txId] = PendingTronJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountSun = amountSun,
            feeSun = feeSun,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(feeSun, plan.signedJson, plan.txId)
    }

    /** R3: broadcasts a previously prepared Tron transaction. */
    fun tronBroadcast(
        kind: String,
        signedJson: String,
        expectedTxId: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txId = app.tronService.broadcast(signedJson, expectedTxId)
                // G30 journal (§7.2/Q2): the confirmed Tron
                // send, priced at the spot the app reads; the
                // fee is the one the prepare computed at review
                // time. The lookup takes the broadcast's id
                // first and the prepared id second — a mismatch
                // journals nothing rather than a wrong entry.
                (pendingTronJournal.remove(txId)
                    ?: pendingTronJournal.remove(expectedTxId))?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.TronChains.TRON.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.TronChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.TRON,
                                chainId = chainId,
                                txHash = txId,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountSun,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeSun),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeSun)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.TronChains.TRON.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txId
            }
            // DEEP-FIX (DL-239): a failed broadcast never
            // reaches the journal write above — drop the
            // prepare's journal entry instead of leaking it
            // for the process lifetime.
            if (outcome.isFailure) pendingTronJournal.remove(expectedTxId)
            onResult(outcome)
        }
    }

    /**
     * R3: the confirmation count for a broadcast Tron
     * transaction, from gettransactioninfobyid + the tip
     * block — null whenever the count cannot be derived.
     * The caller renders BtcConfirmations.line over the
     * result; null renders no line, never a guessed figure
     * (the PR-6 rule).
     */
    suspend fun tronConfirmations(kind: String, txId: String): Long? {
        return runCatching { app.tronService.confirmations(txId) }.getOrNull()
    }

    // ---------- Sui (R4) + Aptos (R5, UPSTREAM-DATA Batch 4c) ----------

    /** G30: what a prepared Sui spend must journal once its broadcast confirms. */
    private data class PendingSuiJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountMist: java.math.BigInteger,
        val feeMist: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingSuiJournal = mutableMapOf<String, PendingSuiJournal>()

    /** G30: what a prepared Aptos spend must journal once its broadcast confirms. */
    private data class PendingAptosJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountOctas: java.math.BigInteger,
        val feeOctas: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingAptosJournal = mutableMapOf<String, PendingAptosJournal>()

    /**
     * R4: plans + signs a Sui spend for review; returns
     * (feeMist, "unsignedTxBase64|signatureBase64",
     * txDigest). The epoch (reference gas price) and Coin
     * objects come from the live GraphQL reads;
     * the fee is the gas-budget cap (see SuiChains) — the
     * network refunds the unspent part, so the review calls
     * it a cap, never an exact figure. The prepare refuses
     * when amount + fee exceeds the live balance, and when
     * the account holds no SUI Coin objects (SIP-58
     * address balance cannot be spent by this build).
     */
    suspend fun suiPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountMist: java.math.BigInteger,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.SuiChains.byKind(kind)
            ?: throw IllegalArgumentException("not a Sui kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountMist <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) {
            "Amount exceeds the largest SUI transfer this wallet signs."
        }
        // PR-8: the step-up gate sits at prepare — the
        // signing moment for Sui (broadcast of the prepared
        // transaction is the same user action and is not
        // re-gated). Priced at the chain's spot read (the
        // journal's source).
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountMist).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.suiService
        val epoch = service.epoch()
        val coins = service.coins(fromAddress)
        val feeMist = com.bawa.wallet.nonevm.SuiChains.GAS_BUDGET_MIST
        // SIP-58: the address-balance policy judges fresh
        // figures before anything signs — total (coin objects
        // + address balance) and the coin-object total the
        // signer can actually spend. Unknown figures refuse
        // as unknown (see suiPolicyFigures); the old
        // coins-non-empty / balance checks are subsumed.
        val (totalBalance, coinObjectTotal) = suiPolicyFigures(fromAddress)
        com.bawa.wallet.nonevm.SuiAddressBalancePolicy.refusal(
            amountMist = amountMist,
            gasBudgetMist = feeMist,
            totalBalanceMist = totalBalance,
            coinObjectTotalMist = coinObjectTotal,
            coinObjectCount = coins.size,
        )?.let { throw IllegalArgumentException(it) }
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signSuiTransfer(
                secrets().seedMaterial(), _accountIndex.value, fromAddress, toAddress,
                amountMist.toLong(), coins, feeMist, epoch.referenceGasPrice,
            )
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.suiAddress(mnemonic, accountEntry.index)
            }.toSet()
        }.getOrDefault(emptySet())
        pendingSuiJournal[plan.txDigest] = PendingSuiJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountMist = amountMist,
            feeMist = feeMist,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        // The Triple's second slot packs the unsigned tx and
        // the signature as "unsignedTx|signature" (base64
        // carries no "|", so the broadcast split is exact).
        return Triple(feeMist, "${plan.unsignedTxBase64}|${plan.signatureBase64}", plan.txDigest)
    }

    /** R4: broadcasts a previously prepared Sui transaction. */
    fun suiBroadcast(
        kind: String,
        packedSigned: String,
        expectedDigest: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val parts = packedSigned.split('|')
                require(parts.size == 2) { "Prepared Sui transaction is malformed." }
                val txDigest = app.suiService.broadcast(parts[0], parts[1], expectedDigest)
                // G30 journal (§7.2/Q2): the confirmed Sui
                // send, priced at the spot the app reads; the
                // fee is the gas-budget cap the prepare showed
                // at review time (the network refunds the
                // unspent part to the gas coin — the exact
                // spend is not journalled). The lookup takes
                // the broadcast's digest first and the
                // prepared digest second — a mismatch journals
                // nothing rather than a wrong entry.
                (pendingSuiJournal.remove(txDigest)
                    ?: pendingSuiJournal.remove(expectedDigest))?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.SuiChains.SUI.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.SuiChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.SUI,
                                chainId = chainId,
                                txHash = txDigest,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountMist,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeMist),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeMist)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.SuiChains.SUI.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txDigest
            }
            // DEEP-FIX (DL-239): a failed broadcast never
            // reaches the journal write above — drop the
            // prepare's journal entry instead of leaking it
            // for the process lifetime.
            if (outcome.isFailure) pendingSuiJournal.remove(expectedDigest)
            onResult(outcome)
        }
    }

    /**
     * R4: the confirmation count for a broadcast Sui
     * transaction, from the tx checkpoint + tip checkpoint
     * — null whenever the count cannot be derived. The
     * caller renders BtcConfirmations.line over the result;
     * null renders no line, never a guessed figure (the
     * PR-6 rule).
     */
    suspend fun suiConfirmations(kind: String, txDigest: String): Long? {
        return runCatching { app.suiService.confirmations(txDigest) }.getOrNull()
    }

    /**
     * SIP-58 caller figures: (total balance, coin-object
     * total) from the fallback JSON-RPC host — suix_getBalance
     * .totalBalance includes the address balance (the GraphQL
     * coinBalance read does not separate the two), and
     * suix_getCoins carries each Coin object's balance for
     * the exact capped input list the signer spends. Either
     * read failing yields null for that figure; the policy
     * then refuses as unknown, never as zero. (This read
     * belongs in SuiService long-term; it lives here because
     * this batch owns the ViewModel, not the service.)
     */
    private suspend fun suiPolicyFigures(
        fromAddress: String,
    ): Pair<java.math.BigInteger?, java.math.BigInteger?> {
        suspend fun rpc(
            method: String,
            paramsJson: String,
        ): kotlinx.serialization.json.JsonElement {
            val body = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"$method\"," +
                "\"params\":$paramsJson}"
            val root = com.bawa.wallet.nonevm.NonEvmHttp.parse(
                com.bawa.wallet.nonevm.NonEvmHttp.postJson(
                    com.bawa.wallet.nonevm.SuiEndpoints.JSON_RPC_FALLBACK,
                    body,
                ),
            ).jsonObject
            root["error"]?.takeIf { it.toString() != "null" }?.let {
                throw IllegalStateException("Sui RPC rejected: $it")
            }
            return root["result"]
                ?: throw IllegalStateException("Sui RPC response carried no result")
        }
        val coinType = com.bawa.wallet.nonevm.SuiChains.SUI_COIN_TYPE
        val total = runCatching {
            com.bawa.wallet.nonevm.SuiParses.parseRpcBalance(
                rpc("suix_getBalance", "[\"$fromAddress\",\"$coinType\"]"),
            )
        }.getOrNull()
        val coinTotal = runCatching {
            suiCoinObjectTotalMist(
                rpc(
                    "suix_getCoins",
                    "[\"$fromAddress\",\"$coinType\",null," +
                        "${com.bawa.wallet.nonevm.SuiChains.MAX_INPUT_COINS}]",
                ),
            )
        }.getOrNull()
        return total to coinTotal
    }

    /**
     * PB-R4: signs a Sui personal message, behind the same
     * gates as every signing path — [requireSignable] first,
     * [requireStepUp] Unpriceable (a message's value is not
     * a figure this wallet can price; the review sheet shows
     * the exact message before this is called). The signer
     * self-verifies before returning.
     */
    suspend fun suiSignMessage(
        message: String,
    ): com.bawa.wallet.nonevm.SuiMessageSigner.SignedMessage {
        requireSignable("sign messages")
        val bytes = message.toByteArray(Charsets.UTF_8)
        require(bytes.isNotEmpty()) { "Enter a message to sign." }
        require(
            bytes.size <=
                com.bawa.wallet.nonevm.SuiMessageSigner.MAX_MESSAGE_BYTES,
        ) { "That message is too long to sign." }
        requireStepUp("sign messages", StepUpValue.Unpriceable)
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.SuiMessageSigner.sign(
                secrets().seedMaterial(), _accountIndex.value, bytes,
            )
        }
    }

    /**
     * R5: plans + signs an Aptos spend for review; returns
     * (feeOctas, submissionJson, localPlanId) — the third
     * slot is a local correlation key only, never a tx
     * hash (the node hash comes from broadcast). The sequence
     * number, balance and gas price come from the live
     * fullnode reads; the fee is the max-gas cap
     * (MAX_GAS_AMOUNT × live gas-unit price) — the network
     * charges only what the transfer uses, so the review
     * calls it a cap, never an exact figure. The prepare
     * refuses when amount + fee exceeds the live balance.
     */
    suspend fun aptosPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountOctas: java.math.BigInteger,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.AptosChains.byKind(kind)
            ?: throw IllegalArgumentException("not an Aptos kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountOctas <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) {
            "Amount exceeds the largest APT transfer this wallet signs."
        }
        // PR-8: the step-up gate sits at prepare — the
        // signing moment for Aptos (broadcast of the
        // prepared transaction is the same user action and
        // is not re-gated). Priced at the chain's spot read
        // (the journal's source).
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountOctas).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.aptosService
        val account = service.account(fromAddress)
        val gasPrice = service.gasPrice()
        require(gasPrice > 0L) { "Aptos gas price read is not usable." }
        val balance = service.balanceOctas(fromAddress)
        val feeOctas = com.bawa.wallet.nonevm.AptosChains.MAX_GAS_AMOUNT * gasPrice
        val expiration = System.currentTimeMillis() / 1000 +
            com.bawa.wallet.nonevm.AptosChains.TX_TTL_SECONDS
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signAptosTransfer(
                secrets().seedMaterial(), _accountIndex.value, fromAddress, toAddress,
                amountOctas.toLong(), account.sequence, 
                com.bawa.wallet.nonevm.AptosChains.MAX_GAS_AMOUNT, gasPrice, expiration,
            )
        }
        require(amountOctas + java.math.BigInteger.valueOf(feeOctas) <= balance) {
            "Insufficient APT balance."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.aptosAddress(mnemonic, accountEntry.index)
            }.toSet()
        }.getOrDefault(emptySet())
        pendingAptosJournal[plan.localPlanId] = PendingAptosJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountOctas = amountOctas,
            feeOctas = feeOctas,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(feeOctas, plan.submissionJson, plan.localPlanId)
    }

    /** R5: broadcasts a previously prepared Aptos transaction. */
    fun aptosBroadcast(
        kind: String,
        submissionJson: String,
        localPlanId: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txHash = app.aptosService.broadcast(submissionJson)
                // G30 journal (§7.2/Q2): the confirmed Aptos
                // send, priced at the spot the app reads; the
                // fee is the max-gas cap the prepare showed at
                // review time (the network charges only what
                // the transfer uses — the exact spend is not
                // journalled). The lookup is by the prepare's
                // localPlanId — the entry is recorded under
                // the node-reported txHash.
                pendingAptosJournal.remove(localPlanId)?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.AptosChains.APTOS.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.AptosChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.APTOS,
                                chainId = chainId,
                                txHash = txHash,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountOctas,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeOctas),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeOctas)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.AptosChains.APTOS.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txHash
            }
            // DEEP-FIX (DL-239): a failed broadcast never
            // reaches the journal write above — drop the
            // prepare's journal entry instead of leaking it
            // for the process lifetime.
            if (outcome.isFailure) pendingAptosJournal.remove(localPlanId)
            onResult(outcome)
        }
    }

    /**
     * R5: the confirmation count for a broadcast Aptos
     * transaction, from the tx version + ledger version —
     * null whenever the count cannot be derived. The caller
     * renders BtcConfirmations.line over the result; null
     * renders no line, never a guessed figure (the PR-6 rule).
     */
    suspend fun aptosConfirmations(kind: String, txHash: String): Long? {
        return runCatching { app.aptosService.confirmations(txHash) }.getOrNull()
    }

    // ---- R6 (UPSTREAM-DATA Batch 4d): XRP, NEAR, XLM, ALGO, DOT, ADA ----

    /** G30: what a prepared XRP spend must journal once its broadcast confirms. */
    private data class PendingXrpJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountDrops: java.math.BigInteger,
        val feeDrops: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingXrpJournal = mutableMapOf<String, PendingXrpJournal>()

    /**
     * R6: plans + signs an XRP spend for review; returns
     * (feeDrops, signedTxHex, txHash). The balance,
     * sequence, ledger index and fee come from the live
     * rippled reads; the fee is the live open-ledger fee
     * floored at 12 drops. The prepare refuses when
     * amount + fee + the 1-XRP account reserve exceeds
     * the live balance (the account must retain its
     * reserve after the send). [destinationTag] is the
     * optional uint32 tag the form collects.
     */
    suspend fun xrpPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountDrops: java.math.BigInteger,
        destinationTag: Long?,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(kind)
            ?: throw IllegalArgumentException("not an R6 singles kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountDrops <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) {
            "Amount exceeds the largest XRP transfer this wallet signs."
        }
        require(destinationTag == null || destinationTag in 0..com.bawa.wallet.nonevm.SinglesFees.XRP_MAX_DESTINATION_TAG) {
            "Destination tag must be a uint32."
        }
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountDrops).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.xrpService
        val account = service.accountInfo(fromAddress)
        val feeInfo = service.fee()
        val feeDrops = maxOf(feeInfo.openLedgerFeeDrops, com.bawa.wallet.nonevm.SinglesFees.XRP_MIN_FEE_DROPS)
        require(account.ledgerIndex < Int.MAX_VALUE - 20) { "XRP ledger index is not usable." }
        val lastLedgerSequence = (account.ledgerIndex + 20).toInt()
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signXrpTransfer(
                secrets().seedMaterial(), _accountIndex.value, fromAddress, toAddress,
                amountDrops.toLong(), destinationTag, feeDrops,
                account.sequence, lastLedgerSequence,
            )
        }
        require(
            amountDrops + java.math.BigInteger.valueOf(feeDrops) +
                java.math.BigInteger.valueOf(com.bawa.wallet.nonevm.SinglesFees.XRP_RESERVE_DROPS) <= account.balanceDrops,
        ) {
            "Insufficient XRP balance — the account must keep its 1 XRP reserve after the send."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.xrpAddress(mnemonic, accountEntry.index)
            }.toSet()
        }.getOrDefault(emptySet())
        pendingXrpJournal[plan.txHash] = PendingXrpJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountDrops = amountDrops,
            feeDrops = feeDrops,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(feeDrops, plan.signedTxHex, plan.txHash)
    }

    /** R6: broadcasts a previously prepared XRP transaction. */
    fun xrpBroadcast(
        kind: String,
        signedTxHex: String,
        expectedHash: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txHash = app.xrpService.broadcast(signedTxHex)
                (pendingXrpJournal.remove(txHash)
                    ?: pendingXrpJournal.remove(expectedHash))?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.SinglesChains.XRP.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.SinglesChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.XRP,
                                chainId = chainId,
                                txHash = txHash,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountDrops,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeDrops),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeDrops)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.SinglesChains.XRP.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txHash
            }
            if (outcome.isFailure) pendingXrpJournal.remove(expectedHash)
            onResult(outcome)
        }
    }

    /**
     * R6: the confirmation count for a broadcast XRP
     * transaction — null whenever the count cannot be
     * derived (the PR-6 rule).
     */
    suspend fun xrpConfirmations(kind: String, txHash: String): Long? {
        return runCatching { app.xrpService.confirmations(txHash) }.getOrNull()
    }

    /** G30: what a prepared NEAR spend must journal once its broadcast confirms. */
    private data class PendingNearJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountYocto: java.math.BigInteger,
        val feeYocto: java.math.BigInteger,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingNearJournal = mutableMapOf<String, PendingNearJournal>()

    /**
     * R6: plans + signs a NEAR spend for review; returns
     * (feeYocto, signedTxBase64, txHash). The balance,
     * nonce, block hash and gas price come from the live
     * RPC reads; the fee is the live gas price × the
     * 10^12-gas transfer cap. The fee is a BigInteger,
     * not a Long: NEAR has 24 decimals, so a fee in
     * yocto overflows a Long (the one place the
     * Triple<Long, …> convention does not hold — the
     * NEAR form carries the BigInteger fee). The prepare
     * refuses when amount + fee exceeds the live balance.
     * The returned hash is the base58 form the RPC
     * reports, so the broadcast's hash matches the
     * journal key exactly.
     */
    suspend fun nearPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountYocto: java.math.BigInteger,
    ): Triple<java.math.BigInteger, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(kind)
            ?: throw IllegalArgumentException("not an R6 singles kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountYocto.bitLength() <= 128) {
            "Amount exceeds the largest NEAR transfer this wallet signs."
        }
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountYocto).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.nearService
        val account = service.viewAccount(fromAddress)
        val pubkey = com.bawa.wallet.engine.KeyEngine.nearPublicKeyBytes(
            secrets().seedMaterial(), _accountIndex.value,
        )
        val accessKey = service.viewAccessKey(
            fromAddress,
            com.bawa.wallet.nonevm.Base58.encode(pubkey),
        )
        val gasPrice = service.gasPrice()
        require(gasPrice.signum() > 0) { "NEAR gas price read is not usable." }
        val feeYocto = gasPrice * java.math.BigInteger.valueOf(
            com.bawa.wallet.nonevm.SinglesFees.NEAR_GAS_FOR_TRANSFER,
        )
        val blockHash = runCatching {
            com.bawa.wallet.nonevm.Base58.decode(accessKey.blockHash)
        }.getOrNull()
        require(blockHash != null && blockHash.size == 32) {
            "NEAR access key carried an unusable block hash."
        }
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signNearTransfer(
                secrets().seedMaterial(), _accountIndex.value, fromAddress, toAddress,
                amountYocto, accessKey.nonce + 1, blockHash,
            )
        }
        require(amountYocto + feeYocto <= account.amountYocto) {
            "Insufficient NEAR balance."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.nearAddress(mnemonic, accountEntry.index)
            }.toSet()
        }.getOrDefault(emptySet())
        val txHashBase58 = com.bawa.wallet.nonevm.Base58.encode(
            com.bawa.wallet.nonevm.SinglesHash.hexToBytes(plan.txHash),
        )
        pendingNearJournal[txHashBase58] = PendingNearJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountYocto = amountYocto,
            feeYocto = feeYocto,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(feeYocto, plan.signedTxBase64, txHashBase58)
    }

    /** R6: broadcasts a previously prepared NEAR transaction. */
    fun nearBroadcast(
        kind: String,
        signedTxBase64: String,
        expectedHash: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txHash = app.nearService.broadcast(signedTxBase64)
                (pendingNearJournal.remove(txHash)
                    ?: pendingNearJournal.remove(expectedHash))?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.SinglesChains.NEAR.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.SinglesChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.NEAR,
                                chainId = chainId,
                                txHash = txHash,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountYocto,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = pending.feeYocto,
                                feeUsd = spot?.let {
                                    java.math.BigDecimal(pending.feeYocto)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.SinglesChains.NEAR.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txHash
            }
            if (outcome.isFailure) pendingNearJournal.remove(expectedHash)
            onResult(outcome)
        }
    }

    /**
     * R6: the confirmation count for a broadcast NEAR
     * transaction — null whenever the count cannot be
     * derived (the PR-6 rule). [senderId] is the
     * account that signed (the tx lookup is keyed on
     * it).
     */
    suspend fun nearConfirmations(kind: String, txHash: String, senderId: String): Long? {
        return runCatching { app.nearService.confirmations(txHash, senderId) }.getOrNull()
    }

    /** G30: what a prepared Stellar spend must journal once its broadcast confirms. */
    private data class PendingStellarJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountStroops: java.math.BigInteger,
        val feeStroops: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingStellarJournal = mutableMapOf<String, PendingStellarJournal>()

    /**
     * R6: plans + signs a Stellar spend for review;
     * returns (feeStroops, signedEnvelopeBase64, txHash).
     * The balance, sequence and base fee come from the
     * live Horizon reads; the fee is the live base fee
     * floored at 100 stroops. The recipient is read
     * first: an absent recipient gets a create-account
     * operation (which needs at least the 1-XLM minimum
     * balance as its starting balance) and a present one
     * gets a payment — the wrong operation is rejected
     * by the network, so a failed recipient read fails
     * the prepare instead of guessing. [memoText] is the
     * optional text memo the form collects. The prepare
     * refuses when amount + fee exceeds the live balance.
     */
    suspend fun stellarPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountStroops: java.math.BigInteger,
        memoText: String?,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(kind)
            ?: throw IllegalArgumentException("not an R6 singles kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountStroops <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) {
            "Amount exceeds the largest XLM transfer this wallet signs."
        }
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountStroops).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.stellarService
        val account = service.account(fromAddress)
        val baseFee = service.baseFeeStroops()
        val feeStroops = maxOf(baseFee, com.bawa.wallet.nonevm.SinglesFees.XLM_MIN_FEE_STROOPS)
        val recipientExists = service.account(toAddress).exists
        if (!recipientExists) {
            require(amountStroops >= java.math.BigInteger.valueOf(com.bawa.wallet.nonevm.SinglesFees.XLM_MIN_BALANCE_STROOPS)) {
                "A new Stellar account needs at least 1 XLM as its starting balance."
            }
        }
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signStellarTransfer(
                secrets().seedMaterial(), _accountIndex.value, fromAddress, toAddress,
                amountStroops.toLong(), memoText, account.sequence, feeStroops.toInt(),
                recipientExists,
            )
        }
        require(amountStroops + java.math.BigInteger.valueOf(feeStroops) <= java.math.BigInteger.valueOf(account.balanceStroops)) {
            "Insufficient XLM balance."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.xlmAddress(mnemonic, accountEntry.index)
            }.toSet()
        }.getOrDefault(emptySet())
        pendingStellarJournal[plan.txHash] = PendingStellarJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountStroops = amountStroops,
            feeStroops = feeStroops,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(feeStroops, plan.signedEnvelopeBase64, plan.txHash)
    }

    /** R6: broadcasts a previously prepared Stellar transaction. */
    fun stellarBroadcast(
        kind: String,
        signedEnvelopeBase64: String,
        expectedHash: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txHash = app.stellarService.broadcast(signedEnvelopeBase64)
                (pendingStellarJournal.remove(txHash)
                    ?: pendingStellarJournal.remove(expectedHash))?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.SinglesChains.XLM.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.SinglesChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.XLM,
                                chainId = chainId,
                                txHash = txHash,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountStroops,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeStroops),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeStroops)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.SinglesChains.XLM.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txHash
            }
            if (outcome.isFailure) pendingStellarJournal.remove(expectedHash)
            onResult(outcome)
        }
    }

    /**
     * R6: the confirmation count for a broadcast Stellar
     * transaction — null whenever the count cannot be
     * derived (the PR-6 rule).
     */
    suspend fun stellarConfirmations(kind: String, txHash: String): Long? {
        return runCatching { app.stellarService.confirmations(txHash) }.getOrNull()
    }

    /** G30: what a prepared Algorand spend must journal once its broadcast confirms. */
    private data class PendingAlgorandJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountMicroAlgos: java.math.BigInteger,
        val feeMicroAlgos: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingAlgorandJournal = mutableMapOf<String, PendingAlgorandJournal>()

    /**
     * R6: plans + signs an Algorand spend for review;
     * returns (feeMicroAlgos, signedTxBase64, txId). The
     * balance, transaction params and genesis come from
     * the live algod reads; the fee is the live min-fee
     * floored at 1000 microAlgos. The recipient is read
     * first: a send to an absent account must carry at
     * least the 100,000-microAlgo minimum balance or
     * the node rejects it, so the prepare refuses below
     * it instead of signing a transaction the node will
     * not accept. The validity window is the live last
     * round + 1000 rounds. The prepare refuses when
     * amount + fee exceeds the live balance.
     */
    suspend fun algorandPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountMicroAlgos: java.math.BigInteger,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(kind)
            ?: throw IllegalArgumentException("not an R6 singles kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountMicroAlgos <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) {
            "Amount exceeds the largest ALGO transfer this wallet signs."
        }
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountMicroAlgos).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.algorandService
        val account = service.account(fromAddress)
        val params = service.txParams()
        val feeMicroAlgos = maxOf(params.minFeeMicroAlgos, com.bawa.wallet.nonevm.SinglesFees.ALGO_MIN_FEE_MICRO)
        val recipientExists = service.account(toAddress).exists
        if (!recipientExists) {
            require(amountMicroAlgos >= java.math.BigInteger.valueOf(com.bawa.wallet.nonevm.SinglesFees.ALGO_MIN_BALANCE_MICRO)) {
                "A new Algorand account needs at least 0.1 ALGO as its first payment."
            }
        }
        val genesisHash = runCatching {
            android.util.Base64.decode(params.genesisHashBase64, android.util.Base64.DEFAULT)
        }.getOrNull()
        require(genesisHash != null && genesisHash.size == 32) {
            "Algorand tx params carried an unusable genesis hash."
        }
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signAlgorandTransfer(
                secrets().seedMaterial(), _accountIndex.value, toAddress,
                amountMicroAlgos.toLong(), params.lastRound, params.lastRound + 1000,
                feeMicroAlgos, genesisHash, params.genesisId,
            )
        }
        require(amountMicroAlgos + java.math.BigInteger.valueOf(feeMicroAlgos) <= java.math.BigInteger.valueOf(account.amountMicroAlgos)) {
            "Insufficient ALGO balance."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.algoAddress(mnemonic, accountEntry.index)
            }.toSet()
        }.getOrDefault(emptySet())
        pendingAlgorandJournal[plan.txId] = PendingAlgorandJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountMicroAlgos = amountMicroAlgos,
            feeMicroAlgos = feeMicroAlgos,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(feeMicroAlgos, plan.signedTxBase64, plan.txId)
    }

    /** R6: broadcasts a previously prepared Algorand transaction. */
    fun algorandBroadcast(
        kind: String,
        signedTxBase64: String,
        expectedHash: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txId = app.algorandService.broadcast(signedTxBase64)
                (pendingAlgorandJournal.remove(txId)
                    ?: pendingAlgorandJournal.remove(expectedHash))?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.SinglesChains.ALGO.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.SinglesChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.ALGO,
                                chainId = chainId,
                                txHash = txId,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountMicroAlgos,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeMicroAlgos),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeMicroAlgos)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.SinglesChains.ALGO.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txId
            }
            if (outcome.isFailure) pendingAlgorandJournal.remove(expectedHash)
            onResult(outcome)
        }
    }

    /**
     * R6: the confirmation count for a broadcast
     * Algorand transaction — null whenever the count
     * cannot be derived (the PR-6 rule).
     */
    suspend fun algorandConfirmations(kind: String, txId: String): Long? {
        return runCatching { app.algorandService.confirmations(txId) }.getOrNull()
    }

    /** G30: what a prepared Polkadot spend must journal once its broadcast confirms. */
    private data class PendingPolkadotJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountPlancks: java.math.BigInteger,
        val feePlancks: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingPolkadotJournal = mutableMapOf<String, PendingPolkadotJournal>()

    /**
     * R6: plans + signs a Polkadot (Asset Hub) spend for
     * review; returns (feePlancks, signedExtrinsicHex,
     * txHash). The runtime, genesis, header and account
     * come from the live Asset Hub RPC reads; the era is
     * mortal over 64 blocks from the live header. The
     * fee is NOT known before signing — it comes from
     * payment_queryInfo on the signed extrinsic, so the
     * sign happens first and the balance gate (amount +
     * fee ≤ free balance) runs after; a failed gate
     * discards the signed extrinsic, which is never
     * broadcast. A transfer to a zero-balance account
     * below the 0.1-DOT existential deposit is refused
     * (the node would reap it). The returned hash is
     * the 0x form the node reports, so the broadcast's
     * hash matches the journal key exactly.
     */
    suspend fun polkadotPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountPlancks: java.math.BigInteger,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(kind)
            ?: throw IllegalArgumentException("not an R6 singles kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountPlancks.bitLength() <= 128) {
            "Amount exceeds the largest DOT transfer this wallet signs."
        }
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountPlancks).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.polkadotService
        val runtime = service.runtimeVersion()
        val genesisHash = service.blockHash(0L)
        val header = service.header()
        val pubkey = com.bawa.wallet.engine.KeyEngine.dotPublicKeyBytes(
            secrets().seedMaterial(), _accountIndex.value,
        )
        val account = service.accountInfo(pubkey)
        val recipientPubkey = com.bawa.wallet.nonevm.Ss58Address.decode(toAddress)?.second
            ?: throw IllegalArgumentException("Not a valid Polkadot address: $toAddress")
        val recipient = service.accountInfo(recipientPubkey)
        if (!recipient.exists) {
            require(amountPlancks >= com.bawa.wallet.nonevm.SinglesFees.DOT_EXISTENTIAL_DEPOSIT) {
                "A new Polkadot account needs at least 0.1 DOT as its first transfer."
            }
        }
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.signPolkadotTransfer(
                secrets().seedMaterial(), _accountIndex.value, toAddress,
                amountPlancks, account.nonce, runtime.specVersion, runtime.transactionVersion,
                com.bawa.wallet.chains.Hex.hexToBytes(header.hash),
                com.bawa.wallet.chains.Hex.hexToBytes(genesisHash),
                header.number, 64L,
            )
        }
        val extrinsicHex = "0x" + plan.signedExtrinsicHex
        val feePlancks = service.queryFee(extrinsicHex)
        require(feePlancks <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) {
            "Polkadot fee estimate is not usable."
        }
        require(amountPlancks + feePlancks <= account.freePlancks) {
            "Insufficient DOT balance."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.dotAddress(mnemonic, accountEntry.index)
            }.toSet()
        }.getOrDefault(emptySet())
        val txHash = "0x" + plan.txHash
        pendingPolkadotJournal[txHash] = PendingPolkadotJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountPlancks = amountPlancks,
            feePlancks = feePlancks.toLong(),
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(feePlancks.toLong(), extrinsicHex, txHash)
    }

    /** R6: broadcasts a previously prepared Polkadot transaction. */
    fun polkadotBroadcast(
        kind: String,
        signedExtrinsicHex: String,
        expectedHash: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txHash = app.polkadotService.broadcast(signedExtrinsicHex)
                (pendingPolkadotJournal.remove(txHash)
                    ?: pendingPolkadotJournal.remove(expectedHash))?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.SinglesChains.DOT.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.SinglesChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.DOT,
                                chainId = chainId,
                                txHash = txHash,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountPlancks,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feePlancks),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feePlancks)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.SinglesChains.DOT.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txHash
            }
            if (outcome.isFailure) pendingPolkadotJournal.remove(expectedHash)
            onResult(outcome)
        }
    }

    /**
     * R6: the confirmation count for a broadcast
     * Polkadot transaction — always null (see
     * PolkadotService: no keyless transaction lookup
     * exists on Asset Hub, so no count can be derived
     * — the PR-6 honest state).
     */
    @Suppress("unused")
    suspend fun polkadotConfirmations(kind: String, txHash: String): Long? = null

    /** G30: what a prepared Cardano spend must journal once its broadcast confirms. */
    private data class PendingCardanoJournal(
        val kind: String,
        val account: String,
        val toAddress: String,
        val amountLovelace: java.math.BigInteger,
        val feeLovelace: Long,
        val recipientIsOwnAccount: Boolean,
    )

    private val pendingCardanoJournal = mutableMapOf<String, PendingCardanoJournal>()

    /**
     * R6: plans + signs a Cardano spend for review;
     * returns (feeLovelace, signedTxHex, txHash). The
     * balance, UTXOs and tip come from the live Koios
     * reads; the fee is the WalletCore plan's fee from
     * the live min-fee parameters, and the TTL is the
     * tip slot + 3600. The prepare refuses when amount
     * + fee exceeds the live balance, and when the
     * amount is below the 1-ADA minimum UTXO. The
     * returned hash is the 0x form Koios reports, so
     * the broadcast's hash matches the journal key
     * exactly.
     */
    suspend fun cardanoPrepare(
        kind: String,
        fromAddress: String,
        toAddress: String,
        amountLovelace: java.math.BigInteger,
    ): Triple<Long, String, String> {
        requireSignable("send")
        val chain = com.bawa.wallet.nonevm.SinglesChains.byKind(kind)
            ?: throw IllegalArgumentException("not an R6 singles kind: $kind")
        require(chain.sendEnabled) {
            "Sending ${chain.symbol} isn't available yet."
        }
        require(amountLovelace <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) {
            "Amount exceeds the largest ADA transfer this wallet signs."
        }
        require(amountLovelace >= java.math.BigInteger.valueOf(com.bawa.wallet.nonevm.SinglesFees.ADA_MIN_UTXO_LOVELACE)) {
            "A Cardano payment must be at least 1 ADA."
        }
        val stepUpSpot = com.bawa.wallet.nonevm.SpotPrices.usd(chain.binancePair)
        requireStepUp(
            "send",
            stepUpSpot?.let { spot ->
                StepUpValue.Priced(
                    java.math.BigDecimal(amountLovelace).movePointLeft(chain.decimals) * spot,
                )
            } ?: StepUpValue.Unpriceable,
        )
        val service = app.cardanoService
        val info = service.addressInfo(fromAddress)
        val utxos = service.addressUtxos(fromAddress)
        val tip = service.tip()
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.bawa.wallet.nonevm.NonEvmSigner.planAndSignCardanoTransfer(
                secrets().seedMaterial(), _accountIndex.value, fromAddress, toAddress,
                amountLovelace.toLong(), utxos, tip.slot + 3600,
            )
        }
        require(amountLovelace + java.math.BigInteger.valueOf(plan.feeLovelace) <= java.math.BigInteger.valueOf(info.balanceLovelace)) {
            "Insufficient ADA balance."
        }
        val ownAddresses = runCatching {
            val mnemonic = secrets().seedMaterial()
            _accounts.value.map { accountEntry ->
                com.bawa.wallet.engine.KeyEngine.adaAddress(mnemonic, accountEntry.index)
            }.toSet()
        }.getOrDefault(emptySet())
        val txHash = "0x" + plan.txId
        pendingCardanoJournal[txHash] = PendingCardanoJournal(
            kind = kind,
            account = fromAddress,
            toAddress = toAddress,
            amountLovelace = amountLovelace,
            feeLovelace = plan.feeLovelace,
            recipientIsOwnAccount = toAddress in ownAddresses,
        )
        return Triple(plan.feeLovelace, plan.signedTxHex, txHash)
    }

    /** R6: broadcasts a previously prepared Cardano transaction. */
    fun cardanoBroadcast(
        kind: String,
        signedTxHex: String,
        expectedHash: String,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                requireSignable("send")
                val txHash = app.cardanoService.broadcast(signedTxHex)
                (pendingCardanoJournal.remove(txHash)
                    ?: pendingCardanoJournal.remove(expectedHash))?.let { pending ->
                    runCatching {
                        val spot = runCatching {
                            com.bawa.wallet.nonevm.SpotPrices.usd(
                                com.bawa.wallet.nonevm.SinglesChains.ADA.binancePair,
                            )
                        }.getOrNull()
                        val chainId = com.bawa.wallet.nonevm.SinglesChains.chainIdFor(pending.kind)
                        val assetKey = com.bawa.wallet.accounting.AssetKeys.utxo(chainId)
                        app.accountingService.recordJournal(
                            com.bawa.wallet.accounting.JournalEvents.send(
                                account = pending.account,
                                family = com.bawa.wallet.accounting.Family.ADA,
                                chainId = chainId,
                                txHash = txHash,
                                timestampMillis = System.currentTimeMillis(),
                                assetKey = assetKey,
                                amountRaw = pending.amountLovelace,
                                unitPriceUsd = spot,
                                recipientIsOwnAccount = pending.recipientIsOwnAccount,
                                feeAssetKey = assetKey,
                                feeAmountRaw = BigInteger.valueOf(pending.feeLovelace),
                                feeUsd = spot?.let {
                                    BigDecimal(pending.feeLovelace)
                                        .scaleByPowerOfTen(-com.bawa.wallet.nonevm.SinglesChains.ADA.decimals) * it
                                },
                            )
                        )
                    }
                }
                refreshNonEvm()
                txHash
            }
            if (outcome.isFailure) pendingCardanoJournal.remove(expectedHash)
            onResult(outcome)
        }
    }

    /**
     * R6: the confirmation count for a broadcast Cardano
     * transaction — null whenever the count cannot be
     * derived (the PR-6 rule).
     */
    suspend fun cardanoConfirmations(kind: String, txHash: String): Long? {
        return runCatching { app.cardanoService.confirmations(txHash) }.getOrNull()
    }

    // ---------- history ----------

    // BUG-028 (code-hunt-2 #26): pending records are scoped
    // to the account that broadcast them; chain-only keys
    // showed phantom pending rows on other accounts.
    private fun pendingScope(): String =
        _address.value?.lowercase() ?: "none"

    /** Records a just-broadcast hash so history shows it as pending. */
    fun notePendingHash(chainId: Long, hash: String) {
        val key = com.bawa.wallet.history.SettleNotificationPolicy.pendingHashesKey(chainId, pendingScope())
        val current = app.prefs.safeGetStringSet(key, emptySet()) ?: emptySet()
        app.prefs.edit().putStringSet(key, current + hash.lowercase()).apply()
        // G18 (GPT-05 §2.2, pending = intents): the intent also
        // carries its broadcast instant, in a parallel StringSet
        // of "hash|millis" per chain, so the feed can say
        // "Submitted 3m ago" and the intent keeps a stable
        // identity across restarts. Pruned alongside the hash
        // set in pruneConfirmedPending.
        val timeKey = "pending_intent_times_${chainId}_${pendingScope()}"
        val times = app.prefs.safeGetStringSet(timeKey, emptySet()) ?: emptySet()
        val kept = times.filter { it.substringBefore('|') != hash.lowercase() }
        app.prefs.edit()
            .putStringSet(timeKey, (kept + "${hash.lowercase()}|${System.currentTimeMillis()}").toSet())
            .apply()
        refreshPendingCount()
        // PR-6 (plan 4.8): a tracked transaction is what the
        // background refresh exists for — schedule it now (the
        // Worker precedent: the worker exists while
        // there is something to check). The shipped worker was
        // defined but never scheduled; this is its first
        // caller. Its settle observer announces a settlement
        // the user isn't watching for. Scheduling is
        // idempotent (UPDATE), so repeat notes cost nothing.
        _address.value?.let { addr ->
            com.bawa.wallet.data.PortfolioRefreshWorker.schedule(app, addr)
        }
    }

    /**
     * RECHECK F3 (CORE-050/146): records a broadcast LI.FI swap
     * for status polling and starts its bounded poll. The
     * record persists beside the pending hashes so a swap that
     * outlives the session is re-polled from Activity/history
     * loads ([pollTrackedLifiSwaps]).
     */
    fun noteLifiSwap(
        chainId: Long,
        hash: String,
        tool: String,
        // Wave3 v2 destination leg; defaults keep the
        // same-chain record shape for same-chain swaps.
        toChainId: Long = chainId,
        toToken: String = "",
        toAmountMin: java.math.BigInteger = java.math.BigInteger.ZERO,
        recipient: String = "",
        provider: String = com.bawa.wallet.swap.SwapQuote.SOURCE_LIFI,
        providerRef: String = "",
    ) {
        val key = "lifi_swaps_$chainId"
        val existing = com.bawa.wallet.swap.LifiStatus.decode(
            chainId, app.prefs.safeGetStringSet(key, emptySet()) ?: emptySet(),
        )
        val tracked = com.bawa.wallet.swap.LifiStatus.Tracked(
            chainId, hash.lowercase(), tool, System.currentTimeMillis(),
            toChainId = toChainId,
            toToken = toToken,
            toAmountMin = toAmountMin,
            recipient = recipient,
            provider = provider,
            providerRef = providerRef,
        )
        _lifiTracked.value = _lifiTracked.value +
            (hash.lowercase() to tracked)
        val kept = com.bawa.wallet.swap.LifiStatus.prune(
            existing, tracked, System.currentTimeMillis(),
        )
        app.prefs.edit()
            .putStringSet(key, kept.map { com.bawa.wallet.swap.LifiStatus.encode(it) }.toSet())
            .apply()
        pollLifiSwap(tracked)
    }

    /** Re-polls every persisted tracked swap that is not terminal. */
    fun pollTrackedLifiSwaps() {
        for (chain in Chain.BUILT_INS) {
            val entries = app.prefs.safeGetStringSet("lifi_swaps_${chain.chainId}", emptySet())
                ?: continue
            com.bawa.wallet.swap.LifiStatus.decode(chain.chainId, entries)
                .forEach { tracked ->
                    _lifiTracked.value = _lifiTracked.value +
                        (tracked.hash.lowercase() to tracked)
                    pollLifiSwap(tracked)
                }
        }
    }

    private fun pollLifiSwap(tracked: com.bawa.wallet.swap.LifiStatus.Tracked) {
        val hashKey = tracked.hash.lowercase()
        if (lifiPollJobs[hashKey]?.isActive == true) return
        if (_lifiSwapStatuses.value[hashKey]?.isTerminal == true) return
        lifiPollJobs[hashKey] = viewModelScope.launch {
            var polls = 0
            var status: com.bawa.wallet.swap.LifiStatus.Status? =
                _lifiSwapStatuses.value[hashKey]
            while (com.bawa.wallet.swap.LifiStatus.Polling.shouldPoll(
                    status, polls, tracked.notedAtMillis, System.currentTimeMillis(),
                    crossChain = tracked.isCrossChain,
                )
            ) {
                if (polls > 0) delay(com.bawa.wallet.swap.LifiStatus.Polling.POLL_MS)
                val read = runCatching {
                    when (tracked.provider) {
                        com.bawa.wallet.swap.SwapQuote.SOURCE_RELAY ->
                            com.bawa.wallet.swap.RelayClient.getStatus(
                                tracked.providerRef,
                                tracked.chainId, tracked.toChainId,
                            )
                        com.bawa.wallet.swap.SwapQuote.SOURCE_GASZIP ->
                            com.bawa.wallet.swap.GasZipClient.getStatus(
                                tracked.hash, tracked.chainId,
                                tracked.toChainId, tracked.recipient,
                            )
                        else -> com.bawa.wallet.swap.LifiClient.getStatus(
                            tracked.hash, tracked.chainId, tracked.toChainId,
                            tracked.tool.takeIf { it.isNotBlank() },
                        )
                    }
                }.getOrNull()
                // A failed read proves nothing: keep the last
                // known status (or absence) and poll on within
                // the bound — never fabricate a state.
                if (read != null) {
                    status = read
                    _lifiSwapStatuses.value = _lifiSwapStatuses.value + (hashKey to read)
                }
                polls++
            }
        }
    }

    // ---------- supersession (W2C1) ----------

    /**
     * Records a broadcast replacement (design §7): the link
     * old → new lands in `supersede_links_<chainId>` and the
     * replacement hash joins the pending record through the
     * ordinary path, so it carries its own broadcast instant.
     * The intent's Activity label keeps the ROOT's instant —
     * [pendingIntentSince] is read through the link chain by
     * the surfaces that render intents.
     */
    fun noteSupersedeLink(
        chainId: Long,
        oldHash: String,
        newHash: String,
        kind: com.bawa.wallet.send.ReplacementKind,
    ) {
        // Error-fix 2026-12-25 (second iteration): account-
        // scoped like the pending record (was chain-only, so
        // links leaked across accounts and wallet replacement).
        val key = "supersede_links_${chainId}_${pendingScope()}"
        val current = app.prefs.safeGetStringSet(key, emptySet()) ?: emptySet()
        val link = com.bawa.wallet.send.SupersedeLink(
            oldHash = oldHash,
            newHash = newHash,
            millis = System.currentTimeMillis(),
            kind = kind,
        )
        app.prefs.edit()
            .putStringSet(key, current + com.bawa.wallet.send.SupersedeLinks.encode(link))
            .apply()
        notePendingHash(chainId, newHash)
    }

    /** The chain's supersession links, parsed from prefs. */
    fun supersedeLinks(chainId: Long): List<com.bawa.wallet.send.SupersedeLink> {
        val scopedKey = "supersede_links_${chainId}_${pendingScope()}"
        var entries = app.prefs.safeGetStringSet(scopedKey, emptySet())
        if (entries.isNullOrEmpty()) {
            // Adopt the pre-scoping record once, under the
            // current account, then remove the unscoped key.
            val legacyKey = "supersede_links_$chainId"
            val legacy = app.prefs.safeGetStringSet(legacyKey, emptySet())
            if (!legacy.isNullOrEmpty()) {
                app.prefs.edit()
                    .putStringSet(scopedKey, legacy)
                    .remove(legacyKey)
                    .apply()
                entries = legacy
            }
        }
        return com.bawa.wallet.send.SupersedeLinks.parse(entries ?: emptySet())
    }

    /** G18: lowercase hash → broadcast instant (millis) for the
     *  chain's still-pending intents. Hashes noted before this
     *  existed simply have no entry — callers render no elapsed
     *  label for them rather than inventing one. */
    fun pendingIntentSince(chainId: Long): Map<String, Long> {
        val times = app.prefs.safeGetStringSet("pending_intent_times_${chainId}_${pendingScope()}", emptySet())
            ?: return emptyMap()
        return times.mapNotNull { entry ->
            val hash = entry.substringBefore('|')
            val millis = entry.substringAfter('|', "").toLongOrNull()
            if (hash.isEmpty() || millis == null) null else hash to millis
        }.toMap()
    }

    /**
     * G4: one finality read for the result screen — the receipt
     * plus the reviewed-payment match (destination, value and
     * calldata read back from the node's own transaction
     * record). Any read failure degrades to "acknowledged, no
     * receipt yet" (PENDING): an unreadable node is never
     * evidence of failure or of confirmation.
     */
    suspend fun readTxFinality(
        chain: Chain,
        hash: String,
        expectedTo: String,
        expectedValue: java.math.BigInteger,
        expectedDataHex: String,
    ): com.bawa.wallet.send.TxObservation {
        val receipt = runCatching { app.sendService.readReceipt(chain, hash) }.getOrNull()
            ?: return com.bawa.wallet.send.TxObservation(hash = hash)
        val tx = runCatching {
            com.bawa.wallet.chains.RpcClient(chain).getTransactionByHash(hash)
        }.getOrNull()
        val matches = tx?.let { obj ->
            fun field(name: String): String? =
                (obj[name] as? kotlinx.serialization.json.JsonPrimitive)?.content
            com.bawa.wallet.send.TxFinalityPolicy.matchesReviewed(
                txTo = field("to"),
                txValue = field("value")?.let {
                    runCatching { com.bawa.wallet.chains.Hex.parseQuantity(it) }.getOrNull()
                },
                txInput = field("input"),
                expectedTo = expectedTo,
                expectedValue = expectedValue,
                expectedDataHex = expectedDataHex,
            )
        }
        return com.bawa.wallet.send.TxObservation(
            hash = hash,
            receiptStatusOk = receipt.statusOk,
            confirmations = receipt.confirmations,
            paymentMatches = matches,
        )
    }

    private fun pendingHashes(chainId: Long): Set<String> =
        app.prefs.safeGetStringSet(com.bawa.wallet.history.SettleNotificationPolicy.pendingHashesKey(chainId, pendingScope()), emptySet()) ?: emptySet()

    private fun pruneConfirmedPending(chainId: Long, items: List<com.bawa.wallet.history.HistoryItem>) {
        val confirmed = items.filter { !it.pending }.map { it.hash.lowercase() }.toSet()
        if (confirmed.isEmpty()) return
        // W2C1 (§7): link-aware pruning — when any hash in a
        // supersession chain produces a receipt, the intent
        // resolves and EVERY hash of the chain leaves the
        // pending sets in the same pass (the winner is in
        // [confirmed] already; the losers join it here). The
        // link records are retained: the Replaced rows render
        // from them.
        val resolved = com.bawa.wallet.send.SupersedeLinks.prunePlan(
            supersedeLinks(chainId), confirmed,
        )
        val gone = confirmed + resolved
        val key = com.bawa.wallet.history.SettleNotificationPolicy.pendingHashesKey(chainId, pendingScope())
        val remaining = pendingHashes(chainId) - gone
        // G18: the intent timestamps prune alongside the hashes.
        val timeKey = "pending_intent_times_${chainId}_${pendingScope()}"
        val times = app.prefs.safeGetStringSet(timeKey, emptySet()) ?: emptySet()
        val keptTimes = times.filter { it.substringBefore('|') !in gone }
        app.prefs.edit()
            .putStringSet(key, remaining)
            .putStringSet(timeKey, keptTimes.toSet())
            .apply()
        refreshPendingCount()
        // Error-fix 2026-12-25: nothing left to check on any
        // chain — stop the background worker instead of
        // letting it run for this account forever.
        if (_pendingCount.value == 0) {
            com.bawa.wallet.data.PortfolioRefreshWorker.cancel(app)
        }
    }

    fun loadHistory(chain: Chain) {
        val addr = _address.value ?: return
        _historyBoundsLabel.value = null
        if (!com.bawa.wallet.history.BlockscoutClient.hasIndexer(chain)) {
            // BUGFIX B4b (WB-16/CORE-293): bounded RPC-log
            // fallback instead of a dead unavailable state.
            // Batch 6: Avalanche/Mantle have an indexer now
            // (Routescan) and take the history path below.
            _historyUnavailable.value = false
            viewModelScope.launch {
                runCatching {
                    com.bawa.wallet.history.RpcLogHistory
                        .fetch(chain, addr)
                }.onSuccess { result ->
                    if (_address.value == addr) {
                        _history.value = result.items
                        _historyBoundsLabel.value = result.boundsLabel
                        _historyUnavailable.value = false
                    }
                }.onFailure {
                    if (_address.value == addr) {
                        _history.value = emptyList()
                        _historyUnavailable.value = true
                    }
                }
            }
            return
        }
        _historyUnavailable.value = false
        viewModelScope.launch {
            // AUD-018: both publishes are guarded by the account
            // this load was for — applyAccountSwitch clears
            // _history, and an in-flight load for the previous
            // account must not land its history afterwards.
            val cachedRows = runCatching { app.historyService.cached(chain, addr, pendingHashes(chain.chainId)) }
                .getOrDefault(emptyList())
            if (_address.value == addr) _history.value = cachedRows
            runCatching { app.historyService.history(chain, addr, pendingHashes(chain.chainId)) }
                .onSuccess {
                    if (_address.value == addr) {
                        _history.value = it
                        pruneConfirmedPending(chain.chainId, it)
                    }
                }.onFailure {
                    // BUG-026: refresh failure is unavailable,
                    // never "No transactions yet".
                    if (_address.value == addr && cachedRows.isEmpty()) {
                        _historyUnavailable.value = true
                    }
                }
        }
    }

    // ---------- wallet activity feed + tx notes (U11) ----------

    /**
     * Per-chain feed sections, always in Chain.BUILT_INS order
     * once a load has run. Custom networks are not in the feed:
     * they carry no Blockscout base by construction (B25), so
     * they could only ever render as permanent unavailable lines.
     */
    private val _activityChains =
        MutableStateFlow<List<com.bawa.wallet.history.ChainFeedSection>>(emptyList())
    val activityChains: StateFlow<List<com.bawa.wallet.history.ChainFeedSection>> =
        _activityChains.asStateFlow()

    /** The current account's tx notes, keyed for row lookup. */
    private val _txNotes =
        MutableStateFlow<Map<com.bawa.wallet.history.TxNoteKey, TxNoteEntity>>(emptyMap())
    val txNotes: StateFlow<Map<com.bawa.wallet.history.TxNoteKey, TxNoteEntity>> =
        _txNotes.asStateFlow()

    private var txNotesJob: Job? = null

    private fun observeTxNotes() {
        val addr = _address.value ?: return
        txNotesJob?.cancel()
        _txNotes.value = emptyMap()
        txNotesJob = viewModelScope.launch {
            // B0-CRASH-HARDENING: same Room-open failure class
            // as observeBalances — plain error state, no crash.
            try {
                app.db.txNoteDao().observeForAccount(addr.lowercase()).collect { rows ->
                    _txNotes.value = rows.associateBy {
                        com.bawa.wallet.history.TxNotes.key(it.chainId, it.txHash)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                noteDatabaseFailure(e)
            }
        }
    }

    /**
     * Loads every built-in chain's history for the feed,
     * independently per chain: a chain with no Blockscout is
     * UNAVAILABLE without any I/O; every other chain publishes
     * its Room cache first, then its refresh — one slow or failing
     * chain never blocks the chains that already loaded. A chain
     * whose refresh fails keeps its cached items as LOADED (the
     * token page's behaviour); FAILED is reserved for a chain
     * with nothing to show.
     */
    fun loadActivity() {
        val addr = _address.value ?: return
        // RECHECK F3: tracked swaps re-poll with the feed.
        pollTrackedLifiSwaps()
        val previous = _activityChains.value.associateBy { it.chain.chainId }
        // BUGFIX B4b (WB-16/CORE-293): chains without
        // Blockscout load through the bounded RPC-log fallback
        // (labelled), not a permanent UNAVAILABLE line.
        _activityChains.value = Chain.ALL.map { chain ->
            com.bawa.wallet.history.ChainFeedSection(
                chain,
                com.bawa.wallet.history.ChainLoadStatus.LOADING,
                previous[chain.chainId]?.items ?: emptyList(),
                previous[chain.chainId]?.boundsLabel,
            )
        }
        Chain.ALL.filter {
            !com.bawa.wallet.history.BlockscoutClient.hasIndexer(it)
        }.forEach { chain ->
            viewModelScope.launch {
                runCatching {
                    com.bawa.wallet.history.RpcLogHistory
                        .fetch(chain, addr)
                }.onSuccess { result ->
                    if (_address.value == addr) {
                        _activityChains.value = _activityChains.value.map {
                            if (it.chain.chainId == chain.chainId) {
                                com.bawa.wallet.history.ChainFeedSection(
                                    chain,
                                    com.bawa.wallet.history
                                        .ChainLoadStatus.LOADED,
                                    result.items,
                                    result.boundsLabel,
                                )
                            } else {
                                it
                            }
                        }
                    }
                }.onFailure {
                    if (_address.value == addr) {
                        _activityChains.value = _activityChains.value.map {
                            if (it.chain.chainId == chain.chainId) {
                                com.bawa.wallet.history.ChainFeedSection(
                                    chain,
                                    com.bawa.wallet.history
                                        .ChainLoadStatus.FAILED,
                                )
                            } else {
                                it
                            }
                        }
                    }
                }
            }
        }
        // WB-12 privacy routing: the Blockscout chains refresh
        // through HistoryService.refreshAll — grouped by
        // (indexer host, account), capped and shuffled — not
        // one launch per chain in registry order. Per-chain
        // publish semantics are kept around the grouped
        // result: Room cache first for every chain, then each
        // chain's refreshed items (cache re-read with pending
        // hashes merged, as history() did), FAILED only where
        // a chain has nothing cached to show.
        val blockscoutChains = Chain.ALL.filter {
            com.bawa.wallet.history.BlockscoutClient.hasIndexer(it)
        }
        viewModelScope.launch {
            fun publish(
                chain: Chain,
                status: com.bawa.wallet.history.ChainLoadStatus,
                items: List<HistoryItem>,
            ) {
                // Account switched mid-load: never publish one
                // account's history into another's feed (the
                // U10 guard). The Room cache write inside
                // HistoryService is keyed by owner and stands.
                if (_address.value != addr) return
                _activityChains.value = _activityChains.value.map { section ->
                    if (section.chain.chainId == chain.chainId) {
                        com.bawa.wallet.history.ChainFeedSection(chain, status, items)
                    } else {
                        section
                    }
                }
            }
            val cachedByChain = blockscoutChains.associate { chain ->
                chain.chainId to runCatching {
                    app.historyService.cached(chain, addr, pendingHashes(chain.chainId))
                }.getOrDefault(emptyList())
            }
            for (chain in blockscoutChains) {
                val cached = cachedByChain[chain.chainId].orEmpty()
                if (cached.isNotEmpty()) {
                    publish(chain, com.bawa.wallet.history.ChainLoadStatus.LOADED, cached)
                }
            }
            val results = try {
                app.historyService.refreshAll(blockscoutChains, addr)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // refreshAll reports per-chain failures in its
                // map; a throw here is the whole grouped read
                // failing — every chain settles as its own
                // failure below, never as empty history.
                blockscoutChains.associate {
                    it.chainId to Result.failure<List<com.bawa.wallet.data.HistoryEntity>>(e)
                }
            }
            for (chain in blockscoutChains) {
                val result = results[chain.chainId]
                if (result != null && result.isSuccess) {
                    val items = runCatching {
                        app.historyService.cached(
                            chain, addr, pendingHashes(chain.chainId),
                        )
                    }.getOrDefault(cachedByChain[chain.chainId].orEmpty())
                    publish(chain, com.bawa.wallet.history.ChainLoadStatus.LOADED, items)
                    // Batch 6: a partial refresh (one leg
                    // unread from every indexer) is labelled
                    // on the feed, never presented complete.
                    if (app.historyService.lastPartialLegs(chain.chainId).isNotEmpty() &&
                        _address.value == addr
                    ) {
                        _activityChains.value = _activityChains.value.map { section ->
                            if (section.chain.chainId == chain.chainId) {
                                section.copy(
                                    boundsLabel = "Some history couldn't be checked yet.",
                                )
                            } else {
                                section
                            }
                        }
                    }
                    pruneConfirmedPending(chain.chainId, items)
                } else if (cachedByChain[chain.chainId].isNullOrEmpty()) {
                    publish(
                        chain,
                        com.bawa.wallet.history.ChainLoadStatus.FAILED,
                        emptyList(),
                    )
                }
            }
        }
    }

    /**
     * Saves (or, when both fields clean to blank, deletes) the
     * current account's note for one transaction. Notes live in
     * Room only — nothing here leaves the device.
     */
    fun saveTxNote(chainId: Long, txHash: String, note: String, category: String) {
        val addr = _address.value ?: return
        val cleanNote = com.bawa.wallet.history.TxNotes.cleanNote(note)
        val cleanCategory = com.bawa.wallet.history.TxNotes.cleanCategory(category)
        viewModelScope.launch {
            if (com.bawa.wallet.history.TxNotes.isEmpty(cleanNote, cleanCategory)) {
                app.db.txNoteDao().delete(addr.lowercase(), chainId, txHash.lowercase())
            } else {
                app.db.txNoteDao().upsert(
                    TxNoteEntity(
                        account = addr.lowercase(),
                        chainId = chainId,
                        txHash = txHash.lowercase(),
                        note = cleanNote,
                        category = cleanCategory,
                        updatedAtMillis = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    // ---------- NFT gallery (B26) ----------

    data class NftUiState(
        val chainId: Long = 1,
        val loading: Boolean = false,
        val unavailable: Boolean = false,
        val error: String? = null,
        val collections: List<com.bawa.wallet.nft.NftCollection> = emptyList(),
        /** AUD-026: the page cap cut this chain's listing
         *  short — the gallery is partial and says so. */
        val truncated: Boolean = false,
        /** Batch4: collections are the disk snapshot, shown
         *  while revalidating ("saved · updating"). */
        val saved: Boolean = false,
        /** Batch4: unavailable but retryable (mint cooldown
         *  / slug rejected) — Retry is offered. No-route
         *  chains stay named unchecked, no fake Retry. */
        val unavailableRetryable: Boolean = false,
        /** Mint-cooldown deadline for the Retry label. */
        val retryAtMs: Long? = null,
    )

    private val _nftState = MutableStateFlow(NftUiState())
    val nftState: StateFlow<NftUiState> = _nftState.asStateFlow()

    /** Per-chain gallery states (U10): the Collectibles segment
     *  reads every chain's state at once (filter chips + counts +
     *  the merged "All" view), where [nftState] above is the one
     *  selected chain's state. Written by the same load path, so
     *  the two can never disagree about a chain. */
    private val _nftByChain = MutableStateFlow<Map<Long, NftUiState>>(emptyMap())
    val nftByChain: StateFlow<Map<Long, NftUiState>> = _nftByChain.asStateFlow()

    /** Memory-only cache, keyed by owner address + chain (B26 spec:
     *  switching accounts must not show another account's NFTs).
     *  AUD-026: the value carries the fetch's truncation flag
     *  alongside the collections, so a cached partial gallery
     *  stays labelled partial. RETEST10H: it also carries the
     *  fetch time — entries older than [NFT_CACHE_TTL_MS] are
     *  published stale-while-revalidate instead of forever
     *  (a transient empty/wrong result used to be sticky for
     *  the whole session). */
    private data class NftCacheEntry(
        val collections: List<com.bawa.wallet.nft.NftCollection>,
        val truncated: Boolean,
        val fetchedAtMs: Long,
    )

    private val nftCache = mutableMapOf<String, NftCacheEntry>()

    /** RETEST10H cache TTL: 5 minutes fresh, then revalidate. */
    private val nftCacheTtlMs: Long = 5 * 60 * 1000L

    // B7-04: a future fetch stamp is stale (ChangeCache rule),
    // so the gallery revalidates instead of staying "fresh".
    private fun nftCacheFresh(entry: NftCacheEntry): Boolean =
        ChangeCache.isFresh(
            entry.fetchedAtMs, System.currentTimeMillis(), nftCacheTtlMs,
        )

    /** RECHECK F1: chains with a gallery read in flight, by
     *  owner+chain key. loadAllNfts had no guard: every segment
     *  re-entry / address re-emission relaunched reads for
     *  chains still loading, republishing `loading` and
     *  pushing settlement out indefinitely. */
    private val nftInFlight = mutableSetOf<String>()

    private fun publishNft(state: NftUiState, mirrorToScreen: Boolean) {
        _nftByChain.value = _nftByChain.value + (state.chainId to state)
        if (mirrorToScreen) _nftState.value = state
    }

    fun loadNfts(chain: Chain) = loadNftChain(chain, mirrorToScreen = true)

    // Batch4: Solana gallery owner. A watch-only EVM account
    // has no Solana address to check (named as such by its
    // absence); a derived account checks its own Solana
    // collectibles via DAS/Magic Eden. Cached per account.
    @Volatile private var solanaNftAddressCache: Pair<String, String?>? = null

    fun nftSolanaAddress(): String? {
        val evm = _address.value ?: return null
        solanaNftAddressCache?.let { (forEvm, sol) ->
            if (forEvm == evm) return sol
        }
        val sol = if (_watching.value != null) {
            null
        } else {
            runCatching {
                com.bawa.wallet.engine.KeyEngine.solAddress(
                    secrets().seedMaterial(), _accountIndex.value,
                )
            }.getOrNull()
        }
        solanaNftAddressCache = evm to sol
        return sol
    }

    private fun nftOwnerStillCurrent(chain: Chain, addr: String): Boolean =
        if (chain.chainId ==
            com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID
        ) {
            nftSolanaAddress() == addr
        } else {
            _address.value?.lowercase() == addr.lowercase()
        }

    /** Batch4 disk first paint: the saved snapshot (complete
     *  or provisional) as a loading state, labelled saved —
     *  cold entry paints holdings immediately and revalidates
     *  behind them instead of skeletonising for the fan-out. */
    private fun nftDiskPaint(chain: Chain, owner: String): NftUiState? {
        val best = runCatching {
            com.bawa.wallet.nft.NftSnapshotStore(app.prefs, owner)
                .loadBest(chain.chainId)
        }.getOrNull() ?: return null
        val (collections, provisional) = best
        if (collections.all { it.items.isEmpty() }) return null
        return NftUiState(
            chainId = chain.chainId,
            loading = true,
            collections = collections,
            truncated = provisional,
            saved = true,
        )
    }

    /**
     * Load every chain's gallery into [nftByChain] (U10
     * segment entry) plus Solana when the account has a
     * Solana address (Batch4). Disk snapshot paints first
     * (saved · updating), memory cache second, then each
     * chain settles incrementally; chains with holdings go
     * first in the fan-out. Mint pre-warm runs alongside.
     */
    fun loadAllNfts() {
        val addr = _address.value ?: return
        viewModelScope.launch {
            runCatching { app.nftService.prewarmOpenSeaKey() }
        }
        val toFetch = mutableListOf<Chain>()
        val priority = mutableSetOf<Long>()
        for (chain in Chain.ALL) {
            val key = "${addr.lowercase()}:${chain.chainId}"
            val cached = nftCache[key]
            val disk = if (cached == null) nftDiskPaint(chain, addr) else null
            if (cached != null &&
                cached.collections.any { it.items.isNotEmpty() }
            ) {
                priority += chain.chainId
            }
            if (disk != null) priority += chain.chainId
            if (com.bawa.wallet.nft.NftService.routeFor(
                    chain, app.nftService.currentSlugs(),
                ).isEmpty()
            ) {
                publishNft(
                    NftUiState(
                        chainId = chain.chainId,
                        unavailable = true,
                        collections = disk?.collections ?: emptyList(),
                        truncated = disk != null,
                        saved = disk != null,
                    ),
                    mirrorToScreen = false,
                )
                continue
            }
            if (cached != null) {
                publishNft(
                    NftUiState(
                        chainId = chain.chainId,
                        collections = cached.collections,
                        truncated = cached.truncated,
                        loading = !nftCacheFresh(cached),
                    ),
                    mirrorToScreen = false,
                )
                if (nftCacheFresh(cached)) continue
            } else if (disk != null) {
                publishNft(disk, mirrorToScreen = false)
            } else {
                publishNft(
                    NftUiState(chainId = chain.chainId, loading = true),
                    mirrorToScreen = false,
                )
            }
            if (!nftInFlight.add(key)) continue
            toFetch += chain
        }
        nftSolanaAddress()?.let { loadSolanaNfts(it) }
        if (toFetch.isEmpty()) return
        viewModelScope.launch {
            try {
                app.nftService.fetchGalleries(
                    toFetch, addr,
                    onChain = { chainId, result ->
                        val chain = toFetch.first { it.chainId == chainId }
                        val key = "${addr.lowercase()}:$chainId"
                        nftInFlight.remove(key)
                        result.onSuccess { gallery ->
                            publishNftGallery(
                                addr, chain, key, gallery,
                                mirrorToScreen = false,
                            )
                        }.onFailure { e ->
                            publishNftFailure(
                                addr, chain, e, mirrorToScreen = false,
                            )
                        }
                    },
                    onPage = { chainId, page ->
                        val chain = toFetch.first { it.chainId == chainId }
                        publishNftPartialPage(addr, chain, page)
                    },
                    priorityChainIds = priority,
                )
            } finally {
                for (chain in toFetch) {
                    nftInFlight.remove("${addr.lowercase()}:${chain.chainId}")
                }
            }
        }
    }

    /** Batch4 Solana leg load: same cache/disk/incremental
     *  publish discipline as an EVM chain. */
    private fun loadSolanaNfts(solAddr: String) {
        val chain = com.bawa.wallet.nft.NftService.SOLANA_CHAIN
        val key = "$solAddr:${chain.chainId}"
        val cached = nftCache[key]
        if (cached != null) {
            publishNft(
                NftUiState(
                    chainId = chain.chainId,
                    collections = cached.collections,
                    truncated = cached.truncated,
                    loading = !nftCacheFresh(cached),
                ),
                mirrorToScreen = false,
            )
            if (nftCacheFresh(cached)) return
        } else {
            publishNft(
                nftDiskPaint(chain, solAddr)
                    ?: NftUiState(chainId = chain.chainId, loading = true),
                mirrorToScreen = false,
            )
        }
        if (!nftInFlight.add(key)) return
        viewModelScope.launch {
            try {
                LoadDeadlinePolicy.bounded(
                    com.bawa.wallet.nft.NftService.OUTER_DEADLINE_MS,
                ) {
                    app.nftService.fetchSolanaGallery(solAddr) { page ->
                        publishNftPartialPage(solAddr, chain, page)
                    }
                }.onSuccess { gallery ->
                    publishNftGallery(
                        solAddr, chain, key, gallery,
                        mirrorToScreen = false,
                    )
                }.onFailure { e ->
                    publishNftFailure(
                        solAddr, chain, e, mirrorToScreen = false,
                    )
                }
            } finally {
                nftInFlight.remove(key)
            }
        }
    }

    /**
     * V4 pull-to-refresh + Batch4: dropping the memory cache
     * re-reads every chain; disk holdings stay painted
     * (saved · updating) while it runs. During a mint
     * cooldown the partial line says so and Retry is offered
     * on the unavailable chains — a pull is never a silent
     * no-op.
     */
    fun refreshNfts() {
        val addr = _address.value ?: return
        nftCache.keys.removeAll { it.startsWith(addr.lowercase() + ":") }
        nftSolanaAddress()?.let { sol ->
            nftCache.keys.removeAll { it.startsWith("$sol:") }
        }
        loadAllNfts()
    }

    /** One chain's fetched gallery: cache it (owner-keyed),
     *  persist the disk snapshot (complete or provisional),
     *  then publish unless the account switched mid-load. */
    private fun publishNftGallery(
        addr: String,
        chain: Chain,
        key: String,
        gallery: com.bawa.wallet.nft.NftGallery,
        mirrorToScreen: Boolean,
    ) {
        val grouped = com.bawa.wallet.nft.NftService.group(gallery.items)
        nftCache[key] = NftCacheEntry(grouped, gallery.truncated, System.currentTimeMillis())
        runCatching {
            val store = com.bawa.wallet.nft.NftSnapshotStore(app.prefs, addr)
            if (gallery.truncated) {
                store.saveProvisional(chain.chainId, grouped)
            } else {
                store.save(chain.chainId, grouped, complete = true)
            }
        }
        if (nftOwnerStillCurrent(chain, addr)) {
            val loaded = NftUiState(
                chainId = chain.chainId, collections = grouped,
                truncated = gallery.truncated,
            )
            _nftByChain.update { it + (chain.chainId to loaded) }
            if (mirrorToScreen && _nftState.value.chainId == chain.chainId) {
                _nftState.value = loaded
            }
        }
    }

    /** Progressive page publish: merged pages paint while
     *  legs still race. A page never shrinks or degrades
     *  what is shown (disk named art is not replaced by a
     *  larger placeholder page; enriched/named upgrades of
     *  the same set always paint). */
    private fun publishNftPartialPage(
        addr: String,
        chain: Chain,
        page: com.bawa.wallet.nft.NftGallery,
    ) {
        if (!nftOwnerStillCurrent(chain, addr)) return
        if ("${addr.lowercase()}:${chain.chainId}" !in nftInFlight &&
            "$addr:${chain.chainId}" !in nftInFlight
        ) {
            return
        }
        if (page.items.isEmpty()) return
        val shownItems = _nftByChain.value[chain.chainId]
            ?.collections?.flatMap { it.items } ?: emptyList()
        fun qualityCount(items: List<com.bawa.wallet.nft.NftItem>) =
            items.count {
                com.bawa.wallet.nft.NftService.itemQuality(it) >= 3
            }
        val pageQuality = qualityCount(page.items)
        val shownQuality = qualityCount(shownItems)
        if (pageQuality < shownQuality) return
        if (pageQuality == shownQuality &&
            page.items.size < shownItems.size
        ) {
            return
        }
        val state = NftUiState(
            chainId = chain.chainId,
            loading = true,
            collections = com.bawa.wallet.nft.NftService.group(page.items),
            truncated = true,
        )
        _nftByChain.update { it + (chain.chainId to state) }
    }

    /** One chain's failed gallery read. Unavailable chains
     *  that HAVE a route (mint cooldown, slug 400) are
     *  retryable and carry the cooldown deadline; no-route
     *  chains are named unchecked with no fake Retry.
     *  Shown/cached/disk holdings stay visible. */
    private fun publishNftFailure(
        addr: String,
        chain: Chain,
        e: Throwable,
        mirrorToScreen: Boolean,
    ) {
        if (nftOwnerStillCurrent(chain, addr)) {
            val cached = nftCache["${addr.lowercase()}:${chain.chainId}"]
                ?: nftCache["$addr:${chain.chainId}"]
            val shown = _nftByChain.value[chain.chainId]?.collections
                ?: emptyList()
            val disk = if (shown.isEmpty() && cached == null) {
                nftDiskPaint(chain, addr)?.collections
            } else {
                null
            }
            val keepShown = com.bawa.wallet.nft.NftService
                .keepShownOnFailure(
                    shown.sumOf { it.items.size },
                    cached?.collections?.sumOf { it.items.size } ?: 0,
                )
            val collections = when {
                keepShown -> shown
                cached != null -> cached.collections
                else -> disk ?: emptyList()
            }
            val failed = if (e is com.bawa.wallet.nft.NftUnavailableException) {
                val cooldown =
                    e as? com.bawa.wallet.nft.NftMintCooldownException
                NftUiState(
                    chainId = chain.chainId,
                    unavailable = true,
                    unavailableRetryable = cooldown != null ||
                        com.bawa.wallet.nft.NftService.routeFor(
                            chain, app.nftService.currentSlugs(),
                        ).isNotEmpty(),
                    retryAtMs = cooldown?.untilMs,
                    collections = collections,
                    truncated = true,
                    saved = disk != null && collections === disk,
                )
            } else {
                NftUiState(
                    chainId = chain.chainId,
                    error = CleanErrors.line(e, CleanErrors.Context.LOAD, app.getString(com.bawa.wallet.R.string.clean_subject_collectibles)).resolve(app),
                    collections = collections,
                    truncated = if (keepShown) true
                        else cached?.truncated ?: (disk != null),
                    saved = disk != null && collections === disk,
                )
            }
            _nftByChain.update { it + (chain.chainId to failed) }
            if (mirrorToScreen && _nftState.value.chainId == chain.chainId) {
                _nftState.value = failed
            }
        }
    }

    private fun loadNftChain(chain: Chain, mirrorToScreen: Boolean) {
        if (chain.chainId ==
            com.bawa.wallet.nft.NftService.SOLANA_CHAIN_ID
        ) {
            nftSolanaAddress()?.let { sol ->
                // Retry path: drop stale cache so the leg re-reads.
                nftCache.remove("$sol:${chain.chainId}")
                loadSolanaNfts(sol)
            }
            return
        }
        val addr = _address.value ?: return
        if (com.bawa.wallet.nft.NftService.routeFor(
                chain, app.nftService.currentSlugs(),
            ).isEmpty()
        ) {
            publishNft(
                NftUiState(chainId = chain.chainId, unavailable = true),
                mirrorToScreen,
            )
            return
        }
        val key = "${addr.lowercase()}:${chain.chainId}"
        val cached = nftCache[key]
        if (cached != null) {
            publishNft(
                NftUiState(
                    chainId = chain.chainId,
                    collections = cached.collections,
                    truncated = cached.truncated,
                    loading = !nftCacheFresh(cached),
                ),
                mirrorToScreen,
            )
            if (nftCacheFresh(cached)) return
        }
        if (!nftInFlight.add(key)) return
        if (cached == null) {
            publishNft(
                nftDiskPaint(chain, addr)
                    ?: NftUiState(chainId = chain.chainId, loading = true),
                mirrorToScreen,
            )
        }
        viewModelScope.launch {
            try {
                LoadDeadlinePolicy.bounded(
                    com.bawa.wallet.nft.NftService.OUTER_DEADLINE_MS,
                ) {
                    app.nftService.fetchGallery(chain, addr) { page ->
                        publishNftPartialPage(addr, chain, page)
                    }
                }
                    .onSuccess { gallery ->
                        publishNftGallery(addr, chain, key, gallery, mirrorToScreen)
                    }
                    .onFailure { e ->
                        publishNftFailure(addr, chain, e, mirrorToScreen)
                    }
            } finally {
                nftInFlight.remove(key)
            }
        }
    }

    sealed interface NftTransferState {
        data object Idle : NftTransferState
        data object Working : NftTransferState

        /**
         * G4: a broadcast transfer, carried into the shared
         * result screen — the recipient as entered, and the
         * reviewed intent's match fields (contract + calldata).
         */
        data class Done(
            val txHash: String,
            val recipient: String,
            val expectedTo: String,
            val expectedDataHex: String,
            val startedAtMillis: Long,
        ) : NftTransferState
        data class Failed(val reason: String) : NftTransferState
    }

    private val _nftTransfer = MutableStateFlow<NftTransferState>(NftTransferState.Idle)
    val nftTransfer: StateFlow<NftTransferState> = _nftTransfer.asStateFlow()

    fun resetNftTransfer() {
        _nftTransfer.value = NftTransferState.Idle
    }

    /**
     * Collectible transfer through the production send pipeline
     * (simulation, sufficiency, post-sign verification all apply).
     * BUGFIX B2 (CORE-315): ERC-1155 joins ERC-721 — [amount]
     * copies (721 ignores it; the detail screen only offers
     * the copies field for 1155). Any other standard is
     * refused here in plain words, not just in a comment.
     */
    fun transferNft(
        chain: Chain,
        item: com.bawa.wallet.nft.NftItem,
        to: String,
        amount: java.math.BigInteger = java.math.BigInteger.ONE,
    ) {
        val from = _address.value ?: return
        if (!item.isSendable) {
            _nftTransfer.value = NftTransferState.Failed(
                "Sending ${item.tokenType ?: "this type of"} collectibles " +
                    "isn't supported — viewing only.",
            )
            return
        }
        if (item.isErc1155 && amount.signum() <= 0) {
            _nftTransfer.value = NftTransferState.Failed(
                "Enter how many copies to send — at least 1.",
            )
            return
        }
        // G31: watch mode refuses here (and again at the
        // signer funnel inside execute) — the Failed state
        // carries the plain explanation.
        try {
            requireSignable("send")
        } catch (e: WatchOnlyAccountException) {
            _nftTransfer.value = NftTransferState.Failed(
                e.message ?: "Watch-only account — this account can't sign.",
            )
            return
        } catch (e: DeviceTrustBlockedException) {
            // S6-2: the funnel's device-trust refusal lands in
            // the same Failed state, explanation intact.
            _nftTransfer.value = NftTransferState.Failed(
                e.message ?: "Signing is blocked on this device.",
            )
            return
        }
        _nftTransfer.value = NftTransferState.Working
        // The exact calldata the pipeline will sign — computed
        // once, carried into the result state for the G4 match.
        val data = try {
            com.bawa.wallet.nft.NftTransfer
                .transferData(item, from, to.trim(), amount)
        } catch (e: IllegalArgumentException) {
            _nftTransfer.value = NftTransferState.Failed(
                e.message ?: "This collectible can't be sent.",
            )
            return
        }
        viewModelScope.launch {
            runCatching {
                val intent = app.sendService.prepare(
                    chain, from, item.contract, java.math.BigInteger.ZERO, data,
                )
                app.sendService.execute(chain, intent, currentSigner())
            }.onSuccess { hash ->
                notePendingHash(chain.chainId, hash)
                _nftTransfer.value = NftTransferState.Done(
                    txHash = hash,
                    recipient = to.trim(),
                    expectedTo = item.contract,
                    expectedDataHex = com.bawa.wallet.chains.Hex.bytesToHex(data),
                    startedAtMillis = System.currentTimeMillis(),
                )
                nftCache.remove("${from.lowercase()}:${chain.chainId}")
            }.onFailure { e ->
                _nftTransfer.value = NftTransferState.Failed(
                com.bawa.wallet.send.SendErrorPresentation.broadcastLine(e.message, "ETH").resolve(app),
            )
            }
        }
    }

    // ---------- contacts + address book (G28) ----------

    /**
     * The contacts, as pages consume them. [_addressBook] stays
     * the derived legacy view (one name+address pair per contact
     * address, [ContactShaping.deriveAddressBook]) so the Send
     * picker, the poisoning corpus, Activity's contact names and
     * global search read exactly what they read before pages
     * existed — the defence semantics ride on that list.
     */
    private val _contacts = MutableStateFlow<List<ContactRecord>>(emptyList())
    val contacts: StateFlow<List<ContactRecord>> = _contacts.asStateFlow()

    private suspend fun loadContacts() {
        val dao = app.db.contactDao()
        val addressesByContact = dao.allAddresses().groupBy { it.contactId }
        val records = dao.allContacts().map { contact ->
            ContactRecord(
                id = contact.id,
                name = contact.name,
                note = contact.note,
                addresses = (addressesByContact[contact.id] ?: emptyList()).map {
                    ContactAddressRecord(it.address, it.chainId)
                },
            )
        }
        _contacts.value = records
        _addressBook.value = ContactShaping.deriveAddressBook(records)
    }

    private suspend fun loadAddressBook() = loadContacts()

    /** Removes [address] from its contact; a contact left with
     *  no addresses is deleted with it (an empty contact is a
     *  leftover, not a person). */
    private suspend fun detachAddress(dao: ContactDao, address: String, keepContactId: Long? = null) {
        // AUD-044: an address can sit on more than one contact
        // (no uniqueness rule in the schema — adding one is a
        // migration, out of Low scope). Detaching only the
        // first owner left the duplicate behind, so the
        // "address lives on exactly one contact" rule the
        // writers document was not actually kept. Detach from
        // every owner except the keeper, pruning contacts the
        // detach empties.
        for (ownerId in dao.contactIdsForAddress(address)) {
            if (ownerId == keepContactId) continue
            dao.deleteAddress(ownerId, address)
            if (dao.addressCount(ownerId) == 0) dao.deleteContact(ownerId)
        }
    }

    /**
     * The Settings add form's write, semantics preserved from
     * the legacy book: the (name, address) pair lands on the
     * contact with that exact name (created if needed), and an
     * address that lived elsewhere moves — the legacy table's
     * address PRIMARY KEY made an address globally unique, and
     * the contact model keeps that rule.
     */
    fun saveAddressBookEntry(name: String, address: String) {
        val cleanName = ContactShaping.cleanName(name)
        val cleanAddress = address.trim().lowercase()
        if (cleanName.isBlank() ||
            !com.bawa.wallet.qr.AddressValidation.isValidEvmAddress(cleanAddress)
        ) return
        viewModelScope.launch {
            val dao = app.db.contactDao()
            detachAddress(dao, cleanAddress)
            val targetId = dao.allContacts().firstOrNull { it.name == cleanName }?.id
                ?: dao.insertContact(
                    ContactEntity(
                        name = cleanName,
                        note = "",
                        createdAtMillis = System.currentTimeMillis(),
                    ),
                )
            dao.upsertAddress(ContactAddressEntity(targetId, cleanAddress, null))
            loadContacts()
        }
    }

    fun deleteAddressBookEntry(address: String) {
        viewModelScope.launch {
            detachAddress(app.db.contactDao(), address.trim().lowercase())
            loadContacts()
        }
    }

    /**
     * The contact page editor's save: creates or updates one
     * contact and replaces its address set with [addresses]
     * (address to optional chain scope; null = all EVM chains).
     * Invalid addresses are refused, duplicates collapse, and
     * an address belonging to another contact moves here — the
     * global-uniqueness rule again. A save with no valid address
     * or a blank name changes nothing: a contact must be
     * reachable to exist.
     */
    fun saveContact(
        contactId: Long?,
        name: String,
        note: String,
        addresses: List<Pair<String, Long?>>,
    ) {
        val cleanName = ContactShaping.cleanName(name)
        val cleanAddresses = addresses
            .map { (raw, chainId) -> raw.trim().lowercase() to chainId }
            .filter { (address, _) ->
                com.bawa.wallet.qr.AddressValidation.isValidEvmAddress(address)
            }
            .distinctBy { it.first }
        if (cleanName.isBlank() || cleanAddresses.isEmpty()) return
        viewModelScope.launch {
            val dao = app.db.contactDao()
            val cleanNote = ContactShaping.cleanNote(note)
            val id = if (contactId != null) {
                dao.updateContact(contactId, cleanName, cleanNote)
                contactId
            } else {
                dao.insertContact(
                    ContactEntity(
                        name = cleanName,
                        note = cleanNote,
                        createdAtMillis = System.currentTimeMillis(),
                    ),
                )
            }
            for ((address, _) in cleanAddresses) {
                detachAddress(dao, address, keepContactId = id)
            }
            dao.deleteAddressesFor(id)
            for ((address, chainId) in cleanAddresses) {
                dao.upsertAddress(ContactAddressEntity(id, address, chainId))
            }
            loadContacts()
        }
    }

    fun deleteContact(contactId: Long) {
        viewModelScope.launch {
            val dao = app.db.contactDao()
            dao.deleteAddressesFor(contactId)
            dao.deleteContact(contactId)
            loadContacts()
        }
    }

    // ---------- misc ----------

    // ---------- global search (G27) ----------

    /**
     * Search recents: token keys the user selected from global
     * search, most recent first. The store only accepts token
     * keys, so a raw address query can never be persisted.
     */
    private val searchRecentsStore by lazy { SearchRecentsStore(app.prefs) }
    private val _searchRecents = MutableStateFlow<List<String>>(emptyList())
    val searchRecents: StateFlow<List<String>> = _searchRecents.asStateFlow()

    private fun loadSearchRecents() {
        _searchRecents.value = searchRecentsStore.keys()
    }

    fun recordSearchRecent(key: String) {
        _searchRecents.value = searchRecentsStore.record(key)
    }

    fun removeSearchRecent(key: String) {
        _searchRecents.value = searchRecentsStore.remove(key)
    }

    fun clearSearchRecents() {
        _searchRecents.value = searchRecentsStore.clear()
    }

    /** The market section's state for one settled query. */
    sealed interface MarketSearchState {
        data object Idle : MarketSearchState
        data class Loading(val query: String) : MarketSearchState
        data class Results(
            val query: String,
            val candidates: List<com.bawa.wallet.market.MarketTokenCandidate>,
            // Batch 1: some sources didn't answer — results
            // are real but partial; UI shows the note + Retry
            // instead of presenting them as complete.
            val partialFailure: Boolean = false,
        ) : MarketSearchState
        data class Failed(val query: String) : MarketSearchState
    }

    private val _marketSearch =
        MutableStateFlow<MarketSearchState>(MarketSearchState.Idle)
    val marketSearch: StateFlow<MarketSearchState> = _marketSearch.asStateFlow()
    private var marketSearchSeq = 0
    private var marketSearchJob: Job? = null

    // PEPE search fix: settled results (empty included —
    // both sources answered) cache for 60 s, matching the
    // providers' own Cache-Control; failures never cache,
    // so Retry always re-hits. Keyed case-insensitively on
    // the normalised query ("$PEPE" == "pepe" == "PEPE").
    private val marketSearchCache =
        com.bawa.wallet.market.SettledQueryCache<
            List<com.bawa.wallet.market.MarketTokenCandidate>
            >()

    /**
     * The market search global search makes for a SETTLED
     * query (the UI debounces; an exact address paste never
     * reaches here — it resolves locally). PEPE search fix:
     * the query is normalised ("$PEPE" searches as "PEPE"),
     * the previous search job is CANCELLED (not merely
     * ignored — a queued/superseded leg stops instead of
     * running to completion for a dead query), a sequence
     * number still drops any stale
     * completion, and a fresh settled result serves from
     * the 60 s cache. Failure stays [MarketSearchState.Failed]
     * for this query — never flattened to empty results.
     */
    fun searchMarket(query: String) {
        val q = com.bawa.wallet.market.SearchQuery.normalize(query)
        if (q.length < 2) {
            marketSearchSeq++
            marketSearchJob?.cancel()
            marketSearchJob = null
            _marketSearch.value = MarketSearchState.Idle
            return
        }
        val cacheKey = q.lowercase()
        marketSearchCache.get(cacheKey, System.currentTimeMillis())
            ?.let { cached ->
                marketSearchSeq++
                marketSearchJob?.cancel()
                marketSearchJob = null
                _marketSearch.value = MarketSearchState.Results(q, cached)
                return
            }
        val seq = ++marketSearchSeq
        marketSearchJob?.cancel()
        _marketSearch.value = MarketSearchState.Loading(q)
        marketSearchJob = viewModelScope.launch {
            try {
                val outcome = app.marketService.searchTokensOutcome(q)
                if (seq != marketSearchSeq) return@launch
                // Partial results never cache: Retry must be
                // able to complete the picture.
                if (!outcome.partialFailure) {
                    marketSearchCache.put(
                        cacheKey, outcome.candidates,
                        System.currentTimeMillis(),
                    )
                }
                _marketSearch.value = MarketSearchState.Results(
                    q, outcome.candidates, outcome.partialFailure,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq != marketSearchSeq) return@launch
                _marketSearch.value = MarketSearchState.Failed(q)
            }
        }
    }

    /** The landing's trending-pools state (pool activity, cached). */
    data class TrendingState(
        val pools: List<com.bawa.wallet.market.TrendingPool> = emptyList(),
        val fetchedAtMillis: Long? = null,
        val failed: Boolean = false,
    )

    private val _trending = MutableStateFlow(TrendingState())
    val trending: StateFlow<TrendingState> = _trending.asStateFlow()

    /** Trending pools are a landing garnish, not a data feed:
     *  ten minutes between fetches is plenty, and the landing
     *  prints the fetch time either way. */
    private val trendingFreshMillis = 10L * 60_000L

    // Price resilience: one trending fetch in flight —
    // repeated landing entries before fetchedAtMillis is
    // set previously launched duplicate GT fetches.
    private var trendingInFlight = false

    /**
     * Loads trending pools for the search landing, at most once
     * per [trendingFreshMillis] — the landing shows the fetch
     * time, so a cached list is presented as what it is. A
     * failed refresh keeps the last good list and its time.
     */
    fun loadTrendingPools(force: Boolean = false) {
        val last = _trending.value.fetchedAtMillis
        // SA-02: an explicit Retry bypasses the freshness
        // window (a recent empty success + failed refresh
        // would otherwise make Retry a silent no-op).
        if (!force && last != null &&
            ChangeCache.isFresh(
                last, System.currentTimeMillis(), trendingFreshMillis,
            )
        ) {
            return
        }
        synchronized(this) {
            if (trendingInFlight) return
            trendingInFlight = true
        }
        viewModelScope.launch {
            try {
                runCatching { app.marketService.fetchTrendingPools() }
                    .onSuccess {
                        _trending.value = TrendingState(
                            pools = it,
                            fetchedAtMillis = System.currentTimeMillis(),
                        )
                    }
                    .onFailure {
                        if (it is CancellationException) throw it
                        _trending.value = _trending.value.copy(failed = true)
                    }
            } finally {
                synchronized(this@WalletViewModel) { trendingInFlight = false }
            }
        }
    }

    fun services(): WalletApplication = app

    /**
     * B0-CRASH-HARDENING: null (with a plain [lifecycleError])
     * when the key library cannot run on this device — the
     * Create tap used to crash on exactly that.
     */
    // BH-020: 12 or 24 words is the user's choice (default 24).
    fun newMnemonic(strength: Int = 256): String? {
        _lifecycleError.value = null
        return try {
            KeyEngine.createMnemonic(strength)
        } catch (e: Throwable) {
            android.util.Log.w(
                "WalletVM", "mnemonic creation failed: ${e.javaClass.simpleName}",
            )
            _lifecycleError.value = CrashHardeningPolicy.messageFor(
                e, CrashHardeningPolicy.CREATE_FAILED,
            )
            null
        }
    }

    fun isValidMnemonic(mnemonic: String): Boolean =
        runCatching {
            KeyEngine.isValidMnemonic(MnemonicDiagnoser.normalize(mnemonic))
        }.getOrDefault(false)

    /** B17: per-word import diagnosis (wrong length / unknown words / bad checksum). */
    fun diagnoseMnemonic(raw: String): MnemonicDiagnosis {
        // DEEPTEST: numbering/punctuation stripped here (and
        // again inside diagnose) so 12/15/18/21/24-word and
        // numbered pastes all reach the same diagnosis.
        val cleaned = MnemonicDiagnoser.normalize(raw)
        // B0: a dead key library reads as "not valid" here;
        // the create path then surfaces the plain key-library
        // message instead of this tap crashing.
        return MnemonicDiagnoser.diagnose(cleaned) {
            runCatching { KeyEngine.isValidMnemonic(it) }.getOrDefault(false)
        }
    }

    fun applyScanned(request: PaymentRequest, onReady: () -> Unit) {
        pendingScanned = request
        onReady()
    }

    var pendingScanned: PaymentRequest? = null

    /** BUG-019: search deep link into a NonEVM detail, by kind. */
    var pendingNonEvmKind: String? = null
    var pendingNonEvmMint: String? = null

    /**
     * G31 / W4-15: a launcher shortcut's target ("send" /
     * "receive" / "scan"), handed over by MainActivity from
     * the launch intent and consumed once by AppRoot — after
     * unlock, since MainScaffold is where routing lives.
     */
    var pendingShortcut: String? = null

    init {
        // GP-C (§3.2): the cold-start policy admitted a
        // watch-only session (watch accounts persisted, no
        // vault) — populate it now. This block sits at the
        // END of the class on purpose: enterWatchSession's
        // call chain (applyAccountSwitch and the read-only
        // startup) touches state flows declared throughout
        // the class, and an init block runs in textual order
        // — placed anywhere earlier it could reach a flow
        // whose initializer had not run yet.
        if (_gate.value == Gate.WATCH) enterWatchSession()
    }
}
