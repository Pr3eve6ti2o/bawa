package com.bawa.wallet.swap

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.SendBlockedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

/** Wave3: LI.FI cross-chain request-bound validation,
 *  Diamond BridgeData decode, tracked v2, two-leg result. */
class CrossExecutionTest {

    private val owner = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val other = "0x1111111111111111111111111111111111111111"
    private val baseUsdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val arbUsdc = "0xaf88d065e77c8cC2239327C5EDb3A432268e5831"
    private val fromAmount = BigInteger("10000000")
    private val toMin = BigInteger("9968413")

    private fun word(value: BigInteger): String =
        value.toString(16).padStart(64, '0')

    private fun word(value: Long): String = word(BigInteger.valueOf(value))

    private fun addrWord(address: String): String =
        address.lowercase().removePrefix("0x").padStart(64, '0')

    private fun stringWords(text: String): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return word(bytes.size.toLong()) + hex.padEnd(64, '0')
    }

    /** Diamond calldata in the live-evidenced shape:
     *  3 offset words, BridgeData, bridge/integrator
     *  strings, then facet words incl. destination minimum. */
    private fun calldata(
        selector: String = DiamondCalldata.ADMITTED_TOOLS.getValue("across"),
        bridge: String = "across",
        integrator: String = "",
        referrer: String = "0x0000000000000000000000000000000000000000",
        sending: String = baseUsdc,
        receiver: String = owner,
        minAmount: BigInteger = BigInteger("9975000"),
        destinationChainId: Long = 42161,
        hasSourceSwaps: Boolean = true,
        hasDestinationCall: Boolean = false,
        destMinWord: BigInteger? = toMin,
    ): String {
        val bridgeStr = stringWords(bridge)
        val integratorStr = stringWords(integrator)
        val head = listOf(
            word(96L), word(512L), word(1024L),
            word(BigInteger("123456789")), // transactionId
            word(320L), // bridge offset from BridgeData start
            word(320L + bridgeStr.length / 2), // integrator offset
            addrWord(referrer),
            addrWord(sending),
            addrWord(receiver),
            word(minAmount),
            word(destinationChainId),
            word(if (hasSourceSwaps) 1 else 0),
            word(if (hasDestinationCall) 1 else 0),
        ).joinToString("")
        val tail = destMinWord?.let { word(it) } ?: word(0L)
        return "0x" + selector + head + bridgeStr + integratorStr + tail
    }

    private fun quote(
        tool: String = "across",
        toChainId: Long = 42161,
        recipient: String? = owner,
        txData: String = calldata(),
        toAmountMin: BigInteger = toMin,
    ) = SwapQuote(
        id = "cross-test", tool = tool,
        fromChainId = 8453, toChainId = toChainId,
        fromToken = baseUsdc, toToken = arbUsdc,
        fromAmount = fromAmount,
        toAmount = BigInteger("9975000"),
        toAmountMin = toAmountMin,
        approvalAddress = SwapService.LIFI_DIAMOND,
        txTo = SwapService.LIFI_DIAMOND,
        txData = txData,
        txValue = BigInteger.ZERO,
        txGasLimit = BigInteger.valueOf(600_000),
        fromAmountUsd = java.math.BigDecimal("10"),
        toAmountUsd = java.math.BigDecimal("9.97"),
        fromAddress = owner,
        recipient = recipient,
    )

    private fun request(
        toChainId: Long = 42161,
        recipient: String = owner,
        amount: BigInteger = fromAmount,
    ) = CrossUserRequest(
        fromChainId = 8453, toChainId = toChainId,
        fromToken = baseUsdc, toToken = arbUsdc,
        fromAmount = amount, recipient = recipient,
    )

    private fun blocked(block: () -> Unit) {
        try {
            block()
            fail("expected SendBlockedException")
        } catch (expected: SendBlockedException) {
            // expected
        }
    }

    @Test
    fun validCrossQuotePasses() {
        CrossExecution.validate(Chain.BASE, quote(), request())
        val decoded = DiamondCalldata.decode(calldata())
        assertEquals("across", decoded.bridge)
        assertEquals(owner.lowercase(), decoded.receiver)
        assertEquals(42161L, decoded.destinationChainId)
        assertFalse(decoded.hasDestinationCall)
    }

    @Test
    fun wrongRecipientQuoteRefused() {
        blocked {
            CrossExecution.validate(
                Chain.BASE, quote(recipient = other), request(),
            )
        }
        blocked {
            CrossExecution.validate(
                Chain.BASE, quote(recipient = null), request(),
            )
        }
    }

    @Test
    fun wrongDestinationRefused() {
        blocked {
            CrossExecution.validate(
                Chain.BASE, quote(toChainId = 10), request(),
            )
        }
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(txData = calldata(destinationChainId = 10)),
                request(),
            )
        }
    }

    @Test
    fun calldataReceiverMismatchRefused() {
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(txData = calldata(receiver = other)),
                request(),
            )
        }
    }

    @Test
    fun unadmittedToolRefused() {
        // Layerswap: opaque destination terms, comparison only.
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(
                    tool = "layerswap",
                    txData = calldata(selector = "4c279d6b", bridge = "layerswap"),
                ),
                request(),
            )
        }
    }

    @Test
    fun selectorAndBridgeMismatchRefused() {
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(txData = calldata(selector = "02631b09")),
                request(),
            )
        }
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(txData = calldata(bridge = "near")),
                request(),
            )
        }
    }

    @Test
    fun destinationMinimumWordRequired() {
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(txData = calldata(destMinWord = null)),
                request(),
            )
        }
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(toAmountMin = BigInteger("9900000")),
                request(),
            )
        }
    }

    @Test
    fun destinationCallReferrerIntegratorRefused() {
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(txData = calldata(hasDestinationCall = true)),
                request(),
            )
        }
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(txData = calldata(referrer = other)),
                request(),
            )
        }
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(txData = calldata(integrator = "someone")),
                request(),
            )
        }
    }

    @Test
    fun sendingAssetAndMinAmountBound() {
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(
                    txData = calldata(
                        sending = other, hasSourceSwaps = false,
                    ),
                ),
                request(),
            )
        }
        blocked {
            CrossExecution.validate(
                Chain.BASE,
                quote(
                    txData = calldata(
                        minAmount = fromAmount + BigInteger.ONE,
                    ),
                ),
                request(),
            )
        }
        blocked {
            CrossExecution.validate(
                Chain.BASE, quote(),
                request(amount = fromAmount + BigInteger.ONE),
            )
        }
    }

    @Test
    fun sameChainRequestRefused() {
        blocked {
            CrossExecution.validate(
                Chain.BASE, quote(), request(toChainId = 8453),
            )
        }
    }

    @Test
    fun trackedV2RoundTripAndV1Decode() {
        val tracked = LifiStatus.Tracked(
            chainId = 8453, hash = "0xABC", tool = "across",
            notedAtMillis = 1234, toChainId = 42161,
            toToken = arbUsdc, toAmountMin = toMin, recipient = owner,
        )
        val decoded = LifiStatus.decode(
            8453, setOf(LifiStatus.encode(tracked)),
        ).single()
        assertEquals("0xabc", decoded.hash)
        assertEquals(42161L, decoded.toChainId)
        assertEquals(toMin, decoded.toAmountMin)
        assertEquals(owner.lowercase(), decoded.recipient)
        assertTrue(decoded.isCrossChain)
        // Wrong origin key drops the record.
        assertTrue(
            LifiStatus.decode(1, setOf(LifiStatus.encode(tracked))).isEmpty(),
        )
        // v1 record: destination = origin.
        val v1 = LifiStatus.decode(8453, setOf("0xdef|across|99")).single()
        assertEquals(8453L, v1.toChainId)
        assertFalse(v1.isCrossChain)
        // Garbage dropped.
        assertTrue(LifiStatus.decode(8453, setOf("v2|broken")).isEmpty())
    }

    @Test
    fun crossPollBoundLongerAndNonTerminalNeverStops() {
        assertEquals(40, LifiStatus.Polling.maxPolls(false))
        assertEquals(240, LifiStatus.Polling.maxPolls(true))
        val now = 1_000_000L
        val notFound = LifiStatus.Status(
            LifiStatus.State.NOT_FOUND, null, null, null, null,
        )
        assertTrue(
            LifiStatus.Polling.shouldPoll(notFound, 100, now, now, true),
        )
        assertFalse(
            LifiStatus.Polling.shouldPoll(notFound, 100, now, now, false),
        )
        val done = LifiStatus.Status(
            LifiStatus.State.DONE, "COMPLETED", null, "across", null,
        )
        assertFalse(LifiStatus.Polling.shouldPoll(done, 0, now, now, true))
    }

    @Test
    fun twoLegResultNeverCompleteOnOriginAlone() {
        val pending = LifiStatus.Status(
            LifiStatus.State.PENDING, null, null, "across", null,
        )
        assertEquals(
            CrossResultPolicy.Phase.IN_TRANSIT,
            CrossResultPolicy.phase(
                CrossResultPolicy.OriginLeg.CONFIRMED, pending,
            ),
        )
        assertEquals(
            "In transit to Arbitrum",
            CrossResultPolicy.headline(
                CrossResultPolicy.OriginLeg.CONFIRMED, pending, "Arbitrum",
            ),
        )
        val notFound = LifiStatus.Status(
            LifiStatus.State.NOT_FOUND, null, null, null, null,
        )
        assertTrue(
            CrossResultPolicy.statusLabel(notFound, "Arbitrum")
                .startsWith("In transit"),
        )
        val done = LifiStatus.Status(
            LifiStatus.State.DONE, "COMPLETED", null, "across", "0x123",
        )
        assertEquals(
            "Received on Arbitrum",
            CrossResultPolicy.headline(
                CrossResultPolicy.OriginLeg.CONFIRMED, done, "Arbitrum",
            ),
        )
        val failed = LifiStatus.Status(
            LifiStatus.State.FAILED, "REFUNDED", "refunded", "across", null,
        )
        assertEquals(
            CrossResultPolicy.Phase.FAILED,
            CrossResultPolicy.phase(
                CrossResultPolicy.OriginLeg.CONFIRMED, failed,
            ),
        )
    }

    @Test
    fun parseQuoteReadsRecipient() {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(
            """
            {"id":"x","tool":"across",
             "action":{"fromChainId":8453,"toChainId":42161,
               "fromToken":{"address":"$baseUsdc"},
               "toToken":{"address":"$arbUsdc"},
               "fromAmount":"10000000",
               "fromAddress":"$owner","toAddress":"$owner"},
             "estimate":{"toAmount":"9975000","toAmountMin":"9968413",
               "approvalAddress":"${SwapService.LIFI_DIAMOND}"},
             "transactionRequest":{"to":"${SwapService.LIFI_DIAMOND}",
               "data":"${calldata()}","value":"0","gasLimit":"600000"}}
            """.trimIndent(),
        ) as kotlinx.serialization.json.JsonObject
        val parsed = LifiClient.parseQuote(root)
        assertEquals(owner, parsed.recipient)
        assertEquals(owner, parsed.fromAddress)
    }
}
