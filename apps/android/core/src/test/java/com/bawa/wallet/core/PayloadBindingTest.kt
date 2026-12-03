package com.bawa.wallet.core

import com.google.protobuf.ByteString
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import wallet.core.jni.proto.Bitcoin
import wallet.core.jni.proto.Ethereum
import wallet.core.jni.proto.Tron

/**
 * DA-015: unit tests for the payload binding (PayloadBinding).
 *
 * The binding is deliberately pure Kotlin + protobuf parsing, so
 * these tests run on the JVM without the native Trust Wallet Core
 * library — CoreWalletEngine itself cannot be constructed in a JVM
 * unit test (its init loads the .so).
 *
 * Fixture addresses (checksum-verified):
 * - BTC: Fixtures.BTC_ADDRESS_0 plus bc1q/tb1q addresses computed
 *   for the program 0011223344556677889900aabbccddeeff00112233
 *   (mainnet bc1qqqgjyv6y24n80zyeqz4thnxaamlsqyfzxvdcy70w,
 *   testnet tb1qqqgjyv6y24n80zyeqz4thnxaamlsqyfzxvhfp60v).
 * - ETH: Fixtures.ETH_ADDRESS_0; the mismatch recipient is the
 *   well-known 0x742d35Cc6634C0532925a3b844Bc454e4438f44e.
 * - TRX: Fixtures.TRX_ADDRESS_0 / TRX_ADDRESS_1 (hex forms
 *   4159b2f14f54513afa5b324aabd5c70362e7aa0836 and
 *   41e59e20e6d2e1a3578498594574b0e9aa792261f2).
 */
class PayloadBindingTest {

    companion object {
        private const val BTC_RECIPIENT = "bc1qqqgjyv6y24n80zyeqz4thnxaamlsqyfzxvdcy70w"
        private const val BTC_TESTNET = "tb1qqqgjyv6y24n80zyeqz4thnxaamlsqyfzxvhfp60v"
        private const val ETH_OTHER = "0x742d35Cc6634C0532925a3b844Bc454e4438f44e"
        private const val BTC_GENESIS = "1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa"
        private const val TRX_HEX_0 = "4159b2f14f54513afa5b324aabd5c70362e7aa0836"
        private const val TRX_HEX_1 = "41e59e20e6d2e1a3578498594574b0e9aa792261f2"
    }

    private fun btcPayload(
        network: String = "mainnet",
        recipient: String = BTC_RECIPIENT,
        amount: String = "100000",
        feeEstimate: String = "500",
        maxFee: String = "500",
        assetId: String = "btc",
        sender: String = Fixtures.BTC_ADDRESS_0,
        bytes: ByteArray = btcBytes(),
        utxoOutpoints: List<String> = emptyList(),
    ) = FrozenPayload(
        walletId = "wallet-1",
        chain = Chain.BTC,
        network = network,
        senderAddress = sender,
        derivationPath = "m/84'/0'/0'/0/0",
        recipientAddress = recipient,
        assetId = assetId,
        amount = amount,
        feeEstimate = feeEstimate,
        maxFee = maxFee,
        utxoOutpoints = utxoOutpoints,
        signingInputBytes = bytes,
        decodedSummary = "send 100000 sats",
    )

    private fun btcBytes(
        toAddress: String = BTC_RECIPIENT,
        amount: Long = 100000L,
        byteFee: Long = 10L,
        plan: Boolean = false,
        useMaxAmount: Boolean = false,
        extraOutputs: Boolean = false,
        opReturn: Boolean = false,
        privateKey: Boolean = false,
        utxos: List<String> = emptyList(),
    ): ByteArray {
        val builder = Bitcoin.SigningInput.newBuilder()
            .setToAddress(toAddress)
            .setAmount(amount)
            .setByteFee(byteFee)
            .setUseMaxAmount(useMaxAmount)
        if (privateKey) {
            builder.addPrivateKey(ByteString.copyFrom(byteArrayOf(0x01, 0x02, 0x03)))
        }
        for (outpoint in utxos) {
            // "txid:vout", txid in display form — reversed back to
            // the internal byte order the proto stores.
            val parts = outpoint.split(":")
            val txidBytes = parts[0].chunked(2).map { it.toInt(16).toByte() }.toByteArray().reversedArray()
            builder.addUtxo(
                Bitcoin.UnspentTransaction.newBuilder()
                    .setOutPoint(
                        Bitcoin.OutPoint.newBuilder()
                            .setHash(ByteString.copyFrom(txidBytes))
                            .setIndex(parts[1].toInt())
                            .build()
                    )
                    .setAmount(amount)
                    .build()
            )

        }
        if (plan) {
            builder.plan = Bitcoin.TransactionPlan.newBuilder()
                .setAmount(amount)
                .setFee(500L)
                .setAvailableAmount(200000L)
                .build()
        }
        if (extraOutputs) {
            builder.addExtraOutputs(
                Bitcoin.OutputAddress.newBuilder()
                    .setToAddress(BTC_GENESIS)
                    .setAmount(1000L)
                    .build(),
            )
        }
        if (opReturn) {
            builder.outputOpReturnIndex = Bitcoin.OutputIndex.newBuilder().setIndex(1).build()
        }
        return builder.build().toByteArray()
    }

    private fun ethBytes(
        chainId: Long = 1L,
        legacy: Boolean = true,
        gasPrice: Long = 20_000_000_000L,
        maxFeePerGas: Long = 30_000_000_000L,
        gasLimit: Long = 21000L,
        toAddress: String = Fixtures.ETH_ADDRESS_0,
        amountWei: Long = 1_000_000_000_000_000_000L,
        transfer: Boolean = true,
        data: ByteArray? = null,
        accessList: Boolean = false,
        userOperation: Boolean = false,
        userOperationV07: Boolean = false,
        eip7702: Boolean = false,
        privateKey: Boolean = false,
    ): ByteArray {
        val tx = Ethereum.Transaction.newBuilder()
        if (transfer) {
            val transferBuilder = Ethereum.Transaction.Transfer.newBuilder()
                .setAmount(ByteString.copyFrom(BigInteger.valueOf(amountWei).toByteArray()))
            if (data != null) transferBuilder.data = ByteString.copyFrom(data)
            tx.transfer = transferBuilder.build()
        } else {
            tx.erc20Transfer = Ethereum.Transaction.ERC20Transfer.newBuilder()
                .setTo(toAddress)
                .setAmount(ByteString.copyFrom(BigInteger.valueOf(amountWei).toByteArray()))
                .build()
        }
        val builder = Ethereum.SigningInput.newBuilder()
            .setChainId(ByteString.copyFrom(BigInteger.valueOf(chainId).toByteArray()))
            .setTxMode(
                if (legacy) Ethereum.TransactionMode.Legacy
                else Ethereum.TransactionMode.Enveloped,
            )
            .setGasLimit(ByteString.copyFrom(BigInteger.valueOf(gasLimit).toByteArray()))
            .setToAddress(toAddress)
            .setTransaction(tx.build())
        if (legacy) {
            builder.gasPrice = ByteString.copyFrom(BigInteger.valueOf(gasPrice).toByteArray())
        } else {
            builder.maxFeePerGas =
                ByteString.copyFrom(BigInteger.valueOf(maxFeePerGas).toByteArray())
            builder.maxInclusionFeePerGas =
                ByteString.copyFrom(BigInteger.valueOf(2_000_000_000L).toByteArray())
        }
        if (accessList) {
            builder.addAccessList(
                Ethereum.Access.newBuilder().setAddress(Fixtures.ETH_ADDRESS_0).build(),
            )
        }
        if (userOperation) {
            builder.userOperation = Ethereum.UserOperation.newBuilder().build()
        }
        if (userOperationV07) {
            builder.userOperationV07 = Ethereum.UserOperationV0_7.newBuilder().build()
        }
        if (eip7702) {
            builder.eip7702Authorization = Ethereum.Authorization.newBuilder().build()
        }
        if (privateKey) {
            builder.privateKey = ByteString.copyFrom(byteArrayOf(0x01, 0x02, 0x03))
        }
        return builder.build().toByteArray()
    }

    private fun ethPayload(
        network: String = "mainnet",
        recipient: String = Fixtures.ETH_ADDRESS_0,
        amount: String = "1000000000000000000",
        feeEstimate: String = "420000000000000",
        maxFee: String = "420000000000000",
        assetId: String = "eth",
        sender: String = Fixtures.ETH_ADDRESS_0,
        bytes: ByteArray = ethBytes(),
    ) = FrozenPayload(
        walletId = "wallet-1",
        chain = Chain.ETH,
        network = network,
        senderAddress = sender,
        derivationPath = "m/44'/60'/0'/0/0",
        recipientAddress = recipient,
        assetId = assetId,
        amount = amount,
        feeEstimate = feeEstimate,
        maxFee = maxFee,
        signingInputBytes = bytes,
        decodedSummary = "send 1 ETH",
    )

    private fun trxBytes(
        owner: String = Fixtures.TRX_ADDRESS_0,
        to: String = Fixtures.TRX_ADDRESS_1,
        amount: Long = 1_000_000L,
        feeLimit: Long = 10_000_000L,
        transfer: Boolean = true,
    ): ByteArray {
        val tx = Tron.Transaction.newBuilder().setFeeLimit(feeLimit)
        if (transfer) {
            tx.transfer = Tron.TransferContract.newBuilder()
                .setOwnerAddress(owner)
                .setToAddress(to)
                .setAmount(amount)
                .build()
        } else {
            tx.freezeBalance = Tron.FreezeBalanceContract.newBuilder()
                .setOwnerAddress(owner)
                .setFrozenBalance(amount)
                .setFrozenDuration(3L)
                .build()
        }
        return Tron.SigningInput.newBuilder().setTransaction(tx.build()).build().toByteArray()
    }

    private fun trxPayload(
        network: String = "mainnet",
        recipient: String = Fixtures.TRX_ADDRESS_1,
        amount: String = "1000000",
        feeEstimate: String = "10000000",
        maxFee: String = "10000000",
        assetId: String = "trx",
        sender: String = Fixtures.TRX_ADDRESS_0,
        bytes: ByteArray = trxBytes(),
    ) = FrozenPayload(
        walletId = "wallet-1",
        chain = Chain.TRX,
        network = network,
        senderAddress = sender,
        derivationPath = "m/44'/195'/0'/0/0",
        recipientAddress = recipient,
        assetId = assetId,
        amount = amount,
        feeEstimate = feeEstimate,
        maxFee = maxFee,
        signingInputBytes = bytes,
        decodedSummary = "send 1 TRX",
    )

    // ---- Derivation paths ------------------------------------------------

    @Test
    fun `derivation paths accept the wallet policy for every chain`() {
        assertEquals(
            PayloadBinding.CheckedDerivationPath(0, BtcKeyVersion.ZPUB),
            PayloadBinding.checkDerivationPath(Chain.BTC, "m/84'/0'/0'/0/0").getOrThrow(),
        )
        assertEquals(
            PayloadBinding.CheckedDerivationPath(3, BtcKeyVersion.XPUB),
            PayloadBinding.checkDerivationPath(Chain.BTC, "m/44'/0'/0'/0/3").getOrThrow(),
        )
        assertEquals(
            PayloadBinding.CheckedDerivationPath(7, BtcKeyVersion.YPUB),
            PayloadBinding.checkDerivationPath(Chain.BTC, "m/49'/0'/0'/0/7").getOrThrow(),
        )
        assertEquals(
            PayloadBinding.CheckedDerivationPath(1, null),
            PayloadBinding.checkDerivationPath(Chain.ETH, "m/44'/60'/0'/0/1").getOrThrow(),
        )
        assertEquals(
            PayloadBinding.CheckedDerivationPath(2, null),
            PayloadBinding.checkDerivationPath(Chain.TRX, "m/44'/195'/0'/0/2").getOrThrow(),
        )
    }

    @Test
    fun `derivation paths outside the policy refuse`() {
        val bad = listOf(
            Chain.BTC to "m/44'/60'/0'/0/0", // ETH coin on BTC
            Chain.BTC to "m/84'/0'/0'/0/0'", // hardened index
            Chain.BTC to "m/84'/0'/1'/0/0", // account 1
            Chain.BTC to "m/84'/0'/0'/1/0", // change branch
            Chain.BTC to "m/86'/0'/0'/0/0", // taproot purpose not in policy
            Chain.BTC to "m/84'/0'/0'/0/2147483648", // index 2^31
            Chain.BTC to "m/84'/0'/0'/0/01", // leading zero
            Chain.BTC to "m/84'/0'/0'/0", // short
            Chain.BTC to "m/84'/0'/0'/0/0/0", // long
            Chain.BTC to "84'/0'/0'/0/0", // no m prefix
            Chain.BTC to "m", // empty path
            Chain.ETH to "m/44'/195'/0'/0/0", // TRX coin on ETH
            Chain.ETH to "m/44'/60'/0'/0", // short
            Chain.TRX to "m/44'/60'/0'/0/0", // ETH coin on TRX
            Chain.TON to "m/44'/607'/0'/0/0", // TON has no derivation path
            Chain.ETH to "", // empty
        )
        for ((chain, path) in bad) {
            assertTrue(
                "expected refusal: $chain $path",
                PayloadBinding.checkDerivationPath(chain, path).isFailure,
            )
        }
    }

    // ---- Amount parsing ---------------------------------------------------

    @Test
    fun `decimal amounts parse strictly`() {
        assertEquals(BigInteger.ZERO, PayloadBinding.parseDecimalAmount("0"))
        assertEquals(BigInteger.valueOf(7), PayloadBinding.parseDecimalAmount("007"))
        assertEquals(
            BigInteger("123456789012345678901234567890"),
            PayloadBinding.parseDecimalAmount("123456789012345678901234567890"),
        )
        for (bad in listOf("", "-5", "+5", "1.5", " 5", "5 ", "0x10", "1_000")) {
            assertEquals("expected null: $bad", null, PayloadBinding.parseDecimalAmount(bad))
        }
    }

    // ---- Parsing ----------------------------------------------------------

    @Test
    fun `bitcoin input parses including its plan`() {
        val parsed = PayloadBinding.parseSigningInput(
            Chain.BTC,
            btcBytes(plan = true),
        ).getOrThrow() as PayloadBinding.ParsedSigningInput.Btc
        assertEquals(BTC_RECIPIENT, parsed.toAddress)
        assertEquals(100000L, parsed.amount)
        assertEquals(10L, parsed.byteFee)
        assertEquals(100000L, parsed.planAmount)
        assertEquals(500L, parsed.planFee)
    }

    @Test
    fun `bitcoin inputs that cannot be bound refuse`() {
        for (bytes in listOf(
            btcBytes(extraOutputs = true),
            btcBytes(opReturn = true),
            btcBytes(useMaxAmount = true),
            byteArrayOf(0x01, 0x02, 0x03),
        )) {
            assertTrue(PayloadBinding.parseSigningInput(Chain.BTC, bytes).isFailure)
        }
    }

    @Test
    fun `ethereum legacy and enveloped inputs parse their gas ceiling`() {
        val legacy = PayloadBinding.parseSigningInput(
            Chain.ETH,
            ethBytes(),
        ).getOrThrow() as PayloadBinding.ParsedSigningInput.Eth
        assertEquals(BigInteger.valueOf(420_000_000_000_000L), legacy.maxGasSpend)
        assertEquals(BigInteger.ONE, legacy.chainId)
        assertEquals(
            BigInteger("1000000000000000000"),
            legacy.amount,
        )

        val enveloped = PayloadBinding.parseSigningInput(
            Chain.ETH,
            ethBytes(legacy = false),
        ).getOrThrow() as PayloadBinding.ParsedSigningInput.Eth
        assertEquals(BigInteger.valueOf(630_000_000_000_000L), enveloped.maxGasSpend)
    }

    @Test
    fun `bitcoin input carrying a private key refuses (C-M37)`() {
        // The engine appends its own key, so without this refusal a
        // smuggled key would survive alongside it.
        assertTrue(
            PayloadBinding.parseSigningInput(Chain.BTC, btcBytes(privateKey = true)).isFailure,
        )
    }

    @Test
    fun `ethereum inputs with unbound fields refuse (C-M38)`() {
        // Each of these changes what the signed transaction
        // authorises without changing the bound recipient, amount,
        // chain id or gas ceiling.
        for (bytes in listOf(
            ethBytes(data = byteArrayOf(0x01, 0x02)),
            ethBytes(accessList = true),
            ethBytes(userOperation = true),
            ethBytes(userOperationV07 = true),
            ethBytes(eip7702 = true),
            ethBytes(privateKey = true),
        )) {
            assertTrue(PayloadBinding.parseSigningInput(Chain.ETH, bytes).isFailure)
        }
    }

    @Test
    fun `ethereum signing input rebuilds from the verified projection (C-M38)`() {
        for (legacy in listOf(true, false)) {
            val parsed = PayloadBinding.parseSigningInput(
                Chain.ETH,
                ethBytes(legacy = legacy),
            ).getOrThrow() as PayloadBinding.ParsedSigningInput.Eth
            val key = ByteString.copyFrom(ByteArray(32) { 0x2a })
            val rebuilt = PayloadBinding.buildEthSigningInput(parsed, key)
            assertEquals(key, rebuilt.privateKey)
            assertTrue(rebuilt.transaction.transfer.data.isEmpty)
            assertEquals(0, rebuilt.accessListCount)
            assertFalse(rebuilt.hasUserOperation())
            assertFalse(rebuilt.hasUserOperationV07())
            assertFalse(rebuilt.hasEip7702Authorization())
            // The rebuilt input, with the engine key cleared,
            // re-parses to the projection it was built from — the
            // signed bytes carry exactly the verified fields.
            val reparsed = PayloadBinding.parseSigningInput(
                Chain.ETH,
                rebuilt.toBuilder().clearPrivateKey().build().toByteArray(),
            ).getOrThrow() as PayloadBinding.ParsedSigningInput.Eth
            assertEquals(parsed, reparsed)
        }
    }

    @Test
    fun `ethereum inputs that cannot be bound refuse`() {
        // ERC-20 transfer: the recipient and amount live in calldata.
        assertTrue(
            PayloadBinding.parseSigningInput(Chain.ETH, ethBytes(transfer = false)).isFailure,
        )
        // No gas price on a legacy input.
        val noPrice = Ethereum.SigningInput.newBuilder()
            .setChainId(ByteString.copyFrom(byteArrayOf(0x01)))
            .setTxMode(Ethereum.TransactionMode.Legacy)
            .setGasLimit(ByteString.copyFrom(BigInteger.valueOf(21000L).toByteArray()))
            .setToAddress(Fixtures.ETH_ADDRESS_0)
            .setTransaction(
                Ethereum.Transaction.newBuilder().setTransfer(
                    Ethereum.Transaction.Transfer.newBuilder()
                        .setAmount(ByteString.copyFrom(byteArrayOf(0x01)))
                        .build(),
                ).build(),
            )
            .build().toByteArray()
        assertTrue(PayloadBinding.parseSigningInput(Chain.ETH, noPrice).isFailure)
        // UserOp mode is not a plain transfer.
        val userOp = Ethereum.SigningInput.newBuilder()
            .setChainId(ByteString.copyFrom(byteArrayOf(0x01)))
            .setTxMode(Ethereum.TransactionMode.UserOp)
            .setGasLimit(ByteString.copyFrom(BigInteger.valueOf(21000L).toByteArray()))
            .setGasPrice(ByteString.copyFrom(BigInteger.valueOf(1L).toByteArray()))
            .setToAddress(Fixtures.ETH_ADDRESS_0)
            .setTransaction(
                Ethereum.Transaction.newBuilder().setTransfer(
                    Ethereum.Transaction.Transfer.newBuilder()
                        .setAmount(ByteString.copyFrom(byteArrayOf(0x01)))
                        .build(),
                ).build(),
            )
            .build().toByteArray()
        assertTrue(PayloadBinding.parseSigningInput(Chain.ETH, userOp).isFailure)
    }

    @Test
    fun `tron input parses base58 and hex spellings`() {
        val base58 = PayloadBinding.parseSigningInput(
            Chain.TRX,
            trxBytes(),
        ).getOrThrow() as PayloadBinding.ParsedSigningInput.Trx
        assertEquals(TRX_HEX_0, base58.ownerHex)
        assertEquals(TRX_HEX_1, base58.toHex)
        assertEquals(1_000_000L, base58.amount)
        assertEquals(10_000_000L, base58.feeLimit)

        val hex = PayloadBinding.parseSigningInput(
            Chain.TRX,
            trxBytes(owner = TRX_HEX_0, to = TRX_HEX_1),
        ).getOrThrow() as PayloadBinding.ParsedSigningInput.Trx
        assertEquals(TRX_HEX_0, hex.ownerHex)
        assertEquals(TRX_HEX_1, hex.toHex)

        // A FreezeBalance contract is not a transfer.
        assertTrue(
            PayloadBinding.parseSigningInput(Chain.TRX, trxBytes(transfer = false)).isFailure,
        )
    }

    // ---- Verification: Bitcoin --------------------------------------------

    @Test
    fun `bitcoin address network recognises testnet base58 addresses`() {
        // 1E-F51: btcAddressNetwork returned null for testnet base58
        // addresses, so testnet BTC signing was bech32-only — a
        // testnet payload with an m/n/2 address was refused as a
        // network mismatch. Fixtures are base58check-valid (version
        // 0x6f P2PKH for m/n, 0xc4 P2SH for 2), computed for this test.
        assertEquals("testnet4", PayloadBinding.btcAddressNetwork("mfaUpqDcw1FvDttGAtxQDBqfzjnNXTQ3Fj"))
        assertEquals("testnet4", PayloadBinding.btcAddressNetwork("n12qRZwagfho36qqWLZBZ65sJWWWjCQoEw"))
        assertEquals("testnet4", PayloadBinding.btcAddressNetwork("2MsJkX4Z7HLePjjjdFZGVRqyYVcgZ3GwREy"))
        assertEquals("testnet4", PayloadBinding.btcAddressNetwork(BTC_TESTNET))
        assertEquals("mainnet", PayloadBinding.btcAddressNetwork(BTC_RECIPIENT))
        assertEquals("mainnet", PayloadBinding.btcAddressNetwork(BTC_GENESIS))
        assertEquals("mainnet", PayloadBinding.btcAddressNetwork(Fixtures.BTC_ADDRESS_0))
        assertEquals(null, PayloadBinding.btcAddressNetwork("not an address"))
        // 1E-F51 follow-up: classification is checksum-validated,
        // not prefix-only — a right-prefix string with a broken
        // checksum is unrecognised, not testnet4/mainnet.
        assertEquals(null, PayloadBinding.btcAddressNetwork("n12qRZwagfho36qqWLZBZ65sJWWWjCQoEx"))
        assertEquals(null, PayloadBinding.btcAddressNetwork("tb1qqqgjyv6y24n80zyeqz4thnxaamlsqyfzxvhfp60w"))
    }

    @Test
    fun `bitcoin payload verifies when it matches the bytes`() {
        val parsed = PayloadBinding.parseSigningInput(
            Chain.BTC,
            btcBytes(plan = true),
        ).getOrThrow()
        assertTrue(
            PayloadBinding.verify(btcPayload(), parsed, Fixtures.BTC_ADDRESS_0).isSuccess,
        )
    }

    @Test
    fun `bitcoin payload refuses every mismatch`() {
        val parsed = PayloadBinding.parseSigningInput(
            Chain.BTC,
            btcBytes(plan = true),
        ).getOrThrow()
        fun check(payload: FrozenPayload, message: String) {
            assertTrue(message, PayloadBinding.verify(payload, parsed, Fixtures.BTC_ADDRESS_0).isFailure)
        }
        check(btcPayload(recipient = BTC_GENESIS), "wrong recipient")
        check(btcPayload(amount = "99999"), "wrong amount")
        check(btcPayload(amount = "0"), "zero amount")
        check(btcPayload(amount = "1.5"), "non-integer amount")
        check(btcPayload(feeEstimate = "501", maxFee = "500"), "estimate over max")
        check(btcPayload(assetId = "btc:bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd"), "token asset")
        check(btcPayload(network = "regtest"), "unknown network")
        check(btcPayload(network = "testnet4"), "mainnet addresses on testnet4")
        check(
            btcPayload(
                network = "mainnet",
                recipient = BTC_TESTNET,
                bytes = btcBytes(toAddress = BTC_TESTNET),
            ),
            "testnet address on mainnet",
        )
        check(btcPayload(sender = BTC_RECIPIENT), "wrong sender")
        // Plan fee above the reviewed max (estimate kept at/below max
        // so the plan-fee ceiling is the check that fires).
        val overPlan = PayloadBinding.parseSigningInput(
            Chain.BTC,
            btcBytes(plan = true),
        ).getOrThrow()
        assertTrue(
            PayloadBinding.verify(
                btcPayload(feeEstimate = "0", maxFee = "499"),
                overPlan,
                Fixtures.BTC_ADDRESS_0,
            ).isFailure,
        )
        // Zero fee rate.
        val zeroFee = PayloadBinding.parseSigningInput(Chain.BTC, btcBytes(byteFee = 0L)).getOrThrow()
        assertTrue(
            PayloadBinding.verify(btcPayload(), zeroFee, Fixtures.BTC_ADDRESS_0).isFailure,
        )
        // Wrong sender passed from the key.
        assertTrue(
            PayloadBinding.verify(btcPayload(), parsed, BTC_RECIPIENT).isFailure,
        )
    }

    @Test
    fun `bitcoin input parses its spent outpoints`() {
        val outpoints = listOf("${"00".repeat(32)}:0", "${"11".repeat(32)}:1")
        val parsed = PayloadBinding.parseSigningInput(
            Chain.BTC,
            btcBytes(utxos = outpoints),
        ).getOrThrow() as PayloadBinding.ParsedSigningInput.Btc
        assertEquals(outpoints, parsed.utxoOutpoints)
    }

    @Test
    fun `bitcoin payload verifies when the spent outpoints match`() {
        val outpoints = listOf("${"00".repeat(32)}:0")
        val parsed = PayloadBinding.parseSigningInput(
            Chain.BTC,
            btcBytes(utxos = outpoints),
        ).getOrThrow()
        assertTrue(
            PayloadBinding.verify(
                btcPayload(utxoOutpoints = outpoints, bytes = btcBytes(utxos = outpoints)),
                parsed,
                Fixtures.BTC_ADDRESS_0,
            ).isSuccess,
        )
    }

    @Test
    fun `bitcoin payload refuses a substituted outpoint`() {
        val reviewed = listOf("${"00".repeat(32)}:0")
        val spent = listOf("${"11".repeat(32)}:1")
        val parsed = PayloadBinding.parseSigningInput(
            Chain.BTC,
            btcBytes(utxos = spent),
        ).getOrThrow()
        // The payload reviewed one coin; the bytes spend another.
        assertTrue(
            PayloadBinding.verify(
                btcPayload(utxoOutpoints = reviewed, bytes = btcBytes(utxos = spent)),
                parsed,
                Fixtures.BTC_ADDRESS_0,
            ).isFailure,
        )
        // And a payload declaring no outpoints cannot bind an input
        // that spends one.
        assertTrue(
            PayloadBinding.verify(
                btcPayload(bytes = btcBytes(utxos = spent)),
                parsed,
                Fixtures.BTC_ADDRESS_0,
            ).isFailure,
        )
    }

    // ---- Verification: Ethereum -------------------------------------------

    @Test
    fun `ethereum payload verifies legacy and enveloped`() {
        val legacy = PayloadBinding.parseSigningInput(Chain.ETH, ethBytes()).getOrThrow()
        assertTrue(
            PayloadBinding.verify(ethPayload(), legacy, Fixtures.ETH_ADDRESS_0).isSuccess,
        )
        // Lowercase sender spelling is the same address (EIP-55).
        assertTrue(
            PayloadBinding.verify(
                ethPayload(),
                legacy,
                Fixtures.ETH_ADDRESS_0.lowercase(),
            ).isSuccess,
        )

        val enveloped = PayloadBinding.parseSigningInput(
            Chain.ETH,
            ethBytes(legacy = false),
        ).getOrThrow()
        val envelopedPayload = ethPayload(
            feeEstimate = "630000000000000",
            maxFee = "630000000000000",
            bytes = ethBytes(legacy = false),
        )
        assertTrue(
            PayloadBinding.verify(envelopedPayload, enveloped, Fixtures.ETH_ADDRESS_0).isSuccess,
        )
    }

    @Test
    fun `ethereum payload refuses every mismatch`() {
        val legacy = PayloadBinding.parseSigningInput(Chain.ETH, ethBytes()).getOrThrow()
        fun check(payload: FrozenPayload, message: String) {
            assertTrue(message, PayloadBinding.verify(payload, legacy, Fixtures.ETH_ADDRESS_0).isFailure)
        }
        check(ethPayload(recipient = ETH_OTHER), "wrong recipient")
        check(ethPayload(amount = "999999999999999999"), "wrong amount")
        check(ethPayload(assetId = "eth:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"), "token asset")
        check(ethPayload(network = "sepolia"), "mainnet chain id on sepolia")
        check(ethPayload(network = "mainnet2"), "unknown network")
        check(
            ethPayload(feeEstimate = "419999999999999", maxFee = "419999999999999"),
            "gas spend over max",
        )
        check(ethPayload(sender = ETH_OTHER), "wrong sender")
        // Sepolia bytes on a mainnet payload.
        val sepolia = PayloadBinding.parseSigningInput(
            Chain.ETH,
            ethBytes(chainId = 11155111L),
        ).getOrThrow()
        assertTrue(
            PayloadBinding.verify(ethPayload(), sepolia, Fixtures.ETH_ADDRESS_0).isFailure,
        )
        // Sepolia bytes on a sepolia payload verify.
        val sepoliaPayload = ethPayload(
            network = "sepolia",
            bytes = ethBytes(chainId = 11155111L),
        )
        assertTrue(
            PayloadBinding.verify(sepoliaPayload, sepolia, Fixtures.ETH_ADDRESS_0).isSuccess,
        )
    }

    // ---- Verification: TRON -----------------------------------------------

    @Test
    fun `tron payload verifies when it matches the contract`() {
        val parsed = PayloadBinding.parseSigningInput(Chain.TRX, trxBytes()).getOrThrow()
        assertTrue(
            PayloadBinding.verify(trxPayload(), parsed, Fixtures.TRX_ADDRESS_0).isSuccess,
        )
        // Hex spellings in the payload verify too.
        val hexPayload = trxPayload(
            sender = TRX_HEX_0,
            recipient = TRX_HEX_1,
        )
        assertTrue(
            PayloadBinding.verify(hexPayload, parsed, Fixtures.TRX_ADDRESS_0).isSuccess,
        )
    }

    @Test
    fun `tron payload refuses every mismatch`() {
        val parsed = PayloadBinding.parseSigningInput(Chain.TRX, trxBytes()).getOrThrow()
        fun check(payload: FrozenPayload, message: String) {
            assertTrue(message, PayloadBinding.verify(payload, parsed, Fixtures.TRX_ADDRESS_0).isFailure)
        }
        check(trxPayload(recipient = Fixtures.TRX_ADDRESS_0), "wrong recipient")
        check(trxPayload(amount = "999999"), "wrong amount")
        check(
            trxPayload(feeEstimate = "9999999", maxFee = "9999999"),
            "fee limit over max",
        )
        check(trxPayload(assetId = "trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"), "token asset")
        // Note: no "mainnet contract on nile" check — a TRON
        // TransferContract carries no network marker (mainnet and
        // Nile share the address format), so the binding can only
        // check the name is recognised; an unknown name still
        // refuses.
        check(trxPayload(network = "shasta"), "unknown network")
        check(trxPayload(sender = Fixtures.TRX_ADDRESS_1), "wrong sender")
        // Contract owner is not the sender.
        val otherOwner = PayloadBinding.parseSigningInput(
            Chain.TRX,
            trxBytes(owner = Fixtures.TRX_ADDRESS_1),
        ).getOrThrow()
        assertTrue(
            PayloadBinding.verify(trxPayload(), otherOwner, Fixtures.TRX_ADDRESS_0).isFailure,
        )
    }

    // ---- Network vocabulary ------------------------------------------------

    @Test
    fun `network names are recognised per chain`() {
        assertTrue(PayloadBinding.recognisedNetwork(Chain.BTC, "mainnet"))
        assertTrue(PayloadBinding.recognisedNetwork(Chain.BTC, "TESTNET4"))
        assertFalse(PayloadBinding.recognisedNetwork(Chain.BTC, "sepolia"))
        assertTrue(PayloadBinding.recognisedNetwork(Chain.ETH, "sepolia"))
        assertFalse(PayloadBinding.recognisedNetwork(Chain.ETH, "nile"))
        assertTrue(PayloadBinding.recognisedNetwork(Chain.TRX, "nile"))
        assertFalse(PayloadBinding.recognisedNetwork(Chain.TON, "mainnet"))
        assertEquals(BigInteger.ONE, PayloadBinding.ethChainId("mainnet"))
        assertEquals(BigInteger.valueOf(11155111), PayloadBinding.ethChainId("Sepolia"))
        assertEquals(null, PayloadBinding.ethChainId("nile"))
    }
}
