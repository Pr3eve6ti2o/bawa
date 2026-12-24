// WalletViewModel — Android wallet state (ViewModel).
//
// Owns the imported watch-only wallets, address derivation (via the
// Trust Wallet Core AAR binding), live balances / prices / history
// and the receive / send / track screen state. Balances and history
// come from keyless sources; derivation runs on-device behind the
// fixture gate (Phase 1C: ran on-device on emulator AVD p1c, PASSED).

package com.bawa.wallet.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bawa.wallet.core.Chain
import com.bawa.wallet.core.ExtendedKeyValidator
import com.bawa.wallet.core.Reason
import com.bawa.wallet.core.ValidationResult
import com.bawa.wallet.data.AddressDeriver
import com.bawa.wallet.data.BalanceRepository
import com.bawa.wallet.data.BalanceResult
import com.bawa.wallet.data.ChainRecord
import com.bawa.wallet.data.ChainRegistry
import com.bawa.wallet.data.DerivedAddressResult
import com.bawa.wallet.data.HistoryRepository
import com.bawa.wallet.data.HistoryResult
import com.bawa.wallet.data.StoredWallet
import com.bawa.wallet.data.WalletStore
import com.bawa.wallet.data.TestnetRecord
import com.bawa.wallet.data.TokenRepository
import com.bawa.wallet.data.network.PriceRepository
import com.bawa.wallet.data.network.PriceResult
import com.bawa.wallet.ui.scanner.ParsePaymentUriResult
import com.bawa.wallet.ui.scanner.PaymentRequest
import com.bawa.wallet.ui.scanner.PaymentTokenInfo
import com.bawa.wallet.ui.scanner.extractPaymentDeepLinkUri
import com.bawa.wallet.ui.scanner.parsePaymentUri
import java.math.BigInteger
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Review is a state of Send and Lock is an app state, not extra screens.
enum class Screen {
    Welcome,
    CreateWallet,
    ImportWallet,
    MnemonicBackup,
    Portfolio,
    AssetDetail,
    Receive,
    Send,
    TransactionHistory,
    TransactionDetail,
    NetworkSelection,
    WalletManagement,
    SecuritySettings
}

/** xpub is public and must never hold a private extended key. */
data class WatchOnlyWallet(
    val chain: Chain,
    val xpub: String,
    val label: String
)

enum class UiState { Loading, Empty, Ready, Error, Locked, GateFailed }

/** Which screen a QR scan fills: the Send recipient, or the Receive check card. */
enum class ScanTarget { SendRecipient, ReceiveCheck }

/**
 * Holds validated extended public keys. C-M41: imported wallets
 * persist across restarts through [WalletStore] (public keys only,
 * never a private extended key) and are restored on construction;
 * without a store the wallets live for the session only, as before.
 * On-device address derivation runs through AddressDeriver (Step 6);
 * the ViewModel never derives an address itself.
 *
 * Step 3 data layer: the chain registry and token lists load from the
 * generated export bundled in assets (built by MainActivity's factory).
 * Both are optional so existing no-argument construction keeps working;
 * with no registry the chains/testnets flows are empty and the screens
 * fall back to their hardcoded labels.
 *
 * Step 6 live data: the live repositories and the address deriver are
 * optional in the same pattern. With none of them the live flows stay
 * empty and the screens keep their honest "no provider" states; with
 * them, [refreshLiveData] fetches real balances, token balances,
 * prices and history for the imported wallets and the screens show
 * them. A fetch never invents a value: a failed fetch is an
 * Unavailable carrying the reason, never $0.00 and never a fabricated
 * transaction. Fetching runs on Dispatchers.IO, never the UI thread.
 * The ViewModel never fetches on its own — screens trigger a refresh
 * when they appear (LaunchedEffect) and the Refresh button calls
 * [requestRefresh] — so [addWallet] stays synchronous and the existing
 * no-argument construction keeps working in plain unit tests (no Main
 * dispatcher is touched except by [requestRefresh]/[requestLookup],
 * which are the UI's entry points).
 */
class WalletViewModel(
    private val chainRegistry: ChainRegistry? = null,
    private val tokenRepository: TokenRepository? = null,
    private val balanceRepository: BalanceRepository? = null,
    private val historyRepository: HistoryRepository? = null,
    private val priceRepository: PriceRepository? = null,
    private val addressDeriver: AddressDeriver? = null,
    private val walletStore: WalletStore? = null
) : ViewModel() {
    companion object {
        /** Wallet label cap, mirroring the web's LABEL_MAX_LENGTH (40). */
        const val LABEL_MAX_LENGTH = 40
    }

    private val _currentScreen = MutableStateFlow(Screen.Welcome)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    /** All 95 mainnet chains from the registry, in export order; empty when no registry was loaded. */
    val registryChains: StateFlow<List<ChainRecord>> =
        MutableStateFlow(chainRegistry?.allChains.orEmpty()).asStateFlow()

    /** The 56 testnets from the registry; empty when no registry was loaded. */
    val registryTestnets: StateFlow<List<TestnetRecord>> =
        MutableStateFlow(chainRegistry?.testnets.orEmpty()).asStateFlow()

    /** True when the bundled registry export loaded (Step 3 data layer present). */
    val registryLoaded: Boolean = chainRegistry != null

    /** True when at least one live repository or the deriver was injected (Step 6 live data present). */
    val liveAvailable: Boolean =
        balanceRepository != null || historyRepository != null ||
            priceRepository != null || addressDeriver != null

    /** Registry record for an importable chain (Chain.BTC -> "btc"); null when not loaded or not listed. */
    fun chainRecord(chain: Chain): ChainRecord? =
        chainRegistry?.chainById(chain.name.lowercase())

    /** Registry network label for an importable chain ("Mainnet"); null when not loaded. */
    fun chainNetworkLabel(chain: Chain): String? =
        chainRecord(chain)?.network?.replaceFirstChar { it.uppercaseChar() }

    /** Curated tokens on one chain from the token export; empty when not loaded or none listed. */
    fun tokensForChain(chainId: String) =
        tokenRepository?.tokensForChain(chainId).orEmpty()

    // Navigation stack (layout makeover, Phase 2): the app is a
    // single-screen state machine (WDK Screens.kt shape) with stack
    // navigation for everything off home — no bottom tab bar (Rabby
    // Mobile: the tab bar is deliberately hidden; home + fixed bottom
    // actions + stack is the whole mobile pattern). navigate() pushes
    // the screen being left; goBack() pops to it. When the stack is
    // empty, goBack() falls back to the screen's fixed parent, so back
    // never exits the app from a sub-screen. System back on a root
    // screen (Welcome, Portfolio) with an empty stack exits the app
    // instead: MainActivity enables its BackHandler only when
    // canGoBack() is true.
    private val _backStack = MutableStateFlow<List<Screen>>(emptyList())
    val backStack: StateFlow<List<Screen>> = _backStack.asStateFlow()

    private val _wallets = MutableStateFlow<Map<Chain, WatchOnlyWallet?>>(
        Chain.values().associateWith { null }
    )
    val wallets: StateFlow<Map<Chain, WatchOnlyWallet?>> = _wallets.asStateFlow()

    /**
     * C-M41: restore the persisted watch-only wallets. Every entry
     * is re-validated exactly as an import is (chain id, xpub
     * checksum/version, label cap); anything that no longer
     * validates is skipped, never trusted. A store failure restores
     * nothing — the app opens empty, as it did before persistence.
     */
    private fun restoreWallets() {
        val store = walletStore ?: return
        val stored = try {
            store.load()
        } catch (_: Exception) {
            return
        }
        for (entry in stored) {
            val chain = Chain.values().firstOrNull { it.id == entry.chain } ?: continue
            val label = entry.label.trim()
            if (label.length > LABEL_MAX_LENGTH) continue
            val trimmedXpub = entry.xpub.trim()
            if (
                ExtendedKeyValidator.validate(trimmedXpub, chain)
                    is ValidationResult.Invalid
            ) {
                continue
            }
            _wallets.update { it + (chain to WatchOnlyWallet(chain, trimmedXpub, label)) }
            _uiState.update { it + (chain to UiState.Ready) }
        }
    }

    /**
     * C-M41: persist the current imported wallets (public keys
     * only). Best-effort: persistence must never fail an import or
     * a removal — the wallet stays usable for this session, and the
     * next launch re-imports.
     */
    private fun persistWallets() {
        val store = walletStore ?: return
        val stored = _wallets.value.values.filterNotNull().map {
            StoredWallet(chain = it.chain.id, xpub = it.xpub, label = it.label)
        }
        try {
            store.save(stored)
        } catch (_: Exception) {
            // Best-effort (see above).
        }
    }

    private val _uiState = MutableStateFlow<Map<Chain, UiState>>(
        Chain.values().associateWith { UiState.Empty }
    )
    val uiState: StateFlow<Map<Chain, UiState>> = _uiState.asStateFlow()

    private val _errors = MutableStateFlow<Map<Chain, String?>>(
        Chain.values().associateWith { null }
    )
    val errors: StateFlow<Map<Chain, String?>> = _errors.asStateFlow()

    // C-M41: restore after every state flow above is initialised —
    // restoreWallets() updates _wallets and _uiState, so this init
    // block must run after both declarations, not beside _wallets.
    init {
        restoreWallets()
    }

    /**
     * The single active chain, shared by Send, Receive, Transactions
     * and Import: picking it on one screen switches it everywhere.
     * There is no per-screen chain (F13).
     */
    private val _selectedChain = MutableStateFlow(Chain.BTC)
    val selectedChain: StateFlow<Chain> = _selectedChain.asStateFlow()

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    // Hide-balance toggle (Rabby DashboardPanel): the total is hidden
    // behind dots, with a text label — never by colour alone.
    private val _hideBalances = MutableStateFlow(false)
    val hideBalances: StateFlow<Boolean> = _hideBalances.asStateFlow()

    private val _detailChain = MutableStateFlow<Chain?>(null)
    val detailChain: StateFlow<Chain?> = _detailChain.asStateFlow()

    private val _detailTxId = MutableStateFlow<String?>(null)
    val detailTxId: StateFlow<String?> = _detailTxId.asStateFlow()

    private val _detailTxChain = MutableStateFlow<Chain?>(null)
    val detailTxChain: StateFlow<Chain?> = _detailTxChain.asStateFlow()

    // ---- Step 6 live data ------------------------------------------

    /** Derived index-0 address per imported chain, or the reason derivation failed. */
    private val _addresses = MutableStateFlow<Map<Chain, DerivedAddressResult>>(emptyMap())
    val addresses: StateFlow<Map<Chain, DerivedAddressResult>> = _addresses.asStateFlow()

    /** Native balance per imported chain; absent until a fetch runs. */
    private val _balances = MutableStateFlow<Map<Chain, BalanceResult>>(emptyMap())
    val balances: StateFlow<Map<Chain, BalanceResult>> = _balances.asStateFlow()

    /** Curated-token balances, keyed by token key ("eth:0x…"). */
    private val _tokenBalances = MutableStateFlow<Map<String, BalanceResult>>(emptyMap())
    val tokenBalances: StateFlow<Map<String, BalanceResult>> = _tokenBalances.asStateFlow()

    /**
     * Live prices, keyed by chain id for native assets ("btc") and by
     * token key for curated tokens ("eth:0x…"). Absent until fetched.
     */
    private val _prices = MutableStateFlow<Map<String, PriceResult>>(emptyMap())
    val prices: StateFlow<Map<String, PriceResult>> = _prices.asStateFlow()

    /** Transaction history per imported chain; absent until a fetch runs. */
    private val _history = MutableStateFlow<Map<Chain, HistoryResult>>(emptyMap())
    val history: StateFlow<Map<Chain, HistoryResult>> = _history.asStateFlow()

    /**
     * Bumped on every removeWallet; a refresh in flight drops its
     * results when the generation moves, so a removed wallet can never
     * be resurrected by a late fetch (F3).
     */
    private val refreshGeneration = AtomicInteger(0)

    /** Guards refresh target selection so concurrent refreshes cannot double-fetch a chain (F23). */
    private val refreshMutex = Mutex()

    /** Chains with a refresh currently in flight (the Loading state). */
    private val _refreshing = MutableStateFlow<Set<Chain>>(emptySet())
    val refreshing: StateFlow<Set<Chain>> = _refreshing.asStateFlow()

    /** Wall-clock ms of the last completed refresh, or null when none has run. */
    private val _lastRefreshMs = MutableStateFlow<Long?>(null)
    val lastRefreshMs: StateFlow<Long?> = _lastRefreshMs.asStateFlow()

    /**
     * Total worth of priced holdings in USD, or null when nothing is
     * priced — the UI shows "Unavailable", never $0.00. Unpriced
     * holdings are excluded from the sum and counted in
     * [unpricedHoldings].
     */
    private val _totalWorthUsd = MutableStateFlow<Double?>(null)
    val totalWorthUsd: StateFlow<Double?> = _totalWorthUsd.asStateFlow()

    /** Holdings with a real balance but no price — listed without a value, never $0.00. */
    private val _unpricedHoldings = MutableStateFlow(0)
    val unpricedHoldings: StateFlow<Int> = _unpricedHoldings.asStateFlow()

    /** Result of the last hash lookup (Track), or null when none ran / the hash was blank. */
    private val _lookupResult = MutableStateFlow<HistoryResult?>(null)
    val lookupResult: StateFlow<HistoryResult?> = _lookupResult.asStateFlow()

    /** The hash the last lookup ran for, trimmed. */
    private val _lookupHash = MutableStateFlow("")
    val lookupHash: StateFlow<String> = _lookupHash.asStateFlow()

    /**
     * Result of the last transaction-detail lookup, kept apart from
     * Track's [lookupResult] so the detail screen never overwrites —
     * or shows — the Track answer (F7).
     */
    private val _detailLookupResult = MutableStateFlow<HistoryResult?>(null)
    val detailLookupResult: StateFlow<HistoryResult?> = _detailLookupResult.asStateFlow()

    /** The hash the last detail lookup ran for, trimmed. */
    private val _detailLookupHash = MutableStateFlow("")
    val detailLookupHash: StateFlow<String> = _detailLookupHash.asStateFlow()

    /** Scanner overlay target, or null when the scanner is closed. */
    private val _scanTarget = MutableStateFlow<ScanTarget?>(null)
    val scanTarget: StateFlow<ScanTarget?> = _scanTarget.asStateFlow()

    /** Last scanned text (stored verbatim — no URI parsing), or null when nothing was scanned. */
    private val _scannedAddress = MutableStateFlow<String?>(null)
    val scannedAddress: StateFlow<String?> = _scannedAddress.asStateFlow()

    /** Last scanner error (camera failure, permission denied), or null. */
    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError.asStateFlow()

    /** Send recipient, editable and filled by the scanner. Sending itself is not implemented. */
    private val _sendRecipient = MutableStateFlow("")
    val sendRecipient: StateFlow<String> = _sendRecipient.asStateFlow()

    /**
     * The payment request a scanned payment URI parsed into (survey
     * follow-through Lane 4), or null when the last scan was not a
     * payment URI. The recipient field still fills from it; this
     * carries the amount / chain / token the URI asked for, so the
     * Send screen can show the request instead of dropping it. It is
     * a prefill only — sending itself is not implemented, so nothing
     * here can be acted on.
     */
    private val _scannedPayment = MutableStateFlow<PaymentRequest?>(null)
    val scannedPayment: StateFlow<PaymentRequest?> = _scannedPayment.asStateFlow()

    /**
     * One-line summary of [scannedPayment] for the Send screen's
     * review card, e.g. "Requested: 25 USDC on Ethereum". Null when
     * there is no scanned payment request, or when the registry
     * cannot name its chain.
     */
    fun scannedPaymentSummary(): String? {
        val request = _scannedPayment.value ?: return null
        val chain = chainRegistry?.chainById(request.chain) ?: return null
        val asset = if (request.tokenContract != null) {
            tokenRepository?.tokensForChain(request.chain)
                ?.firstOrNull { it.contract.equals(request.tokenContract, ignoreCase = true) }
                ?.symbol ?: "token"
        } else {
            chain.symbol
        }
        val amount = request.amount ?: "any amount"
        return "Requested: $amount $asset on ${chain.name} — from a scanned payment link."
    }

    /** One chain's live data, fetched together. Null when the chain has no imported wallet. */
    private data class ChainLiveData(
        val chain: Chain,
        val addressResult: DerivedAddressResult?,
        val balance: BalanceResult?,
        val tokenBalances: Map<String, BalanceResult>,
        val history: HistoryResult?,
        val prices: Map<String, PriceResult>
    )

    /**
     * Fetches live data for the imported wallets (all watch-only
     * chains by default, or [chains] when given). Chains already
     * refreshing are skipped, and a call with no live repositories
     * configured is a no-op. Runs on Dispatchers.IO. A failed fetch
     * lands as Unavailable with the reason — this never throws for a
     * provider failure and never invents a value.
     */
    suspend fun refreshLiveData(chains: Set<Chain>? = null) {
        // Single-flight: target selection + the _refreshing mark happen
        // under one lock, so two concurrent refreshes cannot both fetch
        // the same chain (F23). The fetch itself runs outside the lock.
        val targets = refreshMutex.withLock {
            val selected = (chains ?: Chain.watchOnlyChains.toSet())
                .filter { _wallets.value[it] != null }
                .filter { it !in _refreshing.value }
                .toSet()
            if (selected.isEmpty() || !liveAvailable) return@withLock emptySet()
            _refreshing.update { it + selected }
            selected
        }
        if (targets.isEmpty()) return
        // A removal bumps the generation (see removeWallet): results
        // fetched for a wallet that no longer exists are dropped, never
        // applied (F3).
        val generation = refreshGeneration.get()
        try {
            val results = withContext(Dispatchers.IO) {
                targets.map { async { refreshChain(it) } }.awaitAll().filterNotNull()
            }
            if (refreshGeneration.get() != generation) return
            for (result in results) {
                if (_wallets.value[result.chain] == null) continue
                result.addressResult?.let { address ->
                    _addresses.update { it + (result.chain to address) }
                }
                result.balance?.let { balance ->
                    _balances.update { it + (result.chain to balance) }
                }
                if (result.tokenBalances.isNotEmpty()) {
                    _tokenBalances.update { it + result.tokenBalances }
                }
                result.history?.let { history ->
                    _history.update { it + (result.chain to history) }
                }
                if (result.prices.isNotEmpty()) {
                    _prices.update { it + result.prices }
                }
            }
            _lastRefreshMs.value = System.currentTimeMillis()
            recomputeTotals(_balances.value, _tokenBalances.value, _prices.value)
        } finally {
            _refreshing.update { it - targets }
        }
    }

    /** UI entry point for a refresh (Refresh button). */
    fun requestRefresh(chains: Set<Chain>? = null) {
        viewModelScope.launch { refreshLiveData(chains) }
    }

    private suspend fun refreshChain(chain: Chain): ChainLiveData? = coroutineScope {
        val wallet = _wallets.value[chain] ?: return@coroutineScope null
        val chainId = chain.id

        // Derivation first: balances and history need the address.
        // A null deriver means no address and no address-dependent
        // fetch; prices do not need an address and still run.
        val addressResult = addressDeriver?.deriveAddress(chain, wallet.xpub, 0)
        val address = (addressResult as? DerivedAddressResult.Available)?.address

        val balanceAsync = async {
            if (balanceRepository == null || address == null) null
            else safeLiveFetch(
                { BalanceResult.Unavailable("Balance lookup failed for $chainId: $it") }
            ) { balanceRepository.balance(chainId, address) }
        }
        val tokenBalancesAsync = async {
            // 1D-F18: tokenBalances is on the BalanceRepository
            // interface now (empty by default), so this leg runs for
            // any implementation — no cast, no silent skip.
            if (balanceRepository == null || address == null) emptyMap()
            else safeLiveFetch({ emptyMap<String, BalanceResult>() }) {
                balanceRepository.tokenBalances(chainId, address)
                    .associate { (token, result) -> token.tokenKey to result }
            }
        }
        val historyAsync = async {
            if (historyRepository == null || address == null) null
            else safeLiveFetch(
                { HistoryResult.Unavailable("History lookup failed for $chainId: $it") }
            ) { historyRepository.history(chainId, address) }
        }
        val pricesAsync = async {
            if (priceRepository == null) emptyMap()
            else {
                val native = safeLiveFetch({ emptyMap<String, PriceResult>() }) {
                    priceRepository.nativePrices(listOf(chainId))
                }
                val tokenKeys = tokenRepository?.tokensForChain(chainId)
                    ?.map { it.tokenKey }.orEmpty()
                val tokenPrices = if (tokenKeys.isEmpty()) emptyMap()
                else safeLiveFetch({ emptyMap<String, PriceResult>() }) {
                    priceRepository.prices(tokenKeys)
                }
                native + tokenPrices
            }
        }

        ChainLiveData(
            chain = chain,
            addressResult = addressResult,
            balance = balanceAsync.await(),
            tokenBalances = tokenBalancesAsync.await(),
            history = historyAsync.await(),
            prices = pricesAsync.await()
        )
    }

    private fun recomputeTotals(
        balances: Map<Chain, BalanceResult>,
        tokenBalances: Map<String, BalanceResult>,
        prices: Map<String, PriceResult>
    ) {
        val values = mutableListOf<Double?>()
        var unpriced = 0
        for ((chain, balance) in balances) {
            if (balance !is BalanceResult.Available) continue
            val value = prices[chain.id]?.let { usdValue(balance, it) }
            if (value == null) {
                // A zero balance is not an unpriced holding: there is
                // nothing to value, so it must not inflate the count (F22).
                if (!isZeroBalance(balance)) unpriced++
            } else {
                values += value
            }
        }
        for ((tokenKey, balance) in tokenBalances) {
            if (balance !is BalanceResult.Available) continue
            val value = prices[tokenKey]?.let { usdValue(balance, it) }
            if (value == null) {
                if (!isZeroBalance(balance)) unpriced++
            } else {
                values += value
            }
        }
        _totalWorthUsd.value = totalWorthUsd(values)
        _unpricedHoldings.value = unpriced
    }

    /**
     * True when an Available balance is exactly zero base units; an
     * unparsable amount counts as nonzero (fail-closed).
     */
    private fun isZeroBalance(balance: BalanceResult.Available): Boolean = try {
        BigInteger(balance.rawAmount) == BigInteger.ZERO
    } catch (_: Exception) {
        false
    }

    /**
     * Looks one transaction hash up on [chain] (Track). The result
     * lands in [lookupResult]; a blank hash clears it. A missing
     * history repository answers Unavailable, never a fabricated
     * transaction.
     */
    suspend fun lookupTransaction(chain: Chain, txHash: String) {
        val hash = txHash.trim()
        _lookupHash.value = hash
        // Clear the previous answer first, so a slow lookup never
        // shows a stale result for a different hash.
        _lookupResult.value = null
        if (hash.isEmpty()) {
            return
        }
        val result = performLookup(chain, hash)
        // A newer lookup has superseded this one: drop the stale
        // answer instead of overwriting the newer result (F6).
        if (_lookupHash.value != hash) return
        _lookupResult.value = result
    }

    /**
     * Looks one transaction hash up for the detail screen
     * (TransactionDetailScreen). Separate state from
     * [lookupTransaction]: the detail lookup must never overwrite —
     * or be mistaken for — the Track answer (F7).
     */
    suspend fun lookupDetailTransaction(chain: Chain, txHash: String) {
        val hash = txHash.trim()
        _detailLookupHash.value = hash
        _detailLookupResult.value = null
        if (hash.isEmpty()) {
            return
        }
        val result = performLookup(chain, hash)
        if (_detailLookupHash.value != hash) return
        _detailLookupResult.value = result
    }

    /** One hash lookup through the history repository (or Unavailable when none is configured). */
    private suspend fun performLookup(chain: Chain, hash: String): HistoryResult {
        val repo = historyRepository
        return if (repo == null) {
            HistoryResult.Unavailable(
                "No provider is selected, so this app cannot fetch transactions."
            )
        } else {
            withContext(Dispatchers.IO) {
                safeLiveFetch(
                    { HistoryResult.Unavailable("Transaction lookup failed: $it") }
                ) { repo.lookup(chain.id, hash) }
            }
        }
    }

    /** The in-flight Track lookup, if any: a new lookup cancels the old one (F6). */
    private var lookupJob: Job? = null

    /** UI entry point for a hash lookup (Look up button). */
    fun requestLookup(chain: Chain, txHash: String) {
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch { lookupTransaction(chain, txHash) }
    }

    /** A repository call that throws anyway (a bug, not a provider failure) becomes Unavailable, never a crash. */
    private suspend fun <T> safeLiveFetch(
        onError: (String) -> T,
        block: suspend () -> T
    ): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(e.message ?: e.javaClass.simpleName)
    }

    fun navigate(screen: Screen) {
        if (screen == _currentScreen.value) return
        val stack = _backStack.value
        val existing = stack.indexOf(screen)
        if (existing != -1) {
            // The target is already on the stack: pop back to it instead
            // of pushing a duplicate (A→B→A→B grew the stack forever, F8).
            _backStack.update { it.take(existing) }
            _currentScreen.value = screen
            return
        }
        _backStack.update { it + _currentScreen.value }
        _currentScreen.value = screen
    }

    /** Pop the navigation stack, or fall back to the screen's fixed parent. */
    fun goBack() {
        val stack = _backStack.value
        if (stack.isNotEmpty()) {
            _currentScreen.value = stack.last()
            _backStack.update { it.dropLast(1) }
        } else {
            _currentScreen.value = defaultParent(_currentScreen.value)
        }
    }

    /**
     * True when system back should navigate inside the app: the stack
     * has somewhere to pop to, or the current screen has a fixed
     * parent that is not itself. False on the root screens (Welcome,
     * Portfolio) with an empty stack, where back exits the app.
     */
    fun canGoBack(): Boolean =
        _backStack.value.isNotEmpty() ||
            defaultParent(_currentScreen.value) != _currentScreen.value

    // Fixed parents — these are the destinations the old hardcoded
    // onBack handlers used, kept as the empty-stack fallback.
    private fun defaultParent(screen: Screen): Screen = when (screen) {
        Screen.Welcome -> Screen.Welcome
        Screen.CreateWallet -> Screen.Welcome
        Screen.ImportWallet -> Screen.Welcome
        Screen.MnemonicBackup -> Screen.SecuritySettings
        Screen.Portfolio -> Screen.Portfolio
        Screen.AssetDetail -> Screen.Portfolio
        Screen.Receive -> Screen.Portfolio
        Screen.Send -> Screen.Portfolio
        Screen.TransactionHistory -> Screen.Portfolio
        Screen.TransactionDetail -> Screen.TransactionHistory
        Screen.NetworkSelection -> Screen.Welcome
        Screen.WalletManagement -> Screen.Welcome
        Screen.SecuritySettings -> Screen.Welcome
    }

    fun toggleHideBalances() {
        _hideBalances.update { !it }
    }

    /** Sets the single active chain (see [_selectedChain]): every screen that shows a chain follows it. */
    fun selectChain(chain: Chain) {
        _selectedChain.value = chain
    }

    fun openAssetDetail(chain: Chain) {
        _detailChain.value = chain
        navigate(Screen.AssetDetail)
    }

    fun openTransactionDetail(txId: String, chain: Chain) {
        _detailTxId.value = txId
        _detailTxChain.value = chain
        navigate(Screen.TransactionDetail)
    }

    fun addWallet(chain: Chain, xpub: String, label: String): ValidationResult {
        val trimmedXpub = xpub.trim()
        val result = ExtendedKeyValidator.validate(trimmedXpub, chain)
        if (result is ValidationResult.Invalid) {
            return result
        }
        // The web caps labels at 40 characters (LABEL_MAX_LENGTH); the
        // Android field had no cap (F10).
        val trimmedLabel = label.trim()
        if (trimmedLabel.length > LABEL_MAX_LENGTH) {
            return ValidationResult.Invalid(
                Reason.LABEL_TOO_LONG,
                "Label must be at most $LABEL_MAX_LENGTH characters."
            )
        }

        val wallet = WatchOnlyWallet(chain, trimmedXpub, trimmedLabel)
        _wallets.update { it + (chain to wallet) }
        _uiState.update { it + (chain to UiState.Ready) }
        _errors.update { it + (chain to null) }
        // Re-adding a chain replaces its wallet: the old wallet's live
        // entries must go with it, or the screens keep showing the old
        // wallet's address, balance and history (F2).
        clearChainLiveData(chain)
        persistWallets()
        return ValidationResult.Valid
    }

    /**
     * Drops every live entry for [chain] (address, balances, token
     * balances, history, prices) and recomputes the totals. Shared by
     * [removeWallet] and [addWallet]: a removed or replaced wallet must
     * leave no live data behind.
     */
    private fun clearChainLiveData(chain: Chain) {
        _addresses.update { it - chain }
        _balances.update { it - chain }
        _history.update { it - chain }
        // Token keys are "chain:contract", native prices are keyed by
        // chain id — both drop by prefix, no repository needed.
        _tokenBalances.update { current ->
            current.filterKeys { key -> !key.startsWith("${chain.id}:") }
        }
        _prices.update { current ->
            current.filterKeys { key ->
                key != chain.id && !key.startsWith("${chain.id}:")
            }
        }
        recomputeTotals(_balances.value, _tokenBalances.value, _prices.value)
    }

    fun removeWallet(chain: Chain) {
        // Bump the generation first: any refresh already in flight
        // drops its results instead of resurrecting this wallet (F3).
        refreshGeneration.incrementAndGet()
        _wallets.update { it + (chain to null) }
        _uiState.update { it + (chain to UiState.Empty) }
        _errors.update { it + (chain to null) }
        clearChainLiveData(chain)
        persistWallets()
    }

    fun lock() {
        // Locking only hides state in memory and is NOT a security boundary.
        _locked.value = true
        _uiState.value = Chain.values().associateWith { UiState.Locked }
    }

    fun unlock() {
        _locked.value = false
        val currentWallets = _wallets.value
        _uiState.value = Chain.values().associateWith { chain ->
            if (currentWallets[chain] != null) UiState.Ready else UiState.Empty
        }
    }

    // ---- QR scanner -------------------------------------------------

    fun openScanner(target: ScanTarget) {
        _scanError.value = null
        _scanTarget.value = target
    }

    fun closeScanner() {
        _scanTarget.value = null
    }

    /**
     * A scanned code's text, stored verbatim — the scanner only reads
     * the code, it never validates the text as an address and never
     * sends it anywhere. A Send scan also fills the recipient field;
     * when the scanned text parses as a payment URI (BIP-21 /
     * EIP-681 / Solana Pay / TON — see ui.scanner.parsePaymentUri)
     * the recipient fills from the parsed request instead of the raw
     * URI, and the request itself is kept in [scannedPayment] so the
     * Send screen can show the amount, chain and token it asked for.
     * A scan that does not parse keeps the old verbatim behaviour,
     * and a Receive scan never parses: it is only checked, not filled.
     */
    fun onScanned(text: String) {
        val clean = text.trim()
        _scannedAddress.value = clean
        if (_scanTarget.value == ScanTarget.SendRecipient) {
            val parsed = parseScannedPaymentUri(clean)
            if (parsed != null) {
                _sendRecipient.value = parsed.address
                _scannedPayment.value = parsed
            } else {
                _sendRecipient.value = clean
                _scannedPayment.value = null
            }
        }
        _scanTarget.value = null
    }

    /**
     * An OS-level deep link (MainActivity, ACTION_VIEW intent). The
     * data string must be one of the payment-URI schemes
     * [extractPaymentDeepLinkUri] accepts; anything else is ignored
     * and returns false, with no navigation. A recognised link reuses
     * [onScanned] with the Send target, so it prefills exactly as a
     * QR scan of the same text would — parsed recipient + amount /
     * chain / token in [scannedPayment], or the verbatim text when
     * the URI does not parse — and then opens the Send screen. It
     * never sends: sending is not implemented on Android, and the
     * Send screen only shows the prefill. Navigating happens even
     * for an unparseable payment-scheme link (the user tapped a
     * payment link; the Send screen shows what arrived) and even
     * with no wallet imported (the Send screen renders its form and
     * its not-implemented disclaimer with no wallet).
     *
     * DA-152: while locked, a recognised link prefills nothing. The
     * payload is dropped, not deferred — the user taps the link again
     * after unlocking — and the app lands on the locked home screen
     * (Portfolio, which shows the Unlock button). Before this, the
     * link opened Send with the full prefilled recipient and payment
     * summary while locked, and SendScreen never checked the lock.
     */
    fun onDeepLink(dataString: String?): Boolean {
        val uri = extractPaymentDeepLinkUri(dataString) ?: return false
        if (_locked.value) {
            navigate(Screen.Portfolio)
            return true
        }
        _scanTarget.value = ScanTarget.SendRecipient
        onScanned(uri)
        navigate(Screen.Send)
        return true
    }

    /**
     * Parses scanned text as a payment URI using the loaded registry
     * (EVM chain ids) and token list (token contracts). Null when no
     * registry is loaded, or when the text is not a payment URI:
     * both keep the verbatim fallback in [onScanned].
     */
    private fun parseScannedPaymentUri(text: String): PaymentRequest? {
        val registry = chainRegistry ?: return null
        val result = parsePaymentUri(
            text,
            evmChainForId = { chainId ->
                registry.allChains.firstOrNull { it.evmChainId == chainId }?.id
            },
            tokenFor = { chainId, contract ->
                tokenRepository?.tokensForChain(chainId)
                    ?.firstOrNull { it.contract.equals(contract, ignoreCase = true) }
                    ?.let { PaymentTokenInfo(it.contract, it.decimals) }
            },
        )
        return (result as? ParsePaymentUriResult.Ok)?.request
    }

    /** A scanner failure (camera unusable, permission denied). The scanner itself shows the honest state too. */
    fun onScanError(reason: String) {
        _scanError.value = reason
    }

    fun clearScannedAddress() {
        _scannedAddress.value = null
    }

    fun setSendRecipient(value: String) {
        _sendRecipient.value = value
        // A hand edit replaces the scanned request: the amount /
        // chain / token it asked for no longer describe this recipient.
        _scannedPayment.value = null
    }
}
