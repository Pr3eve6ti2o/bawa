package com.bawa.wallet.data

import com.bawa.wallet.core.Validation
import com.bawa.wallet.data.network.HttpStatusException
import com.bawa.wallet.data.network.HttpTransport
import com.bawa.wallet.data.network.OkHttpHttpTransport
import com.bawa.wallet.data.network.getText
import com.bawa.wallet.data.network.postJsonText
import java.math.BigInteger
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// Live native + token balances (Step 5, Lane B). Mirrors the web's
// adapters (apps/web/src/wallet/adapters/): EVM eth_getBalance and
// ERC-20 balanceOf over the chain's registry RPCs in order (first 200
// wins), Solana getBalance, SPL getAccountInfo on the derived ATA
// (SolanaAddress.kt), TRON Trongrid -> PublicNode, TON TonCenter
// -> TonAPI (Jetton balances via TonAPI), BTC/LTC Esplora, DOGE
// SoChain -> BlockCypher. Keyless sources only; a chain with no
// keyless source answers Unavailable with the reason, never $0.00
// and never an invented balance. Read-only throughout: no signing,
// no broadcast, no funds moved.
//
// The BalanceRepository contract covers the native balance only, so
// token balances live on the extra tokenBalance/tokenBalances methods
// below (same transport, same sweep rules).

class LiveBalanceRepository(
    private val registry: ChainRegistry,
    private val tokens: TokenRepository,
    private val transport: HttpTransport = OkHttpHttpTransport()
) : BalanceRepository {

    override suspend fun balance(chainId: String, address: String): BalanceResult {
        val chain = registry.chainById(chainId)
            ?: return BalanceResult.Unavailable(
                "Unknown chain \"$chainId\": no balance source is configured."
            )
        return try {
            when (chainId) {
                "sol" -> solBalance(chain, address)
                "trx" -> tronBalance(chain, address)
                "ton" -> tonBalance(chain, address)
                "btc", "ltc" -> esploraBalance(chain, address)
                "doge" -> dogeBalance(chain, address)
                else -> if (chain.evmChainId != null) {
                    evmBalance(chain, address)
                } else {
                    BalanceResult.Unavailable(
                        "No keyless balance source covers ${chain.name} yet, " +
                            "so no balance can be shown."
                    )
                }
            }
        } catch (e: Exception) {
            BalanceResult.Unavailable(
                "Balance lookup failed for ${chain.name}: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    // --- Native balances -------------------------------------------------

    private suspend fun evmBalance(chain: ChainRecord, address: String): BalanceResult {
        if (!isEvmAddress(address)) {
            return BalanceResult.Unavailable("Invalid Ethereum address.")
        }
        val result = sweepJsonRpc(
            chain.rpcEndpoints,
            "eth_getBalance",
            buildJsonArray {
                add(JsonPrimitive(address))
                add(JsonPrimitive("latest"))
            },
            expectedChainId = chain.evmChainId
        ) ?: return BalanceResult.Unavailable(
            "All RPC endpoints failed for ${chain.name}; no balance could be read."
        )
        val raw = try {
            hexToBigInteger(result.jsonPrimitive.content)
        } catch (e: Exception) {
            null
        }
            ?: return BalanceResult.Unavailable(
                "The RPC answer for ${chain.name} was not a balance."
            )
        return BalanceResult.Available(raw.toString(), chain.decimals)
    }

    private suspend fun solBalance(chain: ChainRecord, address: String): BalanceResult {
        // The address goes straight into the RPC call: a malformed
        // one must refuse here, not be sent to the endpoint.
        if (!Validation.isValidSolana(address)) {
            return BalanceResult.Unavailable("Not a valid Solana address.")
        }
        val result = sweepJsonRpc(
            chain.rpcEndpoints,
            "getBalance",
            buildJsonArray { add(JsonPrimitive(address)) }
        ) ?: return BalanceResult.Unavailable(
            "All RPC endpoints failed for ${chain.name}; no balance could be read."
        )
        // getBalance answers { context, value: <lamports> }.
        val value = try {
            result.jsonObject.numberStringField("value")
        } catch (e: Exception) {
            null
        }
            ?: return BalanceResult.Unavailable(
                "The Solana RPC answer was not a balance."
            )
        return BalanceResult.Available(BigInteger(value).toString(), chain.decimals)
    }

    private suspend fun tronBalance(chain: ChainRecord, address: String): BalanceResult {
        if (!isTronAddress(address)) {
            return BalanceResult.Unavailable("Invalid TRON address.")
        }
        // Trongrid first, then the PublicNode full node — the web's
        // 2026-11-28 fallback order (Trongrid's keyless tier 429s the
        // shared egress IP; TronScan 405s triggerconstantcontract and
        // is never used here). Each registry endpoint is tried in the
        // shape its host serves.
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                val balance = if (base.contains("trongrid.io")) {
                    tronGridBalance(base, address)
                } else {
                    publicNodeTronBalance(base, address)
                }
                if (balance != null) {
                    return BalanceResult.Available(balance, chain.decimals)
                }
                lastError = "unexpected response shape from $base"
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
            }
        }
        return BalanceResult.Unavailable(
            "All TRON endpoints failed; no balance could be read." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    /** Trongrid GET /v1/accounts/{address}: data[0].balance in SUN; an empty data list is an exact zero. */
    private suspend fun tronGridBalance(base: String, address: String): String? {
        val text = transport.getText("$base/v1/accounts/$address")
        val root = parseJsonObject(text) ?: return null
        val data = try {
            root["data"]?.jsonArray
        } catch (e: Exception) {
            null
        } ?: return null
        if (data.isEmpty()) return "0"
        val first = try {
            data[0].jsonObject
        } catch (e: Exception) {
            null
        } ?: return null
        // A present account object without a balance field is a malformed
        // answer, not a zero: fail closed so the sweep tries the next
        // endpoint instead of reporting an exact "0".
        return first.numberStringField("balance")?.let { BigInteger(it).toString() }
    }

    /** PublicNode POST /wallet/getaccount {address, visible:true}: {balance} in SUN; {} is an exact zero. */
    private suspend fun publicNodeTronBalance(base: String, address: String): String? {
        val body = buildJsonObject {
            put("address", address)
            put("visible", true)
        }.toString()
        val text = transport.postJsonText("$base/wallet/getaccount", body)
        val root = parseJsonObject(text) ?: return null
        if (root.stringField("Error") != null) return null
        val returned = root.stringField("address")
        if (returned != null && returned != address) return null
        // {} is an exact zero (unfunded account); any other object
        // without a balance field is malformed — fail closed.
        val balance = root.numberStringField("balance")
            ?: return if (root.isEmpty()) "0" else null
        return BigInteger(balance).toString()
    }

    private suspend fun tonBalance(chain: ChainRecord, address: String): BalanceResult {
        if (!isTonAddress(address)) {
            return BalanceResult.Unavailable("Invalid TON address.")
        }
        // TonCenter JSON-RPC first (the registry endpoint), then the
        // TonAPI REST account read — the web's fallback order.
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                val result = jsonRpcCall(transport, base, "getAddressBalance", buildJsonObject {
                    put("address", address)
                })
                val balance = try {
                    result.jsonPrimitive.content
                } catch (e: Exception) {
                    null
                }?.takeIf { it.matches(Regex("\\d+")) }
                if (balance != null) {
                    return BalanceResult.Available(BigInteger(balance).toString(), chain.decimals)
                }
                lastError = "unexpected response shape from $base"
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
            }
        }
        try {
            val text = transport.getText("$TONAPI_BASE_URL/v2/accounts/$address")
            val balance = parseJsonObject(text)?.stringField("balance")
                ?.takeIf { it.matches(Regex("\\d+")) }
            if (balance != null) {
                return BalanceResult.Available(BigInteger(balance).toString(), chain.decimals)
            }
        } catch (e: Exception) {
            lastError = "${e.message ?: e.javaClass.simpleName} ($TONAPI_BASE_URL)"
        }
        return BalanceResult.Unavailable(
            "All TON endpoints failed; no balance could be read." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    private suspend fun esploraBalance(chain: ChainRecord, address: String): BalanceResult {
        // mempool.space / blockstream.info (BTC) and litecoinspace.org
        // (LTC): GET /address/{address} -> chain_stats funded - spent.
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                val text = transport.getText("$base/address/$address")
                val stats = parseJsonObject(text)?.objectField("chain_stats")
                if (stats == null) {
                    lastError = "unexpected response shape from $base"
                    continue
                }
                val funded = stats.numberStringField("funded_txo_sum")
                val spent = stats.numberStringField("spent_txo_sum")
                if (funded == null || spent == null) {
                    lastError = "unexpected response shape from $base"
                    continue
                }
                val balance = BigInteger(funded).subtract(BigInteger(spent))
                return BalanceResult.Available(balance.toString(), chain.decimals)
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
            }
        }
        return BalanceResult.Unavailable(
            "All ${chain.name} endpoints failed; no balance could be read." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    private suspend fun dogeBalance(chain: ChainRecord, address: String): BalanceResult {
        // SoChain first, then BlockCypher — the web's order. Both bases
        // come from the chain's registry endpoints (F16), and the
        // answer is parsed once, not twice.
        val sochainBase = chain.rpcEndpoints.firstOrNull { it.contains("sochain.com") }
        if (sochainBase != null) {
            try {
                val text = transport.getText("$sochainBase/balance/DOGE/$address")
                val root = parseJsonObject(text)
                val data = root?.objectField("data")
                val confirmed = data?.stringField("confirmed")
                if (root?.stringField("status") == "success" && confirmed != null) {
                val koinu = decimalToBaseUnits(confirmed, chain.decimals)
                    ?: return BalanceResult.Unavailable(
                        "The SoChain answer for Dogecoin was not a balance."
                    )
                return BalanceResult.Available(koinu.toString(), chain.decimals)
            }
            } catch (e: Exception) {
                // Fall through to BlockCypher.
            }
        }
        val blockcypherBase = chain.rpcEndpoints.firstOrNull { it.contains("blockcypher.com") }
            ?: return BalanceResult.Unavailable(
                "All Dogecoin endpoints failed; no balance could be read."
            )
        try {
            val text = transport.getText("$blockcypherBase/addrs/$address/balance")
            val balance = parseJsonObject(text)?.numberStringField("balance")
            if (balance != null) {
                return BalanceResult.Available(BigInteger(balance).toString(), chain.decimals)
            }
        } catch (e: Exception) {
            return BalanceResult.Unavailable(
                "All Dogecoin endpoints failed; no balance could be read. " +
                    "Last error: ${e.message ?: e.javaClass.simpleName}"
            )
        }
        return BalanceResult.Unavailable(
            "All Dogecoin endpoints failed; no balance could be read."
        )
    }

    // --- Token balances --------------------------------------------------

    /**
     * Balance of one curated token for [address]. ERC-20 on EVM chains
     * (eth_call balanceOf), TRC-20 on TRON (triggerconstantcontract),
     * SPL on Solana (getAccountInfo on the derived ATA) and Jetton on
     * TON (TonAPI). A missing SPL account or a missing Jetton wallet
     * (TonAPI 404) is an exact zero, not an error.
     */
    suspend fun tokenBalance(token: TokenRecord, address: String): BalanceResult {
        val chain = registry.chainById(token.chain)
            ?: return BalanceResult.Unavailable(
                "Unknown chain \"${token.chain}\": no token balance source is configured."
            )
        return try {
            when {
                token.chain == "trx" -> tronTokenBalance(token, chain, address)
                token.chain == "sol" -> splTokenBalance(token, chain, address)
                token.chain == "ton" -> jettonTokenBalance(token, address)
                chain.evmChainId != null -> evmTokenBalance(token, chain, address)
                else -> BalanceResult.Unavailable(
                    "Token balances for ${chain.name} are not supported yet, " +
                        "so no ${token.symbol} balance can be shown."
                )
            }
        } catch (e: Exception) {
            BalanceResult.Unavailable(
                "Token balance lookup failed for ${token.symbol} on ${chain.name}: " +
                    (e.message ?: e.javaClass.simpleName)
            )
        }
    }

    /** Balances of every curated token on [chainId] for [address]. */
    override suspend fun tokenBalances(
        chainId: String,
        address: String
    ): List<Pair<TokenRecord, BalanceResult>> {
        return tokens.tokensForChain(chainId).map { it to tokenBalance(it, address) }
    }

    private suspend fun evmTokenBalance(
        token: TokenRecord,
        chain: ChainRecord,
        address: String
    ): BalanceResult {
        if (!isEvmAddress(address)) {
            return BalanceResult.Unavailable("Invalid Ethereum address.")
        }
        if (!isEvmAddress(token.contract)) {
            return BalanceResult.Unavailable("Invalid token contract address.")
        }
        val data = BALANCE_OF_SELECTOR + paddedAddressWord(address)
        val result = sweepEthCall(chain.rpcEndpoints, token.contract, data, chain.evmChainId)
            ?: return BalanceResult.Unavailable(
                "All RPC endpoints failed for ${chain.name}; " +
                    "no ${token.symbol} balance could be read."
            )
        val raw = try {
            hexToBigInteger(result.jsonPrimitive.content)
        } catch (e: Exception) {
            null
        }
            ?: return BalanceResult.Unavailable(
                "The RPC answer for ${token.symbol} was not a balance."
            )
        return BalanceResult.Available(raw.toString(), token.decimals)
    }

    private suspend fun tronTokenBalance(
        token: TokenRecord,
        chain: ChainRecord,
        address: String
    ): BalanceResult {
        if (!isTronAddress(address)) {
            return BalanceResult.Unavailable("Invalid TRON address.")
        }
        val ownerHex = tronAddressToHex(address)
            ?: return BalanceResult.Unavailable("Invalid TRON address.")
        val contractHex = tronAddressToHex(token.contract)
            ?: return BalanceResult.Unavailable("Invalid TRON token contract address.")
        val parameter = ownerHex.removePrefix("41").padStart(64, '0')
        var lastError: String? = null
        for (base in chain.rpcEndpoints) {
            try {
                val body = buildJsonObject {
                    put("owner_address", ownerHex)
                    put("contract_address", contractHex)
                    put("function_selector", "balanceOf(address)")
                    put("parameter", parameter)
                    put("visible", false)
                }.toString()
                val text = transport.postJsonText("$base/wallet/triggerconstantcontract", body)
                val root = parseJsonObject(text)
                if (root == null) {
                    lastError = "unexpected response shape from $base"
                    continue
                }
                val resultObj = root.objectField("result")
                // TronGrid answers result: { result: true } (boolean).
                val resultOk = try {
                    resultObj?.get("result")?.jsonPrimitive?.content == "true"
                } catch (e: Exception) {
                    false
                }
                val constant = try {
                    root["constant_result"]?.jsonArray
                } catch (e: Exception) {
                    null
                }
                if (!resultOk || constant == null || constant.isEmpty()) {
                    lastError = "unexpected response shape from $base"
                    continue
                }
                val hex = constant[0].jsonPrimitive.content
                val raw = hexToBigInteger(hex)
                if (raw == null) {
                    lastError = "unexpected response shape from $base"
                    continue
                }
                return BalanceResult.Available(raw.toString(), token.decimals)
            } catch (e: Exception) {
                lastError = "${e.message ?: e.javaClass.simpleName} ($base)"
            }
        }
        return BalanceResult.Unavailable(
            "All TRON endpoints failed; no ${token.symbol} balance could be read." +
                (lastError?.let { " Last error: $it" } ?: "")
        )
    }

    /**
     * SPL token balance: the owner's associated token account (ATA)
     * for the mint, read with getAccountInfo (jsonParsed) swept over
     * the chain's registry RPCs. Ports the web's fetchSplTokenBalance
     * (apps/web/src/wallet/adapters/token-balances.ts): no account at
     * the ATA means the owner holds none of this token — an exact
     * zero, not an error. A token account whose parsed owner is not
     * the queried owner is a derivation drift, not a balance — it
     * fails loudly as Unavailable. A malformed answer (no `value`
     * key at all) is Unavailable too, never a zero (L-18). Decimals come from the registry
     * TokenRecord, not from on-chain metadata.
     */
    private suspend fun splTokenBalance(
        token: TokenRecord,
        chain: ChainRecord,
        address: String
    ): BalanceResult {
        val ata = deriveAssociatedTokenAddress(address, token.contract)
            ?: return BalanceResult.Unavailable(
                "Invalid Solana owner or token mint address."
            )
        val result = sweepJsonRpc(
            chain.rpcEndpoints,
            "getAccountInfo",
            buildJsonArray {
                add(JsonPrimitive(ata))
                add(buildJsonObject { put("encoding", "jsonParsed") })
            }
        ) ?: return BalanceResult.Unavailable(
            "All RPC endpoints failed for ${chain.name}; " +
                "no ${token.symbol} balance could be read."
        )
        // getAccountInfo answers { context, value } — value is null
        // when the account does not exist: an exact zero. (L-18: a
        // missing `value` key is a malformed answer, not a balance —
        // it must never read as zero.)
        val obj = try {
            result.jsonObject
        } catch (e: Exception) {
            null
        }
        if (obj == null || !obj.containsKey("value")) {
            return BalanceResult.Unavailable(
                "The RPC answer for ${token.symbol} was not a balance."
            )
        }
        val value = obj["value"]
        if (value == null || value is JsonNull) {
            return BalanceResult.Available("0", token.decimals)
        }
        val info = try {
            value.jsonObject.objectField("data")
                ?.objectField("parsed")?.objectField("info")
        } catch (e: Exception) {
            null
        }
        val amount = info?.objectField("tokenAmount")?.stringField("amount")
        val owner = info?.stringField("owner")
        if (amount == null || !amount.matches(Regex("[0-9]+")) || owner != address) {
            return BalanceResult.Unavailable(
                "The RPC answer for ${token.symbol} was not a balance for this owner."
            )
        }
        return BalanceResult.Available(BigInteger(amount).toString(), token.decimals)
    }

    /**
     * Jetton token balance via TonAPI: GET /v2/accounts/{owner}/
     * jettons/{master} answers {"balance": "<base units>"}. Ports the
     * web's fetchJettonTokenBalance: a 404 means the owner has no
     * jetton wallet for this master — an exact zero, not an error
     * (probed live 2026-12-01: the fixture TON address has no USD₮
     * jetton wallet and TonAPI answers 404). Any other failure is
     * Unavailable. Decimals come from the registry TokenRecord.
     */
    private suspend fun jettonTokenBalance(
        token: TokenRecord,
        address: String
    ): BalanceResult {
        if (!isTonAddress(address)) {
            return BalanceResult.Unavailable("Invalid TON address.")
        }
        val url = "$TONAPI_BASE_URL/v2/accounts/$address/jettons/${token.contract}"
        val text = try {
            transport.getText(url)
        } catch (e: HttpStatusException) {
            if (e.statusCode == 404) {
                return BalanceResult.Available("0", token.decimals)
            }
            return BalanceResult.Unavailable(
                "TonAPI answered HTTP ${e.statusCode} for ${token.symbol}; " +
                    "no ${token.symbol} balance could be read."
            )
        } catch (e: Exception) {
            return BalanceResult.Unavailable(
                "TonAPI could not be reached for ${token.symbol}: " +
                    (e.message ?: e.javaClass.simpleName)
            )
        }
        val balance = parseJsonObject(text)?.stringField("balance")
        if (balance == null || !balance.matches(Regex("[0-9]+"))) {
            return BalanceResult.Unavailable(
                "The TonAPI answer for ${token.symbol} was not a balance."
            )
        }
        return BalanceResult.Available(BigInteger(balance).toString(), token.decimals)
    }

    // --- Shared JSON-RPC sweep -------------------------------------------

    /**
     * One JSON-RPC call swept across [endpoints] in order; the first
     * endpoint that answers HTTP 200 with a result (and no error) wins.
     * When [expectedChainId] is given, the winning endpoint must also
     * answer eth_chainId with it — a wrong-chain endpoint answers
     * balances for the wrong chain, so a mismatch (or a failed check)
     * disqualifies it and the sweep moves on. Mirrors the web's
     * getChainId / assertNetworkId check. Returns the raw result
     * element, or null when every endpoint failed.
     */
    private suspend fun sweepJsonRpc(
        endpoints: List<String>,
        method: String,
        params: JsonArray,
        expectedChainId: Int? = null
    ): JsonElement? {
        for (base in endpoints) {
            try {
                val result = jsonRpcCall(transport, base, method, params)
                if (expectedChainId != null && !chainIdMatches(base, expectedChainId)) {
                    continue
                }
                return result
            } catch (e: Exception) {
                continue
            }
        }
        return null
    }

    /** True when [base] answers eth_chainId with [expected]. */
    private suspend fun chainIdMatches(base: String, expected: Int): Boolean {
        return try {
            val result = jsonRpcCall(transport, base, "eth_chainId", buildJsonArray { })
            hexToBigInteger(result.jsonPrimitive.content) == BigInteger.valueOf(expected.toLong())
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun sweepEthCall(
        endpoints: List<String>,
        to: String,
        data: String,
        expectedChainId: Int? = null
    ): JsonElement? {
        val params = buildJsonArray {
            add(buildJsonObject {
                put("to", to)
                put("data", data)
            })
            add(JsonPrimitive("latest"))
        }
        return sweepJsonRpc(endpoints, "eth_call", params, expectedChainId)
    }

    companion object {
        const val TONAPI_BASE_URL = "https://tonapi.io"

        /** ERC-20 balanceOf(address) selector. */
        const val BALANCE_OF_SELECTOR = "0x70a08231"

        fun isTronAddress(address: String): Boolean {
            if (address.length != 34 || !address.startsWith("T")) return false
            if (!address.all { it in "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz" }) {
                return false
            }
            // DA-017: shape alone is not an address — the base58check
            // checksum must verify, or a mistyped address would pass
            // the gate and query a stranger's account downstream.
            return base58CheckToHex(address) != null
        }

        fun isTonAddress(address: String): Boolean {
            // 1D-F01: shape alone is not an address (the DA-017 TRON
            // lesson, same file). The old check accepted any 48-char
            // EQ/UQ string, so a single mistyped character passed the
            // gate and the balance/jetton/history calls queried a
            // stranger's account. Validation.isValidTonFriendly
            // base64-decodes and checks the flags byte, the workchain
            // byte and the CRC16; the raw form is validated too.
            return Validation.isValidTon(address)
        }

        /**
         * DA-017: TRON base58 address to hex (0x41 + 20 bytes, 42 hex
         * chars), checksum verified and stripped, or null when the
         * address is not a well-formed TRON address.
         *
         * The old form required 50 hex chars — the 25-byte base58check
         * decode INCLUDING the 4 checksum bytes — and returned it as
         * the "hex address". The balanceOf call site then built its
         * ABI word from that string, so the word's low 20 bytes were
         * the last 16 bytes of the real address plus the checksum: the
         * sole TRX token (USDT) queried a different, almost certainly
         * empty account and could return an authoritative-looking
         * zero. The call site is unchanged — with a 42-char hex,
         * removePrefix("41").padStart(64, '0') is the right account.
         */
        fun tronAddressToHex(address: String): String? {
            if (!isTronAddress(address)) return null
            val hex = base58CheckToHex(address) ?: return null
            if (hex.length != 42 || !hex.startsWith("41")) return null
            return hex
        }
    }
}
