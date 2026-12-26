package com.bawa.wallet.dapp

import com.bawa.wallet.send.Signer
import com.bawa.wallet.ui.StepUpValue
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** CONNECT3H unit: session binding, permissions, queue,
 *  watch refusal, navigation invalidation, gated signing. */
class DappSessionTest {

    private val address = "0x1111111111111111111111111111111111111111"
    private val origin = DappOrigin("app.example.com")

    private class FakeHost(
        var watch: Boolean = false,
        var unlocked: Boolean = true,
    ) : DappSession.Host {
        val account = DappSession.Account(
            0, "Account 1", "0x1111111111111111111111111111111111111111",
        )
        var signCount = 0
        val stepUpActions = mutableListOf<Pair<String, StepUpValue>>()
        override fun accounts() = listOf(account)
        override fun currentAccount() = if (watch) null else account
        override fun isWatch() = watch
        override fun isUnlocked() = unlocked
        override fun selectAccount(index: Int) = Unit
        override fun signer(): Signer {
            if (watch) throw IllegalStateException("watch-only")
            signCount++
            return Signer { ByteArray(65) { i -> if (i == 64) 0 else 1 } }
        }
        override fun requireStepUp(action: String, value: StepUpValue) {
            stepUpActions += action to value
        }
        override fun screeningOn() = true
        override fun allowlistOn() = false
    }

    private class FakeStore : DappSession.Store {
        var permissions: Map<String, DappPermission> = emptyMap()
        var firstUse = false
        override fun loadPermissions() = permissions
        override fun savePermissions(permissions: Map<String, DappPermission>) {
            this.permissions = permissions
        }
        override fun firstUseAcked() = firstUse
        override fun markFirstUseAcked() {
            firstUse = true
        }
    }

    private fun session(
        host: FakeHost = FakeHost(),
        store: FakeStore = FakeStore(),
        scope: kotlinx.coroutines.CoroutineScope,
    ): DappSession {
        val session = DappSession(host, store, scope)
        session.onNavigation(origin, 1)
        return session
    }

    private fun params(json: String): JsonElement = Json.parseToJsonElement(json)

    private suspend fun awaitPending(session: DappSession): DappSession.Pending =
        withTimeout(5_000) {
            while (session.state.value.pending == null) delay(10)
            session.state.value.pending!!
        }

    @Test
    fun connectApprovePersistAndAccounts() = runBlocking {
        val store = FakeStore()
        val session = session(store = store, scope = this)
        // Before connect: no accounts, reads refused.
        val before = session.handle("eth_accounts", null, origin, 1)
        assertEquals(0, before.jsonArray.size)
        assertDappError(4100) {
            runBlocking { session.handle("eth_blockNumber", params("[]"), origin, 1) }
        }
        val request = async {
            session.handle("eth_requestAccounts", params("[]"), origin, 1)
        }
        val pending = awaitPending(session) as DappSession.ConnectPending
        assertEquals("app.example.com", pending.origin.host)
        session.approveConnect(pending, pending.accounts.first())
        val result = withTimeout(5_000) { request.await() }
        assertEquals(address, result.jsonArray[0].jsonPrimitive.content)
        assertTrue(store.permissions.containsKey(origin.key))
        assertTrue(store.firstUse)
        // Second request: persisted permission, no sheet.
        val again = session.handle("eth_requestAccounts", params("[]"), origin, 1)
        assertEquals(address, again.jsonArray[0].jsonPrimitive.content)
        assertEquals(null, session.state.value.pending)
        // Revoke: accounts empty again.
        session.handle(
            "wallet_revokePermissions",
            params("""[{"eth_accounts":{}}]"""), origin, 1,
        )
        assertEquals(
            0,
            session.handle("eth_accounts", null, origin, 1).jsonArray.size,
        )
        Unit
    }

    @Test
    fun connectRejectCooldown() = runBlocking {
        val session = session(scope = this)
        val request = async {
            runCatching {
                session.handle("eth_requestAccounts", params("[]"), origin, 1)
            }
        }
        val pending = awaitPending(session)
        session.reject(pending)
        val outcome = withTimeout(5_000) { request.await() }
        assertEquals(4001, (outcome.exceptionOrNull() as DappError).code)
        // Immediate re-prompt is cooled down, no new sheet.
        assertDappError(4001) {
            runBlocking {
                session.handle("eth_requestAccounts", params("[]"), origin, 1)
            }
        }
        assertEquals(null, session.state.value.pending)
        Unit
    }

    @Test
    fun watchRefusesConnect() = runBlocking {
        val session = session(host = FakeHost(watch = true), scope = this)
        assertDappError(4100) {
            runBlocking {
                session.handle("eth_requestAccounts", params("[]"), origin, 1)
            }
        }
        assertTrue(session.state.value.notice?.contains("Watch-only") == true)
        Unit
    }

    @Test
    fun navigationInvalidatesPending() = runBlocking {
        val session = session(scope = this)
        val request = async {
            runCatching {
                session.handle("eth_requestAccounts", params("[]"), origin, 1)
            }
        }
        awaitPending(session)
        // Page navigates away while the sheet is open.
        session.onNavigation(DappOrigin("other.example.com"), 2)
        val outcome = withTimeout(5_000) { request.await() }
        assertEquals(4001, (outcome.exceptionOrNull() as DappError).code)
        assertEquals(null, session.state.value.pending)
        // Stale-generation requests are disconnected.
        assertDappError(4900) {
            runBlocking { session.handle("eth_chainId", null, origin, 1) }
        }
        Unit
    }

    @Test
    fun switchChainApprovalAndUnknown() = runBlocking {
        val store = FakeStore()
        store.permissions = mapOf(
            origin.key to DappPermission(
                origin.key, address, 1, System.currentTimeMillis(),
            ),
        )
        val session = session(store = store, scope = this)
        assertDappError(4902) {
            runBlocking {
                session.handle(
                    "wallet_switchEthereumChain",
                    params("""[{"chainId":"0x9999"}]"""), origin, 1,
                )
            }
        }
        val request = async {
            session.handle(
                "wallet_switchEthereumChain",
                params("""[{"chainId":"0x2105"}]"""), origin, 1,
            )
        }
        val pending = awaitPending(session) as DappSession.SwitchChainPending
        assertEquals(8453L, pending.to.chainId)
        session.approveSwitchChain(pending)
        withTimeout(5_000) { request.await() }
        assertEquals(
            "0x2105",
            session.handle("eth_chainId", null, origin, 1).jsonPrimitive.content,
        )
        Unit
    }

    @Test
    fun personalSignGatedAndQueued() = runBlocking {
        val host = FakeHost()
        val store = FakeStore()
        store.permissions = mapOf(
            origin.key to DappPermission(origin.key, address, 1, System.currentTimeMillis()),
        )
        store.firstUse = true
        val session = session(host = host, store = store, scope = this)
        // Connected via persisted permission after navigation.
        assertEquals(
            address,
            session.handle("eth_accounts", null, origin, 1)
                .jsonArray[0].jsonPrimitive.content,
        )
        val first = async {
            session.handle(
                "personal_sign",
                params("""["hello", "$address"]"""), origin, 1,
            )
        }
        val second = async {
            runCatching {
                session.handle(
                    "personal_sign",
                    params("""["again", "$address"]"""), origin, 1,
                )
            }
        }
        val pending = awaitPending(session) as DappSession.PersonalSignPending
        delay(100)
        // One sheet at a time; second is queued visibly.
        assertEquals(1, session.state.value.queuedCount)
        assertEquals(0, host.signCount)
        session.approvePersonalSign(pending)
        val signature = withTimeout(5_000) { first.await() }
            .jsonPrimitive.content
        assertTrue(signature.startsWith("0x"))
        assertEquals(132, signature.length)
        // v normalised to 27.
        assertTrue(signature.endsWith("1b"))
        assertEquals(1, host.signCount)
        assertEquals("dapp-sign", host.stepUpActions.first().first)
        // Second sheet now active; reject it.
        val secondPending = awaitPending(session)
        session.reject(secondPending)
        val outcome = withTimeout(5_000) { second.await() }
        assertTrue(outcome.isFailure)
        Unit
    }

    @Test
    fun signRefusedWhenNotConnectedOrWrongAccount() = runBlocking {
        val session = session(scope = this)
        assertDappError(4100) {
            runBlocking {
                session.handle(
                    "personal_sign",
                    params("""["hello", "$address"]"""), origin, 1,
                )
            }
        }
        // Refused methods never reach a sheet.
        assertDappError(4200) {
            runBlocking {
                session.handle("eth_sign", params("""["$address","0x00"]"""), origin, 1)
            }
        }
        assertDappError(4200) {
            runBlocking {
                session.handle("wallet_sendCalls", params("[]"), origin, 1)
            }
        }
        Unit
    }

    @Test
    fun siweMismatchBlocked() = runBlocking {
        val store = FakeStore()
        store.permissions = mapOf(
            origin.key to DappPermission(origin.key, address, 1, System.currentTimeMillis()),
        )
        val session = session(store = store, scope = this)
        val message = "evil.example wants you to sign in with your " +
            "Ethereum account:\n$address\n\nChain ID: 1"
        val hex = "0x" + message.toByteArray().joinToString("") {
            "%02x".format(it)
        }
        assertDappError(-32602) {
            runBlocking {
                session.handle(
                    "personal_sign",
                    params("""["$hex", "$address"]"""), origin, 1,
                )
            }
        }
        assertEquals(null, session.state.value.pending)
        Unit
    }

    @Test
    fun stepUpChallengeKeepsRequestAlive() = runBlocking {
        val host = FakeHost()
        val store = FakeStore()
        store.permissions = mapOf(
            origin.key to DappPermission(origin.key, address, 1, System.currentTimeMillis()),
        )
        val session = session(host = host, store = store, scope = this)
        // Opaque message => Unpriceable step-up class.
        var challenge = true
        val throwingHost = object : DappSession.Host by host {
            override fun requireStepUp(action: String, value: StepUpValue) {
                if (challenge) {
                    throw com.bawa.wallet.ui.StepUpRequiredException()
                }
            }
        }
        val session2 = DappSession(throwingHost, store, this)
        session2.onNavigation(origin, 1)
        val request = async {
            runCatching {
                session2.handle(
                    "personal_sign",
                    params("""["0xdeadbeef", "$address"]"""), origin, 1,
                )
            }
        }
        val pending = awaitPending(session2) as DappSession.PersonalSignPending
        try {
            session2.approvePersonalSign(pending)
            fail("expected step-up challenge")
        } catch (e: com.bawa.wallet.ui.StepUpRequiredException) {
            // Sheet stays open; nothing signed.
        }
        assertEquals(0, host.signCount)
        challenge = false
        session2.approvePersonalSign(pending)
        val outcome = withTimeout(5_000) { request.await() }
        assertTrue(outcome.isSuccess)
        assertEquals(1, host.signCount)
        Unit
    }


    @Test
    fun switchAndGetLogsRefusedWithoutConnectionAndBounds() = runBlocking {
        val session = session(scope = this)
        // AQ01: no chain switch before connect.
        assertDappError(4100) {
            runBlocking {
                session.handle(
                    "wallet_switchEthereumChain",
                    params("""[{"chainId":"0x2105"}]"""), origin, 1,
                )
            }
        }
        assertEquals(null, session.state.value.pending)
        Unit
    }

    @Test
    fun getLogsNeedsExplicitBoundedRange() = runBlocking {
        val store = FakeStore()
        store.permissions = mapOf(
            origin.key to DappPermission(
                origin.key, address, 1, System.currentTimeMillis(),
            ),
        )
        val session = session(store = store, scope = this)
        for (filter in listOf(
            """[{}]""",
            """[{"fromBlock":"earliest","toBlock":"latest"}]""",
            """[{"fromBlock":"0x1"}]""",
            """[{"blockHash":"0xabc"}]""",
            """[{"fromBlock":"0x0","toBlock":"0x186a1"}]""",
        )) {
            assertDappError(-32602) {
                runBlocking {
                    session.handle("eth_getLogs", params(filter), origin, 1)
                }
            }
        }
        Unit
    }

    @Test
    fun expiredPermissionDoesNotReconnectAndRevokeListWorks() = runBlocking {
        val store = FakeStore()
        val old = System.currentTimeMillis() -
            DappPermission.MAX_AGE_MS - 1
        store.permissions = mapOf(
            origin.key to DappPermission(origin.key, address, 1, old),
        )
        val session = session(store = store, scope = this)
        assertEquals(
            0,
            session.handle("eth_accounts", null, origin, 1).jsonArray.size,
        )
        assertTrue(store.permissions.isEmpty())
        assertTrue(session.connectedSites().isEmpty())
        // A fresh permission lists and revokes by origin key.
        val store2 = FakeStore()
        store2.permissions = mapOf(
            origin.key to DappPermission(
                origin.key, address, 1, System.currentTimeMillis(),
            ),
        )
        val session2 = session(store = store2, scope = this)
        assertEquals(1, session2.connectedSites().size)
        assertTrue(session2.revokeSite(origin.key))
        assertTrue(session2.connectedSites().isEmpty())
        assertEquals(
            0,
            session2.handle("eth_accounts", null, origin, 1).jsonArray.size,
        )
        Unit
    }

    private fun assertDappError(code: Int, block: () -> Unit) {
        try {
            block()
            fail("expected DappError $code")
        } catch (e: DappError) {
            assertEquals(code, e.code)
        }
    }
}
