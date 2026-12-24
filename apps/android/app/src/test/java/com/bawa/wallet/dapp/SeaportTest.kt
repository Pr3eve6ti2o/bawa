package com.bawa.wallet.dapp

import com.bawa.wallet.send.Signer
import com.bawa.wallet.ui.StepUpValue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** Wave3: Seaport fulfill decode, listing binding, chain seeding. */
class SeaportTest {

    private val buyer = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val seller = "0x2222222222222222222222222222222222222222"
    private val nft = "0x3333333333333333333333333333333333333333"
    private val weth = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"
    private val zero = "0x0000000000000000000000000000000000000000"
    private val price = BigInteger("100000000000000000") // 0.1 ETH
    private val fee = BigInteger("2500000000000000")

    private fun word(value: BigInteger): String =
        value.toString(16).padStart(64, '0')

    private fun word(value: Long): String = word(BigInteger.valueOf(value))

    private fun addrWord(address: String): String =
        address.lowercase().removePrefix("0x").padStart(64, '0')

    private fun hexBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) {
            hex.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }

    /** fulfillBasicOrder: native consideration + one
     *  additional recipient (marketplace fee). */
    private fun basicOrder(
        considerationToken: String = zero,
        considerationAmount: BigInteger = price - fee,
        offerToken: String = nft,
        offerId: BigInteger = BigInteger.valueOf(42),
        basicOrderType: Long = 0,
        additional: List<Pair<BigInteger, String>> =
            listOf(fee to "0x4444444444444444444444444444444444444444"),
    ): ByteArray {
        val headWords = 18
        val additionalOffset = headWords * 32
        val signatureOffset = additionalOffset + 32 + additional.size * 64
        val words = mutableListOf<String>()
        words += word(32L) // tuple offset
        words += addrWord(considerationToken)
        words += word(0L) // considerationIdentifier
        words += word(considerationAmount)
        words += addrWord(seller)
        words += addrWord(zero) // zone
        words += addrWord(offerToken)
        words += word(offerId)
        words += word(1L) // offerAmount
        words += word(basicOrderType)
        words += word(0L) // start
        words += word(Long.MAX_VALUE / 2) // end
        words += word(0L) // zoneHash
        words += word(7L) // salt
        words += word(0L) // offererConduitKey
        words += word(0L) // fulfillerConduitKey
        words += word(additional.size.toLong())
        words += word(additionalOffset.toLong())
        words += word(signatureOffset.toLong())
        words += word(additional.size.toLong())
        for ((amount, recipient) in additional) {
            words += word(amount)
            words += addrWord(recipient)
        }
        words += word(0L) // signature length
        return hexBytes(Seaport.SELECTOR_BASIC + words.joinToString(""))
    }

    /** fulfillOrder with ERC-20 consideration. */
    private fun advancedOrder(
        paymentToken: String = weth,
        paymentAmount: BigInteger = price,
    ): ByteArray {
        // Args: offset(orderTuple), conduitKey.
        // OrderTuple: offset(components), offset(signature).
        // Components head 11 words, then offer array
        // (1 item x 5), consideration array (1 item x 6).
        val words = mutableListOf<String>()
        words += word(64L) // order tuple at word 2
        words += word(0L) // conduitKey
        words += word(64L) // components at orderTuple + 2 words
        words += word(64L + (11 + 6 + 7) * 32) // signature offset
        // components
        words += addrWord(seller)
        words += addrWord(zero)
        words += word(11L * 32) // offer offset
        words += word((11L + 6) * 32) // consideration offset
        words += word(0L) // orderType
        words += word(0L)
        words += word(Long.MAX_VALUE / 2)
        words += word(0L)
        words += word(7L)
        words += word(0L)
        words += word(0L) // counter
        // offer array
        words += word(1L)
        words += word(2L) // ERC721
        words += addrWord(nft)
        words += word(42L)
        words += word(1L)
        words += word(1L)
        // consideration array
        words += word(1L)
        words += word(1L) // ERC20
        words += addrWord(paymentToken)
        words += word(0L)
        words += word(paymentAmount)
        words += word(paymentAmount)
        words += addrWord(seller)
        words += word(0L) // signature length
        return hexBytes(Seaport.SELECTOR_FULFILL_ORDER + words.joinToString(""))
    }

    private fun expected(
        paymentToken: String? = zero,
        priceRaw: BigInteger = price,
        chainId: Long = 8453,
    ) = Seaport.ExpectedListing(
        chainId = chainId, chainName = "Base",
        contract = nft, tokenId = "42",
        priceRaw = priceRaw, priceDecimals = 18,
        priceCurrency = "ETH", paymentToken = paymentToken,
        priceText = "0.1 ETH",
    )

    @Test
    fun selectorsMatchCanonicalSignatures() {
        fun selector(signature: String): String =
            org.bouncycastle.jcajce.provider.digest.Keccak.Digest256()
                .digest(signature.toByteArray(Charsets.US_ASCII))
                .copyOfRange(0, 4)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        assertEquals(Seaport.SELECTOR_BASIC, selector(Seaport.SIGNATURE_BASIC))
        assertEquals(
            Seaport.SELECTOR_FULFILL_ORDER, selector(Seaport.SIGNATURE_ORDER),
        )
        assertEquals(
            Seaport.SELECTOR_FULFILL_ADVANCED,
            selector(Seaport.SIGNATURE_ADVANCED),
        )
    }

    @Test
    fun basicOrderDecodesAndMatches() {
        val data = basicOrder()
        val decoded = Seaport.decode(data)!!
        assertEquals(seller, decoded.offerer)
        assertEquals(nft, decoded.offer.single().token)
        assertEquals(BigInteger.valueOf(42), decoded.offer.single().identifier)
        assertEquals(price, decoded.paymentTotal(zero))
        val binding = Seaport.binding(
            expected(), 8453,
            "0x0000000000000068F116a894984e2DB1123eB395",
            price, data, buyer,
        )
        assertEquals(Seaport.Verdict.MATCH, binding.verdict)
        assertTrue(binding.line.contains("matches the listing"))
    }

    @Test
    fun advancedOrderDecodesAndMatches() {
        val data = advancedOrder()
        val decoded = Seaport.decode(data)!!
        assertEquals(price, decoded.paymentTotal(weth))
        val binding = Seaport.binding(
            expected(paymentToken = weth), 8453,
            "0x00000000000000ADc04C56Bf30aC9d3c0aAF14dC",
            BigInteger.ZERO, data, buyer,
        )
        assertEquals(Seaport.Verdict.MATCH, binding.verdict)
    }

    @Test
    fun mismatchesNamed() {
        val seaport = "0x0000000000000068F116a894984e2DB1123eB395"
        // Price higher than listing.
        val dearer = basicOrder(considerationAmount = price)
        assertEquals(
            Seaport.Verdict.MISMATCH,
            Seaport.binding(expected(), 8453, seaport, price + fee, dearer, buyer)
                .verdict,
        )
        // Different token id.
        val otherId = basicOrder(offerId = BigInteger.valueOf(43))
        val idBinding = Seaport.binding(
            expected(), 8453, seaport, price, otherId, buyer,
        )
        assertEquals(Seaport.Verdict.MISMATCH, idBinding.verdict)
        assertTrue(idBinding.line.contains("token id"))
        // Wrong chain.
        assertEquals(
            Seaport.Verdict.MISMATCH,
            Seaport.binding(expected(), 1, seaport, price, basicOrder(), buyer)
                .verdict,
        )
        // Native value overpay.
        assertEquals(
            Seaport.Verdict.MISMATCH,
            Seaport.binding(
                expected(), 8453, seaport,
                price + BigInteger.ONE, basicOrder(), buyer,
            ).verdict,
        )
    }

    @Test
    fun unverifiableShapes() {
        val seaport = "0x0000000000000068F116a894984e2DB1123eB395"
        // Not Seaport calldata.
        assertEquals(
            Seaport.Verdict.UNVERIFIABLE,
            Seaport.binding(
                expected(), 8453, seaport, price,
                hexBytes("a9059cbb" + "00".repeat(64)), buyer,
            ).verdict,
        )
        // Seaport-shaped but unknown target.
        assertEquals(
            Seaport.Verdict.UNVERIFIABLE,
            Seaport.binding(
                expected(), 8453, seller, price, basicOrder(), buyer,
            ).verdict,
        )
        // Truncated.
        assertEquals(null, Seaport.decode(basicOrder().copyOfRange(0, 40)))
    }

    @Test
    fun changeLinesStateNftAndPayment() {
        val lines = Seaport.changeLines(basicOrder(), "ETH", 18) {
            "${it} wei"
        }
        assertTrue(lines.any { it.startsWith("+1 NFT") && it.contains("#42") })
        assertTrue(lines.any { it.contains("Seaport order") })
    }

    @Test
    fun sessionSeedsListingChain() = runBlocking {
        val host = object : DappSession.Host {
            val account = DappSession.Account(0, "Account 1", buyer)
            override fun accounts() = listOf(account)
            override fun currentAccount() = account
            override fun isWatch() = false
            override fun isUnlocked() = true
            override fun selectAccount(index: Int) = Unit
            override fun signer(): Signer =
                Signer { ByteArray(65) { i -> if (i == 64) 0 else 1 } }
            override fun requireStepUp(action: String, value: StepUpValue) = Unit
            override fun screeningOn() = true
            override fun allowlistOn() = false
        }
        val store = object : DappSession.Store {
            override fun loadPermissions(): Map<String, DappPermission> =
                mapOf(
                    "https://opensea.io" to DappPermission(
                        "https://opensea.io", buyer, 1L, 0L,
                    ),
                )
            override fun savePermissions(
                permissions: Map<String, DappPermission>,
            ) = Unit
            override fun firstUseAcked() = true
            override fun markFirstUseAcked() = Unit
        }
        val session = DappSession(
            host, store, this,
            seedChainId = 8453,
            expectedListing = expected(),
        )
        session.onNavigation(DappOrigin("opensea.io"), 1)
        // Seeded Base wins over stored Ethereum permission;
        // connect sheet will name Base for approval.
        assertEquals(8453L, session.state.value.chainId)
        Unit
    }
}
