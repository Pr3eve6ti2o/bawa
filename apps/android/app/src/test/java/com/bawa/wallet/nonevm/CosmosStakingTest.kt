package com.bawa.wallet.nonevm

import com.bawa.wallet.engine.Bech32
import java.math.BigDecimal
import java.math.BigInteger
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CMP-04 / R11 / PB-R11 / OP-R11-ACTIONS: Cosmos staking
 * actions — message encoding, fee/gas policy, validation,
 * signing, plain error copy, and the staking reads that
 * feed them.
 *
 * GOLDEN VECTORS: computed by an independent pure-Python
 * implementation (protobuf wire + secp256k1 + RFC 6979 +
 * bech32 + Keccak-256, the last pinned against the known
 * keccak256("")/("abc") hashes) from the fixed test key
 * d = 1 — NOT from this Kotlin code. The Python side
 * also verified each signature against the public key.
 * If a vector here ever disagrees with the code, the
 * code moved, not the vector.
 */
class CosmosStakingTest {

    // d = 1; compressed pubkey is the generator point.
    private val privKey = ByteArray(32).also { it[31] = 1 }
    private val delegator = "cosmos1w508d6qejxtdg4y5r3zarvary0c5xw7k6ah60c"
    private val val1 = "cosmosvaloper1zyg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3yfrh7u"
    private val val2 = "cosmosvaloper1yg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3zt5x3kt"
    private val injDelegator = "inj10e0525sfrf53yh2aljmm3sn9jq5njk7lwfmzjf"
    private val injVal = "injvaloper1yg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3zn0s9fy"

    private fun hexOf(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun obj(json: String): JsonObject = NonEvmHttp.parse(json).jsonObject

    private fun expectRefusal(block: () -> Unit): String {
        val thrown = runCatching(block).exceptionOrNull()
        assertNotNull("expected a refusal", thrown)
        assertTrue(
            "refusal must be plain-copy CosmosStakeException, was $thrown",
            thrown is CosmosStakeException,
        )
        return thrown!!.message!!
    }

    // -- golden vectors: message encoding --

    @Test
    fun msgDelegateAnyGoldenVector() {
        val anys = CosmosStaking.messageAnys(
            CosmosChains.COSMOS_HUB, delegator,
            CosmosStakeRequest.delegate(val1, BigInteger.valueOf(1_000_000L)),
        )
        assertEquals(1, anys.size)
        assertEquals(
            "0a232f636f736d6f732e7374616b696e672e763162657461312e4d736744656c656761746512770a2d636f736d6f733177353038643671656a7874646734793572337a6172766172793063357877376b3661683630631234636f736d6f7376616c6f706572317a7967337a7967337a7967337a7967337a7967337a7967337a7967337a7967337966726837751a100a057561746f6d120731303030303030",
            hexOf(anys[0]),
        )
    }

    @Test
    fun msgUndelegateAnyGoldenVector() {
        val anys = CosmosStaking.messageAnys(
            CosmosChains.COSMOS_HUB, delegator,
            CosmosStakeRequest.undelegate(val1, BigInteger.valueOf(500_000L)),
        )
        assertEquals(
            "0a252f636f736d6f732e7374616b696e672e763162657461312e4d7367556e64656c656761746512760a2d636f736d6f733177353038643671656a7874646734793572337a6172766172793063357877376b3661683630631234636f736d6f7376616c6f706572317a7967337a7967337a7967337a7967337a7967337a7967337a7967337a7967337966726837751a0f0a057561746f6d1206353030303030",
            hexOf(anys[0]),
        )
    }

    @Test
    fun msgRedelegateAnyGoldenVector() {
        val anys = CosmosStaking.messageAnys(
            CosmosChains.COSMOS_HUB, delegator,
            CosmosStakeRequest.redelegate(val1, val2, BigInteger.valueOf(250_000L)),
        )
        assertEquals(
            "0a2a2f636f736d6f732e7374616b696e672e763162657461312e4d7367426567696e526564656c656761746512ac010a2d636f736d6f733177353038643671656a7874646734793572337a6172766172793063357877376b3661683630631234636f736d6f7376616c6f706572317a7967337a7967337a7967337a7967337a7967337a7967337a7967337a7967337966726837751a34636f736d6f7376616c6f706572317967337a7967337a7967337a7967337a7967337a7967337a7967337a7967337a743578336b74220f0a057561746f6d1206323530303030",
            hexOf(anys[0]),
        )
    }

    @Test
    fun msgClaimAnyGoldenVector() {
        val anys = CosmosStaking.messageAnys(
            CosmosChains.COSMOS_HUB, delegator,
            CosmosStakeRequest.claimRewards(listOf(val1)),
        )
        assertEquals(
            "0a372f636f736d6f732e646973747269627574696f6e2e763162657461312e4d7367576974686472617744656c656761746f7252657761726412650a2d636f736d6f733177353038643671656a7874646734793572337a6172766172793063357877376b3661683630631234636f736d6f7376616c6f706572317a7967337a7967337a7967337a7967337a7967337a7967337a7967337a796733796672683775",
            hexOf(anys[0]),
        )
    }

    // -- golden vectors: full signed transactions --

    @Test
    fun atomDelegateSignedTxGoldenVector() {
        val plan = CosmosStaking.sign(
            CosmosChains.COSMOS_HUB, delegator,
            CosmosStakeRequest.delegate(val1, BigInteger.valueOf(1_000_000L)),
            accountNumber = 7L, sequence = 3L, privateKey = privKey.copyOf(),
        )
        assertEquals(CosmosStakeAction.DELEGATE, plan.action)
        assertEquals(250_000L, plan.gasLimit)
        assertEquals(6_250L, plan.feeBaseUnits)
        assertEquals(
            "b958a0fddb525e1b825d2717f95e1b1bd827c7439eb269734379436fe3a8a6f82c81c3f9fdd47ebb013063c868ef76f05866758ae9dd07b3b85cdcd9ac4f8a3f",
            plan.signatureHex,
        )
        assertEquals(
            "CqEBCp4BCiMvY29zbW9zLnN0YWtpbmcudjFiZXRhMS5Nc2dEZWxlZ2F0ZRJ3Ci1jb3Ntb3MxdzUwOGQ2cWVqeHRkZzR5NXIzemFydmFyeTBjNXh3N2s2YWg2MGMSNGNvc21vc3ZhbG9wZXIxenlnM3p5ZzN6eWczenlnM3p5ZzN6eWczenlnM3p5ZzN5ZnJoN3UaEAoFdWF0b20SBzEwMDAwMDASZwpQCkYKHy9jb3Ntb3MuY3J5cHRvLnNlY3AyNTZrMS5QdWJLZXkSIwohAnm+Zn753LusVaBilc6HCwcCm/zbLc4o2VnygVsW+BeYEgQKAggBGAMSEwoNCgV1YXRvbRIENjI1MBCQoQ8aQLlYoP3bUl4bgl0nF/leGxvYJ8dDnrJpc0N5Q2/jqKb4LIHD+f3UfrsBMGPIaO928FhmdYrp3QezuFzc2axPij8=",
            plan.signedTxBase64,
        )
        assertEquals(
            "A39AB199728DFE64143C21E4978360579834BC80EC99C555D6CFCB4828BF4B97",
            plan.txHash,
        )
    }

    @Test
    fun atomClaimTwoValidatorsSignedTxGoldenVector() {
        val plan = CosmosStaking.sign(
            CosmosChains.COSMOS_HUB, delegator,
            CosmosStakeRequest.claimRewards(listOf(val1, val2)),
            accountNumber = 7L, sequence = 4L, privateKey = privKey.copyOf(),
        )
        assertEquals(320_000L, plan.gasLimit)
        assertEquals(8_000L, plan.feeBaseUnits)
        assertEquals(
            "127fff14bcb3929b637a931eb1e45b2898fa7790dc2c0a4af88d4f7bfba663d27860583abe8e4cad7e80a6b44b8bafefde267d680b287c298bb2099fb997cfc7",
            plan.signatureHex,
        )
        assertEquals(
            "4E414F74F7B384BF6CC6377AADC9AEDE265A91B8618EE0D33E510CD59DB58EB1",
            plan.txHash,
        )
    }

    @Test
    fun injectiveDelegateSignedTxGoldenVector() {
        // ethsecp256k1: injective pubkey type URL and a
        // Keccak-256 SignDoc digest — both pinned here.
        val plan = CosmosStaking.sign(
            CosmosChains.INJECTIVE, injDelegator,
            CosmosStakeRequest.delegate(injVal, BigInteger.TEN.pow(18)),
            accountNumber = 9L, sequence = 0L, privateKey = privKey.copyOf(),
        )
        assertEquals(250_000L, plan.gasLimit)
        assertEquals(125_000_000_000_000L, plan.feeBaseUnits)
        assertEquals(
            "ceb06490c6e5228cfbb330b08ddc9ce9df4afe9691cd71d96e87e2310e43e9df7dfeacde4979ca85ad88aadd8964199da036d3b7071f1954af46275b9f7a448a",
            plan.signatureHex,
        )
        assertEquals(
            "D3871B6086C45EC5257FF2D2A2FC66F3372FA52FA8A537A5E2904F59CA078608",
            plan.txHash,
        )
    }

    @Test
    fun signingIsDeterministic() {
        val request = CosmosStakeRequest.undelegate(val1, BigInteger.valueOf(500_000L))
        val a = CosmosStaking.sign(
            CosmosChains.COSMOS_HUB, delegator, request, 7L, 5L, privKey.copyOf(),
        )
        val b = CosmosStaking.sign(
            CosmosChains.COSMOS_HUB, delegator, request, 7L, 5L, privKey.copyOf(),
        )
        assertEquals(a.signedTxBase64, b.signedTxBase64)
        assertEquals(a.txHash, b.txHash)
    }

    // -- chain support + fee/gas policy --

    @Test
    fun supportedChainsAreTheSdkStakingFive() {
        assertEquals(
            setOf("ATOM", "OSMO", "TIA", "INJ", "SEI"),
            CosmosChains.ALL.filter { CosmosStakingPolicy.isSupported(it) }
                .map { it.kind }.toSet(),
        )
        // THORChain/Mayachain bond via MsgBond, Noble has
        // no staking module — refused, never attempted.
        for (kind in listOf("RUNE", "CACAO", "NOBLE")) {
            val chain = CosmosChains.byKind(kind)!!
            assertFalse(kind, CosmosStakingPolicy.isSupported(chain))
            val message = expectRefusal {
                CosmosStakingPolicy.validate(
                    chain, delegator,
                    CosmosStakeRequest.delegate(val1, BigInteger.ONE),
                )
            }
            assertTrue(message, message.contains("isn't available"))
            assertTrue(message, message.contains(chain.symbol))
        }
    }

    @Test
    fun gasLimitsPerAction() {
        assertEquals(
            250_000L,
            CosmosStakingPolicy.gasLimit(
                CosmosStakeRequest.delegate(val1, BigInteger.ONE),
            ),
        )
        assertEquals(
            250_000L,
            CosmosStakingPolicy.gasLimit(
                CosmosStakeRequest.undelegate(val1, BigInteger.ONE),
            ),
        )
        assertEquals(
            350_000L,
            CosmosStakingPolicy.gasLimit(
                CosmosStakeRequest.redelegate(val1, val2, BigInteger.ONE),
            ),
        )
        assertEquals(
            200_000L,
            CosmosStakingPolicy.gasLimit(CosmosStakeRequest.claimRewards(listOf(val1))),
        )
        assertEquals(
            200_000L + 9L * 120_000L,
            CosmosStakingPolicy.gasLimit(
                CosmosStakeRequest.claimRewards(List(10) { val1 }),
            ),
        )
    }

    @Test
    fun feeScalesSendPinGasPriceWithCeil() {
        // ATOM pin 5000/200k gas: delegate 250k -> 6250,
        // redelegate 350k -> 8750, claim-1 200k -> 5000.
        val atom = CosmosChains.COSMOS_HUB
        assertEquals(6_250L, CosmosStakingPolicy.feeBaseUnits(atom, 250_000L))
        assertEquals(8_750L, CosmosStakingPolicy.feeBaseUnits(atom, 350_000L))
        assertEquals(5_000L, CosmosStakingPolicy.feeBaseUnits(atom, 200_000L))
        // Every supported chain: fee at send gas == the pin
        // itself; above send gas, strictly above the pin.
        for (chain in CosmosChains.ALL.filter { CosmosStakingPolicy.isSupported(it) }) {
            assertEquals(
                chain.kind, chain.feeBaseUnits,
                CosmosStakingPolicy.feeBaseUnits(chain, CosmosChains.SEND_GAS_LIMIT),
            )
            assertTrue(
                chain.kind,
                CosmosStakingPolicy.feeBaseUnits(chain, 350_000L) > chain.feeBaseUnits,
            )
        }
        // Injective claim-10 must not overflow Long math.
        val injFee = CosmosStakingPolicy.feeBaseUnits(
            CosmosChains.INJECTIVE,
            CosmosStakeRequest.claimRewards(List(10) { injVal }),
        )
        assertEquals(640_000_000_000_000L, injFee)
    }

    @Test
    fun maxDelegateLeavesFeeBehind() {
        assertEquals(
            BigInteger.valueOf(993_750L),
            CosmosStakingPolicy.maxDelegateBaseUnits(BigInteger.valueOf(1_000_000L), 6_250L),
        )
        assertEquals(
            BigInteger.ZERO,
            CosmosStakingPolicy.maxDelegateBaseUnits(BigInteger.valueOf(100L), 6_250L),
        )
    }

    // -- validator validation --

    @Test
    fun validatorAddressValidationPerChain() {
        for (chain in CosmosChains.ALL.filter { CosmosStakingPolicy.isSupported(it) }) {
            val own = Bech32.encodeBech32(
                CosmosStakingPolicy.validatorHrp(chain), ByteArray(20) { 0x33 },
            )
            assertTrue(chain.kind, CosmosStakingPolicy.isValidValidator(chain, own))
            assertTrue(chain.kind, CosmosStakingPolicy.isValidValidator(chain, own.uppercase()))
            // The account address is never a validator.
            val account = Bech32.encodeBech32(chain.bech32Hrp, ByteArray(20) { 0x33 })
            assertFalse(chain.kind, CosmosStakingPolicy.isValidValidator(chain, account))
        }
        // Cross-chain validators never validate.
        assertFalse(CosmosStakingPolicy.isValidValidator(CosmosChains.OSMOSIS, val1))
        assertFalse(CosmosStakingPolicy.isValidValidator(CosmosChains.COSMOS_HUB, injVal))
        assertFalse(CosmosStakingPolicy.isValidValidator(CosmosChains.COSMOS_HUB, "garbage"))
        assertFalse(CosmosStakingPolicy.isValidValidator(CosmosChains.COSMOS_HUB, ""))
        // Bad checksum never validates.
        assertFalse(
            CosmosStakingPolicy.isValidValidator(
                CosmosChains.COSMOS_HUB, val1.dropLast(1) + "q",
            ),
        )
    }

    // -- request validation --

    @Test
    fun amountMustBePositive() {
        for (amount in listOf(BigInteger.ZERO, BigInteger.valueOf(-5L))) {
            val message = expectRefusal {
                CosmosStakingPolicy.validate(
                    CosmosChains.COSMOS_HUB, delegator,
                    CosmosStakeRequest.delegate(val1, amount),
                )
            }
            assertTrue(message, message.contains("above zero"))
        }
        // A hand-built request with no amount is refused too.
        expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest(CosmosStakeAction.DELEGATE, val1),
            )
        }
    }

    @Test
    fun delegateAmountPlusFeeMustFitBalance() {
        val request = CosmosStakeRequest.delegate(val1, BigInteger.valueOf(1_000_000L))
        // Exactly amount + fee fits.
        CosmosStakingPolicy.validate(
            CosmosChains.COSMOS_HUB, delegator, request,
            availableBalanceBaseUnits = BigInteger.valueOf(1_006_250L),
        )
        val message = expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator, request,
                availableBalanceBaseUnits = BigInteger.valueOf(1_006_249L),
            )
        }
        assertTrue(message, message.contains("Not enough ATOM"))
    }

    @Test
    fun undelegateAndRedelegateMustFitBonded() {
        val undelegate = CosmosStakeRequest.undelegate(val1, BigInteger.valueOf(500_000L))
        CosmosStakingPolicy.validate(
            CosmosChains.COSMOS_HUB, delegator, undelegate,
            bondedBaseUnits = BigInteger.valueOf(500_000L),
        )
        val message = expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator, undelegate,
                bondedBaseUnits = BigInteger.valueOf(499_999L),
            )
        }
        assertTrue(message, message.contains("more than you have staked"))
        expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.redelegate(val1, val2, BigInteger.valueOf(500_001L)),
                bondedBaseUnits = BigInteger.valueOf(500_000L),
            )
        }
    }

    @Test
    fun exitActionsStillNeedFeeBalance() {
        val message = expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.undelegate(val1, BigInteger.valueOf(500_000L)),
                availableBalanceBaseUnits = BigInteger.valueOf(100L),
                bondedBaseUnits = BigInteger.valueOf(500_000L),
            )
        }
        assertTrue(message, message.contains("network fee"))
    }

    @Test
    fun redelegateToSameValidatorRefused() {
        val message = expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.redelegate(val1, val1.uppercase(), BigInteger.ONE),
            )
        }
        assertTrue(message, message.contains("different validator"))
    }

    @Test
    fun claimValidation() {
        val empty = expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.claimRewards(emptyList()),
            )
        }
        assertTrue(empty, empty.contains("No rewards"))
        val dup = expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.claimRewards(listOf(val1, val1.uppercase())),
            )
        }
        assertTrue(dup, dup.contains("twice"))
        val many = (0 until 11).map {
            Bech32.encodeBech32("cosmosvaloper", ByteArray(20) { i -> (it + i).toByte() })
        }
        val capped = expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.claimRewards(many),
            )
        }
        assertTrue(capped, capped.contains("at a time"))
        // Fee must fit the liquid balance when it was read.
        expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.claimRewards(listOf(val1)),
                availableBalanceBaseUnits = BigInteger.valueOf(100L),
            )
        }
        // A well-formed claim passes.
        CosmosStakingPolicy.validate(
            CosmosChains.COSMOS_HUB, delegator,
            CosmosStakeRequest.claimRewards(listOf(val1, val2)),
            availableBalanceBaseUnits = BigInteger.valueOf(1_000_000L),
        )
    }

    @Test
    fun badDelegatorOrValidatorRefused() {
        expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, "not-an-address",
                CosmosStakeRequest.delegate(val1, BigInteger.ONE),
            )
        }
        // An Osmosis account is not a Cosmos Hub delegator.
        val osmoAccount = Bech32.encodeBech32("osmo", ByteArray(20) { 0x11 })
        expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, osmoAccount,
                CosmosStakeRequest.delegate(val1, BigInteger.ONE),
            )
        }
        // An account address as the validator is refused.
        expectRefusal {
            CosmosStakingPolicy.validate(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.delegate(delegator, BigInteger.ONE),
            )
        }
    }

    // -- signing guards --

    @Test
    fun signRefusesKeyThatDoesNotOwnDelegator() {
        // d = 2 does not own d = 1's address.
        val otherKey = ByteArray(32).also { it[31] = 2 }
        val message = expectRefusal {
            CosmosStaking.sign(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.delegate(val1, BigInteger.ONE),
                7L, 3L, otherKey,
            )
        }
        assertTrue(message, message.contains("doesn't match"))
    }

    @Test
    fun signRefusesBadAccountFiguresAndKeys() {
        val request = CosmosStakeRequest.delegate(val1, BigInteger.ONE)
        expectRefusal {
            CosmosStaking.sign(CosmosChains.COSMOS_HUB, delegator, request, -1L, 0L, privKey.copyOf())
        }
        expectRefusal {
            CosmosStaking.sign(CosmosChains.COSMOS_HUB, delegator, request, 0L, -1L, privKey.copyOf())
        }
        expectRefusal {
            CosmosStaking.sign(CosmosChains.COSMOS_HUB, delegator, request, 0L, 0L, ByteArray(31))
        }
        expectRefusal {
            CosmosStaking.sign(CosmosChains.COSMOS_HUB, delegator, request, 0L, 0L, ByteArray(32))
        }
    }

    @Test
    fun signRunsValidationBeforeSigning() {
        // Unsupported chain + valid everything else: still refused.
        expectRefusal {
            CosmosStaking.sign(
                CosmosChains.THORCHAIN, delegator,
                CosmosStakeRequest.delegate(val1, BigInteger.ONE),
                0L, 0L, privKey.copyOf(),
            )
        }
        // Over-balance delegate: refused at sign, not just validate.
        expectRefusal {
            CosmosStaking.sign(
                CosmosChains.COSMOS_HUB, delegator,
                CosmosStakeRequest.delegate(val1, BigInteger.valueOf(1_000_000L)),
                7L, 3L, privKey.copyOf(),
                availableBalanceBaseUnits = BigInteger.valueOf(1_000_000L),
            )
        }
    }

    // -- plain error copy --

    @Test
    fun nodeRejectionsMapToPlainCopy() {
        val atom = CosmosChains.COSMOS_HUB
        assertTrue(
            CosmosStakingErrors.plain(
                atom, "insufficient funds to pay for fees; 0uatom < 6250uatom",
            ).contains("Not enough ATOM"),
        )
        assertTrue(
            CosmosStakingErrors.plain(atom, "out of gas in location: WritePerByte")
                .contains("ran out of gas"),
        )
        assertTrue(
            CosmosStakingErrors.plain(atom, "validator does not exist")
                .contains("couldn't be found"),
        )
        assertTrue(
            CosmosStakingErrors.plain(atom, "validator is jailed")
                .contains("jailed"),
        )
        assertTrue(
            CosmosStakingErrors.plain(atom, "no delegation for (address, validator) tuple")
                .contains("nothing staked"),
        )
        assertTrue(
            CosmosStakingErrors.plain(atom, "account sequence mismatch, expected 4, got 3")
                .contains("still settling"),
        )
        // Unknown wording still gets a plain line, never the raw log.
        val fallback = CosmosStakingErrors.plain(atom, "codespace staking code 42: ???")
        assertTrue(fallback, fallback.contains("rejected"))
        assertFalse(fallback, fallback.contains("codespace"))
    }

    // -- staking reads (parses) --

    @Test
    fun parseValidators() {
        val validators = CosmosParses.parseValidators(
            obj(
                """{"validators":[
                  {"operator_address":"$val1","jailed":false,"status":"BOND_STATUS_BONDED",
                   "tokens":"123456789","description":{"moniker":"Example Validator"},
                   "commission":{"commission_rates":{"rate":"0.050000000000000000"}}},
                  {"operator_address":"$val2","jailed":true,"status":"BOND_STATUS_BONDED",
                   "tokens":"42","description":{"moniker":""}}
                ],"pagination":{"next_key":null,"total":"2"}}""",
            ),
        )
        assertEquals(2, validators.size)
        assertEquals("Example Validator", validators[0].moniker)
        assertEquals(BigInteger.valueOf(123_456_789L), validators[0].tokensBaseUnits)
        assertEquals(0, BigDecimal("0.05").compareTo(validators[0].commissionRate))
        assertFalse(validators[0].jailed)
        // Missing moniker falls back to the address; missing
        // commission is null, never a fabricated 0%.
        assertEquals(val2, validators[1].moniker)
        assertNull(validators[1].commissionRate)
        assertTrue(validators[1].jailed)
        // Missing array / truncated page: unknown, throws.
        runCatching { CosmosParses.parseValidators(obj("""{}""")) }
            .onSuccess { throw AssertionError("missing validators array must throw") }
        runCatching {
            CosmosParses.parseValidators(
                obj("""{"validators":[],"pagination":{"next_key":"abc"}}"""),
            )
        }.onSuccess { throw AssertionError("truncated validators page must throw") }
    }

    @Test
    fun parseRewardsByValidator() {
        val rewards = CosmosParses.parseRewardsByValidator(
            obj(
                """{"rewards":[
                  {"validator_address":"$val1","reward":[{"denom":"uatom","amount":"1234.567"}]},
                  {"validator_address":"$val2","reward":[{"denom":"uatom","amount":"0.000"}]},
                  {"validator_address":"$val2","reward":[{"denom":"other","amount":"999"}]}
                ],"total":[{"denom":"uatom","amount":"1234.567"}]}""",
            ),
            "uatom",
        )
        // Zero and other-denom entries are not claim targets.
        assertEquals(1, rewards.size)
        assertEquals(val1, rewards[0].validatorAddress)
        assertEquals(0, BigDecimal("1234.567").compareTo(rewards[0].rawAmount))
        runCatching { CosmosParses.parseRewardsByValidator(obj("""{}"""), "uatom") }
            .onSuccess { throw AssertionError("missing rewards array must throw") }
    }

    @Test
    fun parseUnbondingDelegations() {
        val unbonding = CosmosParses.parseUnbondingDelegations(
            obj(
                """{"unbonding_responses":[
                  {"delegator_address":"$delegator","validator_address":"$val1","entries":[
                    {"creation_height":"100","completion_time":"2026-12-31T00:00:00Z",
                     "initial_balance":"500000","balance":"500000"},
                    {"creation_height":"101","completion_time":"2027-01-01T00:00:00Z",
                     "initial_balance":"250000","balance":"250000"}
                  ]}
                ],"pagination":{"next_key":null,"total":"1"}}""",
            ),
        )
        assertEquals(2, unbonding.size)
        assertEquals(BigInteger.valueOf(500_000L), unbonding[0].rawAmount)
        assertEquals("2026-12-31T00:00:00Z", unbonding[0].completionTime)
        assertEquals(val1, unbonding[1].validatorAddress)
        runCatching { CosmosParses.parseUnbondingDelegations(obj("""{}""")) }
            .onSuccess { throw AssertionError("missing unbonding array must throw") }
        runCatching {
            CosmosParses.parseUnbondingDelegations(
                obj("""{"unbonding_responses":[],"pagination":{"next_key":"abc"}}"""),
            )
        }.onSuccess { throw AssertionError("truncated unbonding page must throw") }
    }
}
