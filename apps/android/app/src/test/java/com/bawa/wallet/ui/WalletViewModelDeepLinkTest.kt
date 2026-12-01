package com.bawa.wallet.ui

import com.bawa.wallet.data.ChainRegistry
import com.bawa.wallet.data.TokenRepository
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Still-open §75 (9) — JVM unit tests for the OS-level deep-link
 * routing in WalletViewModel.onDeepLink: a recognised payment link
 * prefills Send exactly as a QR scan of the same text would and
 * opens the Send screen, while anything else is ignored with no
 * navigation. Uses the real bundled registry (chains.json +
 * tokens.json), like WalletViewModelScanTest.
 */
class WalletViewModelDeepLinkTest {

    private fun registry(): ChainRegistry =
        ChainRegistry.load(File("src/main/assets/registry/chains.json").readText())

    private fun tokens(): TokenRepository =
        TokenRepository.load(File("src/main/assets/registry/tokens.json").readText())

    private fun viewModel(): WalletViewModel =
        WalletViewModel(chainRegistry = registry(), tokenRepository = tokens())

    private val ethAddress = "0x742d35Cc6634C0532925a3b844Bc454e4438f44e"
    private val recipient = "0x4e2CA414541B24df8761959A5Cd02c27B71bb092"
    private val btcAddress = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq"
    private val tonAddress = "EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ"

    @Test
    fun bip21DeepLinkPrefillsSendAndOpensIt() {
        val vm = viewModel()
        assertEquals(Screen.Welcome, vm.currentScreen.value)

        assertTrue(vm.onDeepLink("bitcoin:$btcAddress?amount=0.5&label=My%20Shop"))

        assertEquals(Screen.Send, vm.currentScreen.value)
        assertEquals(btcAddress, vm.sendRecipient.value)
        val request = vm.scannedPayment.value
        assertTrue(request != null)
        request!!
        assertEquals("btc", request.chain)
        assertEquals("0.5", request.amount)
        assertEquals("My Shop", request.label)
    }

    @Test
    fun eip681DeepLinkPrefillsSendAndOpensIt() {
        val vm = viewModel()

        assertTrue(
            vm.onDeepLink(
                "ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1" +
                    "/transfer?address=$recipient&uint256=25000000",
            ),
        )

        assertEquals(Screen.Send, vm.currentScreen.value)
        assertEquals(recipient, vm.sendRecipient.value)
        val request = vm.scannedPayment.value
        assertTrue(request != null)
        request!!
        assertEquals("eth", request.chain)
        assertEquals("25", request.amount)
        assertEquals("0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", request.tokenContract)
    }

    @Test
    fun tonDeepLinkPrefillsSendAndOpensIt() {
        val vm = viewModel()

        assertTrue(vm.onDeepLink("ton://transfer/$tonAddress?amount=1000000000"))

        assertEquals(Screen.Send, vm.currentScreen.value)
        assertEquals(tonAddress, vm.sendRecipient.value)
        val request = vm.scannedPayment.value
        assertTrue(request != null)
        request!!
        assertEquals("ton", request.chain)
        assertEquals("1", request.amount)
    }

    @Test
    fun solanaPayDeepLinkPrefillsSendAndOpensIt() {
        val vm = viewModel()

        assertTrue(
            vm.onDeepLink(
                "solana:DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK?amount=1.5",
            ),
        )

        assertEquals(Screen.Send, vm.currentScreen.value)
        assertEquals("DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK", vm.sendRecipient.value)
        val request = vm.scannedPayment.value
        assertTrue(request != null)
        request!!
        assertEquals("sol", request.chain)
        assertEquals("1.5", request.amount)
    }

    @Test
    fun nonPaymentDeepLinkIsIgnoredWithoutNavigation() {
        val vm = viewModel()

        assertFalse(vm.onDeepLink("https://example.com/pay?amount=1"))
        assertFalse(vm.onDeepLink("bawa://send?address=$ethAddress"))
        assertFalse(vm.onDeepLink(null))
        assertFalse(vm.onDeepLink(""))

        assertEquals(Screen.Welcome, vm.currentScreen.value)
        assertEquals("", vm.sendRecipient.value)
        assertNull(vm.scannedPayment.value)
    }

    @Test
    fun tronAndBareTonDeepLinksAreIgnored() {
        val vm = viewModel()

        assertFalse(vm.onDeepLink("tron:TXrL8D8yP8yP8yP8yP8yP8yP8yP8yP8yP8yP8y"))
        assertFalse(vm.onDeepLink("ton:$tonAddress"))
        assertFalse(vm.onDeepLink("ton://send/$tonAddress"))

        assertEquals(Screen.Welcome, vm.currentScreen.value)
        assertEquals("", vm.sendRecipient.value)
    }

    @Test
    fun plainAddressIsNotADeepLink() {
        val vm = viewModel()

        assertFalse(vm.onDeepLink(ethAddress))

        assertEquals(Screen.Welcome, vm.currentScreen.value)
        assertEquals("", vm.sendRecipient.value)
    }

    @Test
    fun unparseablePaymentSchemeLinkStillOpensSendVerbatim() {
        val vm = viewModel()
        val uri = "ethereum:$ethAddress@999999?value=1"

        assertTrue(vm.onDeepLink(uri))

        assertEquals(Screen.Send, vm.currentScreen.value)
        assertEquals(uri, vm.sendRecipient.value)
        assertNull(vm.scannedPayment.value)
    }

    @Test
    fun deepLinkWithoutRegistryKeepsVerbatimBehaviour() {
        val vm = WalletViewModel()

        assertTrue(vm.onDeepLink("bitcoin:$btcAddress?amount=0.5"))

        assertEquals(Screen.Send, vm.currentScreen.value)
        assertEquals("bitcoin:$btcAddress?amount=0.5", vm.sendRecipient.value)
        assertNull(vm.scannedPayment.value)
    }

    // DA-152: while locked, a payment link prefills nothing — no
    // recipient, no scanned request, no scanner target — and the app
    // lands on the locked home screen instead of Send.
    @Test
    fun deepLinkWhileLockedDropsPayloadAndOpensLockedHome() {
        val vm = viewModel()
        vm.lock()
        assertTrue(vm.locked.value)

        assertTrue(vm.onDeepLink("bitcoin:$btcAddress?amount=0.5&label=My%20Shop"))

        assertEquals(Screen.Portfolio, vm.currentScreen.value)
        assertEquals("", vm.sendRecipient.value)
        assertNull(vm.scannedPayment.value)
        assertNull(vm.scanTarget.value)
    }

    // DA-152: the payload is dropped, not deferred — tapping the
    // same link again after unlocking prefills Send as normal.
    @Test
    fun deepLinkAfterUnlockPrefillsAgain() {
        val vm = viewModel()
        vm.lock()
        assertTrue(vm.onDeepLink("bitcoin:$btcAddress?amount=0.5&label=My%20Shop"))
        assertEquals(Screen.Portfolio, vm.currentScreen.value)

        vm.unlock()
        assertTrue(vm.onDeepLink("bitcoin:$btcAddress?amount=0.5&label=My%20Shop"))

        assertEquals(Screen.Send, vm.currentScreen.value)
        assertEquals(btcAddress, vm.sendRecipient.value)
        assertTrue(vm.scannedPayment.value != null)
    }
}
