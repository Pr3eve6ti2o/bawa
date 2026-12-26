package com.bawa.wallet.dapp

import com.bawa.wallet.chains.Hex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.bouncycastle.jcajce.provider.digest.Keccak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** CONNECT3H unit: EIP-712 hashing vs a hand-built reference
 *  encoding of the specification's Ether Mail example, plus
 *  permit risk decoding and SIWE validation. */
class Eip712Test {

    private fun keccak(data: ByteArray): ByteArray =
        Keccak.Digest256().digest(data)

    private fun word(value: BigInteger): ByteArray {
        val bytes = value.toByteArray()
        val unsigned = if (bytes.size > 1 && bytes[0].toInt() == 0) {
            bytes.copyOfRange(1, bytes.size)
        } else {
            bytes
        }
        return ByteArray(32 - unsigned.size) + unsigned
    }

    private val etherMail = """
    {
      "types": {
        "EIP712Domain": [
          {"name":"name","type":"string"},
          {"name":"version","type":"string"},
          {"name":"chainId","type":"uint256"},
          {"name":"verifyingContract","type":"address"}
        ],
        "Person": [
          {"name":"name","type":"string"},
          {"name":"wallet","type":"address"}
        ],
        "Mail": [
          {"name":"from","type":"Person"},
          {"name":"to","type":"Person"},
          {"name":"contents","type":"string"}
        ]
      },
      "primaryType": "Mail",
      "domain": {
        "name": "Ether Mail",
        "version": "1",
        "chainId": 1,
        "verifyingContract": "0xCcCCccccCCCCcCCCCCCcCcCccCcCCCcCcccccccC"
      },
      "message": {
        "from": {"name": "Cow", "wallet": "0xCD2a3d9F938E13CD947Ec05AbC7FE734Df8DD826"},
        "to": {"name": "Bob", "wallet": "0xbBbBBBBbbBBBbbbBbbBbbbbBBbBbbbbBbBbbBBbB"},
        "contents": "Hello, Bob!"
      }
    }
    """.trimIndent()

    @Test
    fun etherMailMatchesHandBuiltReference() {
        val typed = Eip712.parse(Json.parseToJsonElement(etherMail).jsonObject)

        // encodeType: primary first, dependencies sorted.
        assertEquals(
            "Mail(Person from,Person to,string contents)" +
                "Person(string name,address wallet)",
            Eip712.encodeType("Mail", typed),
        )

        // Hand-built domain separator.
        val domainTypeHash = keccak(
            "EIP712Domain(string name,string version,uint256 chainId,address verifyingContract)"
                .toByteArray(),
        )
        // Well-known EIP712Domain typehash.
        assertEquals(
            "0x8b73c3c69bb8fe3d512ecc4cf759cc79239f7b179b0ffacaa9a75d522b39400f",
            Hex.bytesToHex(domainTypeHash),
        )
        val domainSeparator = keccak(
            domainTypeHash +
                keccak("Ether Mail".toByteArray()) +
                keccak("1".toByteArray()) +
                word(BigInteger.ONE) +
                word(BigInteger("CcCCccccCCCCcCCCCCCcCcCccCcCCCcCcccccccC", 16)),
        )
        assertEquals(
            Hex.bytesToHex(domainSeparator),
            Hex.bytesToHex(Eip712.domainSeparator(typed)),
        )

        // Hand-built mail hashStruct + final digest.
        val personTypeHash = keccak("Person(string name,address wallet)".toByteArray())
        fun person(name: String, wallet: String): ByteArray = keccak(
            personTypeHash + keccak(name.toByteArray()) +
                word(BigInteger(wallet.removePrefix("0x"), 16)),
        )
        val mailTypeHash = keccak(
            ("Mail(Person from,Person to,string contents)" +
                "Person(string name,address wallet)").toByteArray(),
        )
        val mailHash = keccak(
            mailTypeHash +
                person("Cow", "0xCD2a3d9F938E13CD947Ec05AbC7FE734Df8DD826") +
                person("Bob", "0xbBbBBBBbbBBBbbbBbbBbbbbBBbBbbbbBbBbbBBbB") +
                keccak("Hello, Bob!".toByteArray()),
        )
        // EIP-712 specification worked example hashStruct.
        assertEquals(
            "0xc52c0ee5d84264471806290a3f2c4cecfc5490626bf912d01f240d7a274b371e",
            Hex.bytesToHex(mailHash),
        )
        val expectedDigest = keccak(
            byteArrayOf(0x19, 0x01) + domainSeparator + mailHash,
        )
        assertEquals(
            Hex.bytesToHex(expectedDigest),
            Hex.bytesToHex(Eip712.digest(typed)),
        )
        assertEquals(1L, Eip712.domainChainId(typed))
    }

    @Test
    fun arraysBytesAndSignedInts() {
        val json = """
        {
          "types": {
            "EIP712Domain": [{"name":"name","type":"string"}],
            "Batch": [
              {"name":"amounts","type":"uint256[]"},
              {"name":"delta","type":"int128"},
              {"name":"tag","type":"bytes4"},
              {"name":"flag","type":"bool"}
            ]
          },
          "primaryType": "Batch",
          "domain": {"name": "Test"},
          "message": {
            "amounts": ["1", "0x02", 3],
            "delta": "-5",
            "tag": "0xdeadbeef",
            "flag": true
          }
        }
        """.trimIndent()
        val typed = Eip712.parse(Json.parseToJsonElement(json).jsonObject)
        val digest = Eip712.digest(typed)
        assertEquals(32, digest.size)
        // Deterministic, and field-sensitive.
        assertEquals(Hex.bytesToHex(digest), Hex.bytesToHex(Eip712.digest(typed)))
        val changed = Eip712.parse(
            Json.parseToJsonElement(json.replace("\"-5\"", "\"-6\"")).jsonObject,
        )
        assertNotEquals(Hex.bytesToHex(digest), Hex.bytesToHex(Eip712.digest(changed)))
    }

    @Test
    fun malformedTypedDataRefuses() {
        fun expectInvalid(json: String) {
            try {
                Eip712.digest(Eip712.parse(Json.parseToJsonElement(json).jsonObject))
                org.junit.Assert.fail("expected DappError")
            } catch (e: DappError) {
                assertEquals(-32602, e.code)
            }
        }
        // Missing field.
        expectInvalid(
            """{"types":{"EIP712Domain":[],"T":[{"name":"a","type":"uint256"}]},
               "primaryType":"T","domain":{},"message":{}}""",
        )
        // Out-of-range uint8.
        expectInvalid(
            """{"types":{"EIP712Domain":[],"T":[{"name":"a","type":"uint8"}]},
               "primaryType":"T","domain":{},"message":{"a":256}}""",
        )
        // Bad address.
        expectInvalid(
            """{"types":{"EIP712Domain":[],"T":[{"name":"a","type":"address"}]},
               "primaryType":"T","domain":{},"message":{"a":"0x123"}}""",
        )
        // Unknown type.
        expectInvalid(
            """{"types":{"EIP712Domain":[],"T":[{"name":"a","type":"uint7"}]},
               "primaryType":"T","domain":{},"message":{"a":1}}""",
        )
        // Float value.
        expectInvalid(
            """{"types":{"EIP712Domain":[],"T":[{"name":"a","type":"uint256"}]},
               "primaryType":"T","domain":{},"message":{"a":1.5}}""",
        )
    }

    @Test
    fun permitRisksNamed() {
        val max = (BigInteger.ONE.shiftLeft(256) - BigInteger.ONE).toString()
        val json = """
        {
          "types": {
            "EIP712Domain": [
              {"name":"name","type":"string"},
              {"name":"chainId","type":"uint256"},
              {"name":"verifyingContract","type":"address"}
            ],
            "Permit": [
              {"name":"owner","type":"address"},
              {"name":"spender","type":"address"},
              {"name":"value","type":"uint256"},
              {"name":"nonce","type":"uint256"},
              {"name":"deadline","type":"uint256"}
            ]
          },
          "primaryType": "Permit",
          "domain": {"name":"Token","chainId":1,
            "verifyingContract":"0x1111111111111111111111111111111111111111"},
          "message": {
            "owner":"0x1111111111111111111111111111111111111111",
            "spender":"0x2222222222222222222222222222222222222222",
            "value":"$max","nonce":0,"deadline":9999999999
          }
        }
        """.trimIndent()
        val typed = Eip712.parse(Json.parseToJsonElement(json).jsonObject)
        val risks = DappRiskPolicy.typedDataRisks(typed, 1)
        assertTrue(risks.any { it.title.contains("Unlimited") && it.requiresAck })
        assertTrue(risks.any { it.title.contains("Long-lived") })
    }

    @Test
    fun permit2CanonicalAndDelegationRisks() {
        fun permitSingle(verifyingContract: String): String = """
        {
          "types": {
            "EIP712Domain": [
              {"name":"name","type":"string"},
              {"name":"chainId","type":"uint256"},
              {"name":"verifyingContract","type":"address"}
            ],
            "PermitSingle": [
              {"name":"details","type":"PermitDetails"},
              {"name":"spender","type":"address"},
              {"name":"sigDeadline","type":"uint256"}
            ],
            "PermitDetails": [
              {"name":"token","type":"address"},
              {"name":"amount","type":"uint160"},
              {"name":"expiration","type":"uint48"},
              {"name":"nonce","type":"uint48"}
            ]
          },
          "primaryType": "PermitSingle",
          "domain": {"name":"Permit2","chainId":1,
            "verifyingContract":"$verifyingContract"},
          "message": {
            "details": {
              "token":"0x1111111111111111111111111111111111111111",
              "amount":"100","expiration":9999999999,"nonce":0
            },
            "spender":"0x2222222222222222222222222222222222222222",
            "sigDeadline":9999999999
          }
        }
        """.trimIndent()
        val lookalike = Eip712.parse(
            Json.parseToJsonElement(
                permitSingle("0x3333333333333333333333333333333333333333"),
            ).jsonObject,
        )
        val lookalikeRisks = DappRiskPolicy.typedDataRisks(lookalike, 1)
        assertTrue(
            lookalikeRisks.any {
                it.title.contains("canonical Permit2") && it.requiresAck
            },
        )
        assertTrue(
            lookalikeRisks.any { it.title.contains("Long-lived") },
        )
        val canonical = Eip712.parse(
            Json.parseToJsonElement(
                permitSingle(DappRiskPolicy.PERMIT2_CANONICAL),
            ).jsonObject,
        )
        assertTrue(
            DappRiskPolicy.typedDataRisks(canonical, 1)
                .none { it.title.contains("canonical Permit2") },
        )
        // B18: delegation designator is named; ordinary code is not.
        val delegation = DappRiskPolicy.delegationRisk(
            "0xef01001111111111111111111111111111111111111111",
        )
        assertTrue(delegation != null && delegation.requiresAck)
        assertEquals(null, DappRiskPolicy.delegationRisk("0x"))
        assertEquals(null, DappRiskPolicy.delegationRisk(null))
    }

    @Test
    fun personalSignDigestAndReadable() {
        val digest = DappSigning.personalSignDigest("hello".toByteArray())
        val expected = keccak(
            "\u0019Ethereum Signed Message:\n5hello".toByteArray(),
        )
        assertEquals(Hex.bytesToHex(expected), Hex.bytesToHex(digest))
        assertEquals("hello", DappSigning.readableMessage("hello".toByteArray()))
        assertEquals(null, DappSigning.readableMessage(byteArrayOf(0, 1, 2, -1)))
    }

    @Test
    fun siweValidation() {
        val address = "0x1111111111111111111111111111111111111111"
        val good = """
            app.example.com wants you to sign in with your Ethereum account:
            $address

            URI: https://app.example.com/login
            Version: 1
            Chain ID: 8453
            Nonce: abc
            Issued At: 2026-12-19T00:00:00Z
            Expiration Time: 2999-01-01T00:00:00Z
        """.trimIndent()
        val parsed = SiwePolicy.parse(good)
        assertTrue(parsed != null)
        assertEquals(
            null,
            SiwePolicy.blockReason(parsed!!, "app.example.com", address, 8453, 0),
        )
        // Wrong domain / account / chain / expired all block.
        assertTrue(
            SiwePolicy.blockReason(parsed, "evil.example", address, 8453, 0) != null,
        )
        assertTrue(
            SiwePolicy.blockReason(
                parsed, "app.example.com",
                "0x2222222222222222222222222222222222222222", 8453, 0,
            ) != null,
        )
        assertTrue(
            SiwePolicy.blockReason(parsed, "app.example.com", address, 1, 0) != null,
        )
        val expired = SiwePolicy.parse(
            good.replace("2999-01-01", "2020-01-01"),
        )!!
        assertTrue(
            SiwePolicy.blockReason(expired, "app.example.com", address, 8453, 2_000_000_000) != null,
        )
        assertEquals(null, SiwePolicy.parse("just a message"))
    }
}
