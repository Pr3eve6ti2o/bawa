package com.bawa.wallet.dapp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

/** CONNECT3H unit: origin, method policy, params, codec, queue. */
class DappCoreTest {

    @Test
    fun originParsing() {
        assertEquals(
            DappOrigin("app.uniswap.org"),
            DappOrigin.fromUrl("https://app.uniswap.org/swap?x=1"),
        )
        assertEquals(
            DappOrigin("example.com", 8443),
            DappOrigin.fromUrl("https://example.com:8443/"),
        )
        assertEquals("https://example.com:8443", DappOrigin("example.com", 8443).key)
        // Userinfo phishing shape, http, junk: no origin.
        assertNull(DappOrigin.fromUrl("https://app.uniswap.org@evil.example/"))
        assertNull(DappOrigin.fromUrl("http://app.uniswap.org/"))
        assertNull(DappOrigin.fromUrl("about:blank"))
        assertNull(DappOrigin.fromUrl(null))
        assertNull(DappOrigin.fromUrl(""))
        assertNull(DappOrigin.fromUrl("https:///path"))
    }

    @Test
    fun methodPolicyRefusesDangerous() {
        for (method in listOf(
            "eth_sign", "eth_signTypedData", "eth_signTypedData_v1",
            "eth_signTypedData_v3", "eth_signTransaction",
            "eth_sendRawTransaction", "eth_decrypt",
            "eth_getEncryptionPublicKey", "wallet_sendCalls",
            "wallet_getCapabilities", "eth_subscribe",
            "debug_traceTransaction", "admin_peers", "personal_unlockAccount",
            "miner_start", "wallet_watchAsset", "unknown_method",
        )) {
            assertEquals(method, DappMethodKind.REFUSED, DappMethodPolicy.kindOf(method))
        }
        assertEquals(
            DappMethodKind.APPROVAL,
            DappMethodPolicy.kindOf("eth_sendTransaction"),
        )
        assertEquals(
            DappMethodKind.READ_PASSTHROUGH,
            DappMethodPolicy.kindOf("eth_call"),
        )
        assertEquals(DappMethodKind.LOCAL, DappMethodPolicy.kindOf("eth_chainId"))
    }

    private fun params(json: String) = Json.parseToJsonElement(json)

    @Test
    fun personalSignParamOrders() {
        val address = "0x1111111111111111111111111111111111111111"
        val (msg1, addr1) = DappParams.personalSign(
            params("""["0x68656c6c6f", "$address"]"""),
        )
        assertEquals("hello", String(msg1))
        assertEquals(address, addr1)
        val (msg2, addr2) = DappParams.personalSign(
            params("""["$address", "hello"]"""),
        )
        assertEquals("hello", String(msg2))
        assertEquals(address, addr2)
        // Ambiguous (two addresses) refuses rather than guesses.
        assertDappError(-32602) {
            DappParams.personalSign(params("""["$address", "$address"]"""))
        }
        assertDappError(-32602) {
            DappParams.personalSign(params("""["0xzz", "$address"]"""))
        }
    }

    @Test
    fun sendTransactionValidation() {
        val from = "0x1111111111111111111111111111111111111111"
        val to = "0x2222222222222222222222222222222222222222"
        val ok = DappParams.sendTransaction(
            params("""[{"from":"$from","to":"$to","value":"0x10","data":"0xabcd","gas":"0x5208"}]"""),
        )
        assertEquals(BigInteger.valueOf(16), ok.value)
        assertEquals(2, ok.data.size)
        assertEquals(BigInteger.valueOf(21000), ok.gasLimit)
        // Contract creation refused.
        assertDappError(-32602) {
            DappParams.sendTransaction(params("""[{"from":"$from","value":"0x0"}]"""))
        }
        // EIP-7702 / access list refused.
        assertDappError(-32602) {
            DappParams.sendTransaction(
                params("""[{"from":"$from","to":"$to","authorizationList":[]}]"""),
            )
        }
        assertDappError(-32602) {
            DappParams.sendTransaction(
                params("""[{"from":"$from","to":"$to","accessList":[]}]"""),
            )
        }
        // Bad quantities / gas cap / malformed data.
        assertDappError(-32602) {
            DappParams.sendTransaction(
                params("""[{"from":"$from","to":"$to","value":"-1"}]"""),
            )
        }
        assertDappError(-32602) {
            DappParams.sendTransaction(
                params("""[{"from":"$from","to":"$to","value":"1.5"}]"""),
            )
        }
        assertDappError(-32602) {
            DappParams.sendTransaction(
                params("""[{"from":"$from","to":"$to","gas":"0x77359400"}]"""),
            )
        }
        assertDappError(-32602) {
            DappParams.sendTransaction(
                params("""[{"from":"$from","to":"$to","data":"0xabc"}]"""),
            )
        }
    }

    @Test
    fun chainIdParamValidation() {
        assertEquals(8453L, DappParams.chainIdParam(params("""[{"chainId":"0x2105"}]""")))
        assertDappError(-32602) { DappParams.chainIdParam(params("""[{}]""")) }
        assertDappError(-32602) {
            DappParams.chainIdParam(params("""[{"chainId":"8453"}]"""))
        }
    }

    @Test
    fun permissionCodecRoundTripAndCorruption() {
        val permission = DappPermission(
            "https://app.uniswap.org",
            "0x1111111111111111111111111111111111111111",
            8453, 123L,
        )
        val decoded = DappPermissionCodec.decode(
            DappPermissionCodec.encode(listOf(permission)),
        )
        assertEquals(mapOf(permission.origin to permission), decoded)
        assertTrue(DappPermissionCodec.decode("not json").isEmpty())
        assertTrue(DappPermissionCodec.decode(null).isEmpty())
        // Unknown chain / bad address / non-origin keys dropped.
        val corrupt = """{
          "https://ok.example":{"address":"0x1111111111111111111111111111111111111111","chainId":999999,"grantedAtMs":1},
          "http://bad.example":{"address":"0x1111111111111111111111111111111111111111","chainId":1,"grantedAtMs":1},
          "https://bad2.example":{"address":"nope","chainId":1,"grantedAtMs":1}
        }"""
        assertTrue(DappPermissionCodec.decode(corrupt).isEmpty())
    }

    @Test
    fun approvalQueueFifoAndCap() {
        val queue = DappApprovalQueue<String>(maxQueued = 2)
        assertTrue(queue.offer("a"))
        assertEquals(false, queue.offer("b"))
        assertEquals(false, queue.offer("c"))
        assertDappError(-32002) { queue.offer("d") }
        assertEquals("b", queue.complete("a"))
        assertEquals("c", queue.complete("b"))
        assertNull(queue.complete("c"))
        queue.offer("x")
        queue.offer("y")
        assertEquals(listOf("x", "y"), queue.drainAll())
        assertEquals(0, queue.size())
    }

    @Test
    fun providerScriptIdentityAndToken() {
        val script = ProviderScript.build("deadbeefcafe", "0x2105", null)
        assertTrue(script.contains("isMetaMask: false"))
        assertTrue(script.contains("isBawaWallet: true"))
        assertTrue(script.contains("eip6963:announceProvider"))
        assertTrue(script.contains("com.bawa.wallet"))
        assertTrue(script.contains("deadbeefcafe"))
        assertTrue(script.contains("0x2105"))
        // Token lives in a closure variable, never on window.
        assertTrue(!script.contains("window.token"))
        assertTrue(!script.contains("__BAWA_TOKEN__"))
        // Deliver escaping cannot break out of the JS string.
        val deliver = ProviderScript.deliver("""{"x":"</script>\""}""")
        assertTrue(!deliver.contains("</script>"))
    }

    companion object {
        fun assertDappError(code: Int, block: () -> Unit) {
            try {
                block()
                fail("expected DappError $code")
            } catch (e: DappError) {
                assertEquals(code, e.code)
            }
        }
    }
}
