package com.bawa.wallet.dapp

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.send.AddressScreen
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.PhishingDomains
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.SendBlockedException
import com.bawa.wallet.send.SendService
import com.bawa.wallet.send.SimulationChanges
import com.bawa.wallet.send.Signer
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.StepUpRequiredException
import com.bawa.wallet.ui.StepUpValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.math.BigInteger

/**
 * CONNECT3H: one browser visit's EIP-1193 session.
 *
 * Binding discipline (auditor C C1/C10): every request is
 * bound to (origin, navigation generation, account, chain)
 * when it arrives and revalidated at approval and again at
 * signing. Navigation, lock, account/chain change or
 * browser close invalidates pending approvals — they reject
 * and sign nothing, and no response is delivered to a new
 * document.
 *
 * Execution discipline (C15/C16): signing and transactions
 * always get a fresh approval sheet for the exact payload,
 * then run the wallet's existing funnel — requireStepUp
 * (distinct dapp-* actions, Unpriceable where value can
 * move), currentSigner() (watch refusal + device trust),
 * SendService prepare/execute (simulation, balance, zero
 * address, post-sign verify, RpcClient broadcast with
 * DEEP-F01 chain verification). Nothing here reads secrets.
 */
class DappSession(
    private val host: Host,
    private val store: Store,
    private val scope: CoroutineScope,
    private val sendService: SendService = SendService(),
    private val rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
    // Wave3 NFT buy seeding/binding (null for Discover).
    private val seedChainId: Long? = null,
    private val expectedListing: Seaport.ExpectedListing? = null,
) {
    data class Account(val index: Int, val name: String, val address: String)

    interface Host {
        fun accounts(): List<Account>
        fun currentAccount(): Account?
        fun isWatch(): Boolean
        fun isUnlocked(): Boolean
        fun selectAccount(index: Int)
        /** The existing signing funnel (watch + device trust). */
        fun signer(): Signer
        /** The existing step-up funnel; throws when a challenge is raised. */
        fun requireStepUp(action: String, value: StepUpValue)
        fun screeningOn(): Boolean
        fun allowlistOn(): Boolean
    }

    interface Store {
        fun loadPermissions(): Map<String, DappPermission>
        fun savePermissions(permissions: Map<String, DappPermission>)
        fun firstUseAcked(): Boolean
        fun markFirstUseAcked()
    }

    data class State(
        val origin: DappOrigin? = null,
        val chainId: Long = Chain.ETHEREUM.chainId,
        val connectedAddress: String? = null,
        val pending: Pending? = null,
        val queuedCount: Int = 0,
        val notice: String? = null,
    ) {
        val chain: Chain
            get() = Chain.BUILT_INS.firstOrNull { it.chainId == chainId }
                ?: Chain.ETHEREUM
        val connected: Boolean get() = connectedAddress != null
    }

    sealed interface Pending {
        val origin: DappOrigin
        val generation: Long
        val method: String
    }

    class ConnectPending(
        override val origin: DappOrigin,
        override val generation: Long,
        val accounts: List<Account>,
        val chain: Chain,
        val firstUse: Boolean,
        val phishingLine: String,
    ) : Pending {
        override val method = "eth_requestAccounts"
        val result = CompletableDeferred<String>()
    }

    class SwitchChainPending(
        override val origin: DappOrigin,
        override val generation: Long,
        val from: Chain,
        val to: Chain,
    ) : Pending {
        override val method = "wallet_switchEthereumChain"
        val result = CompletableDeferred<Unit>()
    }

    class PersonalSignPending(
        override val origin: DappOrigin,
        override val generation: Long,
        val account: String,
        val chain: Chain,
        val message: ByteArray,
        val readable: String?,
        val risks: List<DappRisk>,
    ) : Pending {
        override val method = "personal_sign"
        val result = CompletableDeferred<String>()
    }

    class TypedSignPending(
        override val origin: DappOrigin,
        override val generation: Long,
        val account: String,
        val chain: Chain,
        val typed: Eip712.TypedData,
        val risks: List<DappRisk>,
        val lines: List<Pair<String, String>>,
    ) : Pending {
        override val method = "eth_signTypedData_v4"
        val result = CompletableDeferred<String>()
    }

    sealed interface TxPrep {
        data object Preparing : TxPrep
        data class Ready(
            val intent: TxIntent,
            val changes: List<String>,
            val screen: ScreenResult?,
            val screenOff: Boolean,
        ) : TxPrep
        data class Failed(val message: String) : TxPrep
    }

    class SendTxPending(
        override val origin: DappOrigin,
        override val generation: Long,
        val account: String,
        val chain: Chain,
        val request: DappTxRequest,
        val risks: List<DappRisk>,
        /** Wave3 listing↔tx binding verdict, when this
         *  browser visit came from a marketplace listing. */
        val listingBinding: Seaport.Binding? = null,
    ) : Pending {
        override val method = "eth_sendTransaction"
        val result = CompletableDeferred<String>()
        val prep = MutableStateFlow<TxPrep>(TxPrep.Preparing)
        var prepJob: Job? = null
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var permissions: MutableMap<String, DappPermission> =
        store.loadPermissions().toMutableMap()
    private val queue = DappApprovalQueue<Pending>(maxQueued = 4)
    private var generation: Long = 0
    private val rejectCooldownUntil = mutableMapOf<String, Long>()
    private val readTimestamps = mutableMapOf<String, ArrayDeque<Long>>()
    private val readSemaphore = Semaphore(8)

    init {
        pruneExpiredPermissions()
    }

    /** Drop expired per-origin permissions and persist the
     *  pruned set, so expiry survives restarts (AQ01). */
    @Synchronized
    fun pruneExpiredPermissions(nowMs: Long = System.currentTimeMillis()) {
        val expired = permissions.values.filter { it.isExpired(nowMs) }
        if (expired.isEmpty()) return
        expired.forEach { permissions.remove(it.origin) }
        store.savePermissions(permissions)
        val current = _state.value
        if (current.origin != null &&
            expired.any { it.origin == current.origin.key }
        ) {
            _state.value = current.copy(connectedAddress = null)
        }
    }

    /** Connected sites for a settings/revoke list: every
     *  unexpired persisted permission, newest first (AQ01). */
    @Synchronized
    fun connectedSites(): List<DappPermission> {
        pruneExpiredPermissions()
        return permissions.values.sortedByDescending { it.grantedAtMs }
    }

    /** Revoke one connected site by origin key, whether or
     *  not it is the site currently open (AQ01). */
    @Synchronized
    fun revokeSite(originKey: String): Boolean {
        val removed = permissions.remove(originKey) != null
        if (!removed) return false
        store.savePermissions(permissions)
        if (_state.value.origin?.key == originKey) {
            _state.value = _state.value.copy(connectedAddress = null)
            emit("accountsChanged", buildJsonArray { })
            emit("disconnect", buildJsonObject {
                put("code", 4900)
                put("message", "Disconnected.")
            })
        }
        return true
    }

    /** Delivers an event JSON string into the current page. */
    var eventSink: ((String) -> Unit)? = null

    // ---------- lifecycle / binding ----------

    /**
     * The main frame committed a new document (or the same
     * origin reloaded). Pending approvals from the old
     * document reject; the session rebinds to the new origin
     * and its persisted permission (if any).
     */
    @Synchronized
    fun onNavigation(origin: DappOrigin?, newGeneration: Long) {
        pruneExpiredPermissions()
        generation = newGeneration
        invalidatePending(DappError.userRejected())
        val permission = origin?.let { permissions[it.key] }
        val account = host.currentAccount()
        val connected = if (
            permission != null && account != null &&
            permission.address.equals(account.address, ignoreCase = true) &&
            host.isUnlocked() && !host.isWatch()
        ) {
            permission.address
        } else {
            null
        }
        _state.value = State(
            origin = origin,
            // Wave3: a listing-seeded chain wins over the
            // stored permission chain for this visit; the
            // connect sheet names it and approval binds it
            // (approveConnect persists it). Signing still
            // needs its own sheet + step-up on that chain.
            chainId = seedChainId?.takeIf { seed ->
                Chain.BUILT_INS.any { it.chainId == seed }
            } ?: permission?.chainId ?: Chain.ETHEREUM.chainId,
            connectedAddress = connected,
            notice = _state.value.notice,
        )
    }

    /** Lock / browser close: everything pending rejects. */
    @Synchronized
    fun onDisconnectAll() {
        invalidatePending(DappError.disconnected())
        _state.value = _state.value.copy(
            connectedAddress = null,
            pending = null,
            queuedCount = 0,
        )
    }

    /** The wallet's selected account changed under the page. */
    @Synchronized
    fun onAccountChanged() {
        val current = _state.value
        val origin = current.origin ?: return
        val account = host.currentAccount()
        if (host.isWatch() || !host.isUnlocked() || account == null) {
            if (current.connectedAddress != null) {
                _state.value = current.copy(connectedAddress = null)
                emit("accountsChanged", buildJsonArray { })
                emit("disconnect", buildJsonObject {
                    put("code", 4900)
                    put("message", "Disconnected.")
                })
            }
            return
        }
        if (current.connectedAddress != null &&
            !current.connectedAddress.equals(account.address, ignoreCase = true)
        ) {
            // The user's own account switch: permission follows
            // the account they chose, page is told explicitly.
            permissions[origin.key] = DappPermission(
                origin.key, account.address, current.chainId,
                System.currentTimeMillis(),
            )
            store.savePermissions(permissions)
            _state.value = current.copy(connectedAddress = account.address)
            emit("accountsChanged", buildJsonArray { add(JsonPrimitive(account.address)) })
        }
    }

    fun clearNotice() {
        _state.value = _state.value.copy(notice = null)
    }

    private fun notice(message: String) {
        _state.value = _state.value.copy(notice = message)
    }

    private fun emit(event: String, data: JsonElement) {
        val sink = eventSink ?: return
        val json = buildJsonObject {
            put("event", event)
            put("data", data)
        }.toString()
        runCatching { sink(json) }
    }

    private fun invalidatePending(error: DappError) {
        for (pending in queue.drainAll()) {
            completeWithError(pending, error)
        }
        publishQueue()
    }

    private fun completeWithError(pending: Pending, error: DappError) {
        when (pending) {
            is ConnectPending -> pending.result.completeExceptionally(error)
            is SwitchChainPending -> pending.result.completeExceptionally(error)
            is PersonalSignPending -> pending.result.completeExceptionally(error)
            is TypedSignPending -> pending.result.completeExceptionally(error)
            is SendTxPending -> {
                pending.prepJob?.cancel()
                pending.result.completeExceptionally(error)
            }
        }
    }

    private fun publishQueue() {
        _state.value = _state.value.copy(
            pending = queue.active,
            queuedCount = (queue.size() - if (queue.active != null) 1 else 0)
                .coerceAtLeast(0),
        )
        // A queued tx prepares only once it is the active
        // sheet, so its nonce/fees are fresh at review time.
        val active = queue.active
        if (active is SendTxPending && active.prep.value is TxPrep.Preparing &&
            active.prepJob == null
        ) {
            active.prepJob = scope.launch { prepareTx(active) }
        }
    }

    private suspend fun <T> awaitApproval(
        pending: Pending,
        deferred: CompletableDeferred<T>,
    ): T {
        val becameActive = queue.offer(pending)
        publishQueue()
        if (!becameActive) {
            // Queued behind the open sheet (visible count).
        }
        try {
            return withTimeoutOrNull(APPROVAL_TIMEOUT_MS) { deferred.await() }
                ?: run {
                    rejectCooldownUntil[cooldownKey(pending)] =
                        System.currentTimeMillis() + REJECT_COOLDOWN_MS
                    throw DappError.timedOut()
                }
        } finally {
            queue.complete(pending)
            publishQueue()
        }
    }

    private fun cooldownKey(pending: Pending): String =
        "${pending.origin.key}|${pending.method}"

    private fun checkCooldown(origin: DappOrigin, method: String) {
        val until = rejectCooldownUntil["${origin.key}|$method"] ?: return
        if (System.currentTimeMillis() < until) {
            throw DappError.userRejected()
        }
    }

    private fun revalidate(pending: Pending) {
        val current = _state.value
        if (pending.generation != generation || current.origin != pending.origin) {
            throw DappError.userRejected()
        }
        if (!host.isUnlocked()) throw DappError.disconnected()
        if (PhishingDomains.warningLine(PhishingDomains.check(pending.origin.key)) != null) {
            throw DappError.unauthorized("This site is blocked by the wallet's scam-site list.")
        }
    }

    // ---------- request entry ----------

    suspend fun handle(
        method: String,
        params: JsonElement?,
        origin: DappOrigin,
        requestGeneration: Long,
    ): JsonElement {
        if (requestGeneration != generation || _state.value.origin != origin) {
            throw DappError.disconnected()
        }
        if (PhishingDomains.warningLine(PhishingDomains.check(origin.key)) != null) {
            throw DappError.unauthorized("This site is blocked by the wallet's scam-site list.")
        }
        return when (DappMethodPolicy.kindOf(method)) {
            DappMethodKind.REFUSED -> throw DappError.unsupported(method)
            DappMethodKind.LOCAL -> handleLocal(method, origin)
            DappMethodKind.READ_PASSTHROUGH -> handleRead(method, params, origin)
            DappMethodKind.APPROVAL -> handleApproval(method, params, origin, requestGeneration)
        }
    }

    private fun handleLocal(method: String, origin: DappOrigin): JsonElement {
        val current = _state.value
        return when (method) {
            "eth_chainId" -> JsonPrimitive(Hex.toQuantity(BigInteger.valueOf(current.chainId)))
            "net_version" -> JsonPrimitive(current.chainId.toString())
            "web3_clientVersion" -> JsonPrimitive("BawaWallet/0.11.0")
            "eth_accounts", "eth_coinbase" -> {
                val address = connectedAddressOrNull(origin)
                if (method == "eth_coinbase") {
                    address?.let { JsonPrimitive(it) } ?: JsonNull
                } else {
                    buildJsonArray { address?.let { add(JsonPrimitive(it)) } }
                }
            }
            "wallet_getPermissions" -> permissionsJson(origin)
            else -> throw DappError.unsupported(method)
        }
    }

    private fun connectedAddressOrNull(origin: DappOrigin): String? {
        val current = _state.value
        if (current.origin != origin) return null
        if (!host.isUnlocked() || host.isWatch()) return null
        val connected = current.connectedAddress ?: return null
        val account = host.currentAccount() ?: return null
        if (!connected.equals(account.address, ignoreCase = true)) return null
        val permission = permissions[origin.key] ?: return null
        if (permission.isExpired(System.currentTimeMillis())) {
            pruneExpiredPermissions()
            return null
        }
        if (!permission.address.equals(connected, ignoreCase = true)) return null
        return connected
    }

    private fun permissionsJson(origin: DappOrigin): JsonElement {
        val address = connectedAddressOrNull(origin) ?: return buildJsonArray { }
        return buildJsonArray {
            add(buildJsonObject {
                put("parentCapability", "eth_accounts")
                put("caveats", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "restrictReturnedAccounts")
                        put("value", buildJsonArray { add(JsonPrimitive(address)) })
                    })
                })
            })
        }
    }

    private suspend fun handleRead(
        method: String,
        params: JsonElement?,
        origin: DappOrigin,
    ): JsonElement {
        // Audit C25: passthrough only for a connected origin,
        // only on the connected chain, allowlist only.
        connectedAddressOrNull(origin)
            ?: throw DappError.unauthorized(
                "Connect this site before reading chain data through the wallet.",
            )
        val array = params as? JsonArray ?: buildJsonArray { }
        if (array.toString().length > DappMethodPolicy.MAX_PARAMS_BYTES) {
            throw DappError.invalidParams("Params are too large.")
        }
        if (method == "eth_getLogs") validateGetLogs(array)
        rateLimit(origin)
        val chain = _state.value.chain
        val result = try {
            readSemaphore.withPermit {
                withTimeoutOrNull(READ_TIMEOUT_MS) {
                    rpcFor(chain).call(method, array)
                } ?: throw DappError.internal("The network did not answer in time.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: DappError) {
            throw e
        } catch (e: Exception) {
            // Clean mapping only: revert is named, everything
            // else is a generic internal error. No RPC text,
            // host or exception string reaches the page.
            val text = e.message.orEmpty().lowercase()
            if ("revert" in text) {
                throw DappError(3, "execution reverted")
            }
            throw DappError.internal("The network request failed.")
        }
        if (result.toString().length > MAX_RESPONSE_BYTES) {
            throw DappError.internal("The network response was too large.")
        }
        return result
    }

    private fun validateGetLogs(params: JsonArray) {
        val obj = params.getOrNull(0) as? JsonObject
            ?: throw DappError.invalidParams("eth_getLogs needs a filter object.")
        // AQ01: an omitted, symbolic (latest/earliest/pending)
        // or blockHash filter is an unbounded history scan
        // through the wallet endpoint. Require an explicit,
        // bounded numeric range the page can paginate.
        if (obj.containsKey("blockHash")) {
            throw DappError.invalidParams(
                "eth_getLogs needs an explicit bounded block range.",
            )
        }
        fun block(name: String): BigInteger {
            val raw = (obj[name] as? JsonPrimitive)?.contentOrNull
                ?: throw DappError.invalidParams(
                    "eth_getLogs needs an explicit bounded block range.",
                )
            return runCatching { Hex.parseQuantity(raw) }.getOrNull()
                ?: throw DappError.invalidParams(
                    "eth_getLogs needs an explicit bounded block range.",
                )
        }
        val from = block("fromBlock")
        val to = block("toBlock")
        if (to < from || to - from > BigInteger.valueOf(50_000)) {
            throw DappError.invalidParams("eth_getLogs block range is too large.")
        }
        val address = obj["address"]
        if (address is JsonArray && address.size > 20) {
            throw DappError.invalidParams("eth_getLogs address list is too large.")
        }
        val topics = obj["topics"] as? JsonArray
        if (topics != null) {
            if (topics.size > 4) {
                throw DappError.invalidParams("eth_getLogs topics are malformed.")
            }
            for (topic in topics) {
                if (topic is JsonArray && topic.size > 20) {
                    throw DappError.invalidParams(
                        "eth_getLogs topics are malformed.",
                    )
                }
            }
        }
    }

    /** Per-origin read quota (AQ01): one site cannot spend
     *  the whole passthrough budget or starve another. */
    private fun rateLimit(origin: DappOrigin) {
        val now = System.currentTimeMillis()
        synchronized(readTimestamps) {
            val stamps = readTimestamps.getOrPut(origin.key) { ArrayDeque() }
            while (stamps.isNotEmpty() && now - stamps.first() > RATE_WINDOW_MS) {
                stamps.removeFirst()
            }
            if (stamps.size >= RATE_MAX) {
                throw DappError(-32005, "Too many requests. Slow down.")
            }
            stamps.addLast(now)
        }
    }

    private suspend fun handleApproval(
        method: String,
        params: JsonElement?,
        origin: DappOrigin,
        requestGeneration: Long,
    ): JsonElement = when (method) {
        "eth_requestAccounts" -> connect(origin, requestGeneration)
        "wallet_requestPermissions" -> {
            connect(origin, requestGeneration)
            permissionsJson(origin)
        }
        "wallet_revokePermissions" -> {
            if (DappParams.revokeRequested(params)) disconnect(origin, emitEvent = true)
            JsonNull
        }
        "wallet_switchEthereumChain", "wallet_addEthereumChain" ->
            switchChain(params, origin, requestGeneration)
        "personal_sign" -> personalSign(params, origin, requestGeneration)
        "eth_signTypedData_v4" -> typedSign(params, origin, requestGeneration)
        "eth_sendTransaction" -> sendTransaction(params, origin, requestGeneration)
        else -> throw DappError.unsupported(method)
    }

    // ---------- connect / disconnect ----------

    private suspend fun connect(
        origin: DappOrigin,
        requestGeneration: Long,
    ): JsonElement {
        if (host.isWatch()) {
            notice(
                "Watch-only account can't connect. Switch to one of your own " +
                    "accounts to connect this site.",
            )
            throw DappError.unauthorized(
                "A watch-only account cannot connect as a signer.",
            )
        }
        if (!host.isUnlocked()) throw DappError.unauthorized("Wallet is locked.")
        connectedAddressOrNull(origin)?.let { address ->
            return buildJsonArray { add(JsonPrimitive(address)) }
        }
        checkCooldown(origin, "eth_requestAccounts")
        val accounts = host.accounts()
        if (accounts.isEmpty()) throw DappError.unauthorized("No account available.")
        val pending = ConnectPending(
            origin = origin,
            generation = requestGeneration,
            accounts = accounts,
            chain = _state.value.chain,
            firstUse = !store.firstUseAcked(),
            phishingLine = PhishingDomains.NOT_LISTED_LINE,
        )
        val address = awaitApproval(pending, pending.result)
        return buildJsonArray { add(JsonPrimitive(address)) }
    }

    /** UI: user tapped Connect with [account] selected. */
    fun approveConnect(pending: ConnectPending, account: Account) {
        try {
            revalidate(pending)
            if (host.isWatch() || !host.isUnlocked()) {
                throw DappError.unauthorized("Wallet is locked or watch-only.")
            }
            if (host.currentAccount()?.index != account.index) {
                host.selectAccount(account.index)
            }
            val chainId = _state.value.chainId
            permissions[pending.origin.key] = DappPermission(
                pending.origin.key, account.address, chainId,
                System.currentTimeMillis(),
            )
            store.savePermissions(permissions)
            store.markFirstUseAcked()
            _state.value = _state.value.copy(connectedAddress = account.address)
            emit("connect", buildJsonObject {
                put("chainId", Hex.toQuantity(BigInteger.valueOf(chainId)))
            })
            emit("accountsChanged", buildJsonArray { add(JsonPrimitive(account.address)) })
            pending.result.complete(account.address)
        } catch (e: DappError) {
            pending.result.completeExceptionally(e)
        }
    }

    /** UI disconnect / revoke for the current origin. */
    @Synchronized
    fun disconnect(origin: DappOrigin, emitEvent: Boolean) {
        permissions.remove(origin.key)
        store.savePermissions(permissions)
        if (_state.value.origin == origin) {
            _state.value = _state.value.copy(connectedAddress = null)
        }
        if (emitEvent) {
            emit("accountsChanged", buildJsonArray { })
            emit("disconnect", buildJsonObject {
                put("code", 4900)
                put("message", "Disconnected.")
            })
        }
    }

    fun disconnectCurrent() {
        _state.value.origin?.let { disconnect(it, emitEvent = true) }
    }

    // ---------- chain switch ----------

    private suspend fun switchChain(
        params: JsonElement?,
        origin: DappOrigin,
        requestGeneration: Long,
    ): JsonElement {
        val targetId = DappParams.chainIdParam(params)
        val target = Chain.BUILT_INS.firstOrNull { it.chainId == targetId }
            ?: throw DappError.unrecognizedChain(targetId)
        // AQ01: chain switch/add is a connected-site action.
        // An unconnected page must not move the wallet network
        // (or learn that a switch sheet exists) before connect.
        connectedAddressOrNull(origin)
            ?: throw DappError.unauthorized(
                "Connect this site before switching networks.",
            )
        if (targetId == _state.value.chainId) return JsonNull
        checkCooldown(origin, "wallet_switchEthereumChain")
        val pending = SwitchChainPending(
            origin, requestGeneration, _state.value.chain, target,
        )
        awaitApproval(pending, pending.result)
        return JsonNull
    }

    fun approveSwitchChain(pending: SwitchChainPending) {
        try {
            revalidate(pending)
            connectedAddressOrNull(pending.origin)
                ?: throw DappError.unauthorized(
                    "Connect this site before switching networks.",
                )
            _state.value = _state.value.copy(chainId = pending.to.chainId)
            val connected = _state.value.connectedAddress
            if (connected != null) {
                permissions[pending.origin.key] = DappPermission(
                    pending.origin.key, connected, pending.to.chainId,
                    permissions[pending.origin.key]?.grantedAtMs
                        ?: System.currentTimeMillis(),
                )
                store.savePermissions(permissions)
            }
            emit(
                "chainChanged",
                JsonPrimitive(Hex.toQuantity(BigInteger.valueOf(pending.to.chainId))),
            )
            pending.result.complete(Unit)
        } catch (e: DappError) {
            pending.result.completeExceptionally(e)
        }
    }

    // ---------- signing ----------

    private fun requireConnectedAccount(origin: DappOrigin, claimed: String): String {
        val connected = connectedAddressOrNull(origin)
            ?: throw DappError.unauthorized("Connect this site first.")
        if (!claimed.equals(connected, ignoreCase = true)) {
            throw DappError.unauthorized(
                "The requested account is not the connected account.",
            )
        }
        return connected
    }

    private suspend fun personalSign(
        params: JsonElement?,
        origin: DappOrigin,
        requestGeneration: Long,
    ): JsonElement {
        val (message, claimed) = DappParams.personalSign(params)
        val account = requireConnectedAccount(origin, claimed)
        val readable = DappSigning.readableMessage(message)
        // SIWE mismatch blocks before any sheet (C20).
        if (readable != null) {
            SiwePolicy.parse(readable)?.let { siwe ->
                val reason = SiwePolicy.blockReason(
                    siwe, origin.host, account, _state.value.chainId,
                    System.currentTimeMillis() / 1000,
                )
                if (reason != null) {
                    notice(reason)
                    throw DappError.invalidParams(reason)
                }
            }
        }
        checkCooldown(origin, "personal_sign")
        val risks = mutableListOf<DappRisk>()
        if (readable == null) {
            risks += DappRisk(
                "Unreadable message",
                "This message is not readable text. Signing it could " +
                    "authorise something off-chain that you cannot see.",
                requiresAck = true,
            )
        } else if (message.size == 32) {
            risks += DappRisk(
                "Hash-looking message",
                "This 32-byte message could authorise something off-chain.",
                requiresAck = false,
            )
        }
        val pending = PersonalSignPending(
            origin, requestGeneration, account, _state.value.chain,
            message, readable, risks,
        )
        return JsonPrimitive(awaitApproval(pending, pending.result))
    }

    /**
     * UI approve. Throws [StepUpRequiredException] when the
     * step-up challenge was raised — the sheet stays open and
     * the user confirms again after completing it (the same
     * contract as Send).
     */
    fun approvePersonalSign(pending: PersonalSignPending) {
        revalidate(pending)
        requireConnectedAccount(pending.origin, pending.account)
        val plainLogin = pending.readable != null &&
            SiwePolicy.parse(pending.readable) == null
        host.requireStepUp(
            "dapp-sign",
            if (plainLogin) StepUpValue.NotApplicable else StepUpValue.Unpriceable,
        )
        val signer = host.signer()
        try {
            val signature = DappSigning.signHashHex(
                signer, DappSigning.personalSignDigest(pending.message),
            )
            pending.result.complete(signature)
        } catch (e: Exception) {
            pending.result.completeExceptionally(
                DappError.internal("Signing failed."),
            )
        } finally {
            (signer as? AutoCloseable)?.close()
        }
    }

    private suspend fun typedSign(
        params: JsonElement?,
        origin: DappOrigin,
        requestGeneration: Long,
    ): JsonElement {
        val (claimed, obj) = DappParams.typedData(params)
        val account = requireConnectedAccount(origin, claimed)
        val typed = Eip712.parse(obj)
        val domainChain = Eip712.domainChainId(typed)
        // B19: typed data with no domain chainId is replayable
        // across networks; it is blocked, not ack-warned.
        if (domainChain == null) {
            val reason = "This typed data does not name a network, so the " +
                "signature could be replayed on other networks. It was blocked."
            notice(reason)
            throw DappError(4901, reason)
        }
        if (domainChain != _state.value.chainId) {
            val reason = "This typed data is for a different network " +
                "(chain $domainChain) than the connected one. It was blocked."
            notice(reason)
            throw DappError(4901, reason)
        }
        // Prove the digest is computable before showing a
        // sheet — undecodable typed data is refused, never
        // signed blind (C19).
        Eip712.digest(typed)
        checkCooldown(origin, "eth_signTypedData_v4")
        val pending = TypedSignPending(
            origin, requestGeneration, account, _state.value.chain, typed,
            DappRiskPolicy.typedDataRisks(typed, _state.value.chainId),
            DappRiskPolicy.typedDataLines(typed),
        )
        return JsonPrimitive(awaitApproval(pending, pending.result))
    }

    fun approveTypedSign(pending: TypedSignPending) {
        revalidate(pending)
        requireConnectedAccount(pending.origin, pending.account)
        host.requireStepUp("dapp-typed", StepUpValue.Unpriceable)
        val signer = host.signer()
        try {
            val signature = DappSigning.signHashHex(
                signer, Eip712.digest(pending.typed),
            )
            pending.result.complete(signature)
        } catch (e: DappError) {
            pending.result.completeExceptionally(e)
        } catch (e: Exception) {
            pending.result.completeExceptionally(DappError.internal("Signing failed."))
        } finally {
            (signer as? AutoCloseable)?.close()
        }
    }

    // ---------- transactions ----------

    private suspend fun sendTransaction(
        params: JsonElement?,
        origin: DappOrigin,
        requestGeneration: Long,
    ): JsonElement {
        val request = DappParams.sendTransaction(params)
        val account = requireConnectedAccount(origin, request.from)
        if (request.chainId != null && request.chainId != _state.value.chainId) {
            throw DappError.chainDisconnected()
        }
        checkCooldown(origin, "eth_sendTransaction")
        val risks = DappRiskPolicy.txRisks(request.to, request.value, request.data)
            .toMutableList()
        // B18 wave 2: surface EIP-7702 delegation on the
        // sender and the recipient before the sheet. An
        // unreadable code check is named as an ack risk,
        // never a silent pass.
        for ((label, address) in listOf(
            "Your account" to account,
            "The recipient" to request.to,
        )) {
            val code = runCatching {
                withTimeoutOrNull(READ_TIMEOUT_MS) {
                    rpcFor(_state.value.chain).call(
                        "eth_getCode",
                        buildJsonArray {
                            add(JsonPrimitive(address))
                            add(JsonPrimitive("latest"))
                        },
                    )
                }?.let { (it as? JsonPrimitive)?.contentOrNull }
            }.getOrNull()
            val delegation = DappRiskPolicy.delegationRisk(code)
            when {
                delegation != null -> risks += delegation.copy(
                    title = "$label: ${delegation.title}",
                )
                code == null -> risks += DappRisk(
                    "Delegation check unavailable",
                    "$label could not be checked for EIP-7702 " +
                        "delegation (0xef0100 code).",
                    requiresAck = true,
                )
            }
        }
        if (host.allowlistOn() &&
            !request.to.equals(account, ignoreCase = true)
        ) {
            risks += DappRisk(
                "Trusted-address mode is on",
                "The recipient ${DappRiskPolicy.short(request.to)} is not " +
                    "confirmed as trusted for this request.",
                requiresAck = true,
            )
        }
        val listingBinding = expectedListing?.let { expected ->
            Seaport.binding(
                expected = expected,
                chainId = _state.value.chainId,
                to = request.to,
                value = request.value,
                data = request.data,
                buyer = account,
            )
        }
        if (listingBinding != null &&
            listingBinding.verdict != Seaport.Verdict.MATCH
        ) {
            risks += DappRisk(
                "Listing check did not match",
                listingBinding.line,
                requiresAck = true,
            )
        }
        val pending = SendTxPending(
            origin, requestGeneration, account, _state.value.chain, request, risks,
            listingBinding = listingBinding,
        )
        return JsonPrimitive(awaitApproval(pending, pending.result))
    }

    private suspend fun prepareTx(pending: SendTxPending) {
        try {
            val intent = sendService.prepare(
                chain = pending.chain,
                from = pending.account,
                to = pending.request.to,
                value = pending.request.value,
                data = pending.request.data,
                gasLimitOverride = pending.request.gasLimit,
            )
            val screenOff = !host.screeningOn()
            val screen = if (screenOff) {
                null
            } else {
                runCatching {
                    AddressScreen.screen(pending.chain.chainId, pending.request.to)
                }.getOrNull()
            }
            pending.prep.value = TxPrep.Ready(
                intent = intent,
                changes = SimulationChanges.changes(
                    pending.chain, pending.account, pending.request.to,
                    pending.request.value, pending.request.data,
                ),
                screen = screen,
                screenOff = screenOff,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SendBlockedException) {
            pending.prep.value = TxPrep.Failed(cleanPrepareMessage(e))
        } catch (e: Exception) {
            pending.prep.value = TxPrep.Failed(
                "This transaction could not be prepared. It may revert or " +
                    "the network may be unavailable.",
            )
        }
    }

    private fun cleanPrepareMessage(e: SendBlockedException): String {
        val text = e.message.orEmpty()
        return when {
            "Insufficient balance" in text ->
                "Insufficient balance for this transaction plus network fees."
            "zero address" in text ->
                "The zero address can't receive funds — anything sent there is lost."
            "revert" in text.lowercase() ->
                "This transaction would fail on-chain, so it was not offered for signing."
            else -> "This transaction could not be prepared safely."
        }
    }

    /** Extra ack demanded by the screening verdict (C18). */
    fun screenRequiresAck(prep: TxPrep.Ready): Boolean {
        if (prep.screenOff) return false
        val screen = prep.screen ?: return true
        return screen.level == ScreenLevel.DANGER ||
            screen.level == ScreenLevel.CAUTION ||
            (screen.level == ScreenLevel.UNAVAILABLE &&
                screen.failure == FailureKind.PERMANENT)
    }

    /**
     * UI approve (swipe or tap, one enablement). Step-up
     * challenge propagates as [StepUpRequiredException] with
     * the sheet kept open; every other failure rejects the
     * page request cleanly and closes the sheet.
     */
    fun approveSendTx(pending: SendTxPending) {
        val prep = pending.prep.value as? TxPrep.Ready
            ?: throw DappError.internal("Transaction is not prepared yet.")
        revalidate(pending)
        requireConnectedAccount(pending.origin, pending.account)
        if (_state.value.chainId != pending.chain.chainId) {
            throw DappError.chainDisconnected()
        }
        host.requireStepUp("dapp-tx", StepUpValue.Unpriceable)
        val signer = host.signer()
        scope.launch {
            try {
                val hash = sendService.execute(pending.chain, prep.intent, signer)
                pending.result.complete(hash)
            } catch (e: CancellationException) {
                pending.result.completeExceptionally(DappError.internal())
                throw e
            } catch (e: Exception) {
                notice("The transaction could not be sent. Nothing was signed " +
                    "for broadcast; check Activity before retrying.")
                pending.result.completeExceptionally(
                    DappError.internal("The transaction could not be sent."),
                )
            }
        }
    }

    /** UI reject (button, dismiss, back — all the same). */
    fun reject(pending: Pending) {
        rejectCooldownUntil[cooldownKey(pending)] =
            System.currentTimeMillis() + REJECT_COOLDOWN_MS
        if (pending is SendTxPending) pending.prepJob?.cancel()
        completeWithError(pending, DappError.userRejected())
    }

    companion object {
        const val APPROVAL_TIMEOUT_MS = 180_000L
        const val READ_TIMEOUT_MS = 30_000L
        const val REJECT_COOLDOWN_MS = 5_000L
        const val RATE_WINDOW_MS = 10_000L
        const val RATE_MAX = 120
        const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    }
}
