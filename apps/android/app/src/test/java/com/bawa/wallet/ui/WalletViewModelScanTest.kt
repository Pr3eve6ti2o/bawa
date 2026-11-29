package com.bawa.wallet.ui

import com.bawa.wallet.data.ChainRegistry
import com.bawa.wallet.data.TokenRepository
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Survey follow-through, Lane 4 — JVM unit tests for the scanner
 * wiring in WalletViewModel.onScanned: a scanned payment URI
 * prefills the Send recipient from the parsed request (and keeps
 * the request in scannedPayment), while any other scanned text
 * keeps the old verbatim behaviour. Uses the real bundled registry
 * (chains.json + tokens.json), so the wiring is tested against the
 * shipped data, not a fake.
 */
class WalletViewModelScanTest {

    private fun registry(): ChainRegistry =
        ChainRegistry.load(File("src/main/assets/registry/chains.json").readText())

    private fun tokens(): TokenRepository =
        TokenRepository.load(File("src/main/assets/registry/tokens.json").readText())

    private fun viewModel(): WalletViewModel =
        WalletViewModel(chainRegistry = registry(), tokenRepository = tokens())

    private val ethAddress = "0x742d35Cc6634C0532925a3b844Bc454e4438f44e"
    private val recipient = "0x4e2CA414541B24df8761959A5Cd02c27B71bb092"
    private val btcAddress = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq"

    @Test
    fun eip681TransferScanFillsParsedRecipientAndRequest() {
        val vm = viewModel()
        vm.openScanner(ScanTarget.SendRecipient)
        vm.onScanned(
            "ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1" +
                "/transfer?address=$recipient&uint256=25000000",
        )

        assertEquals(recipient, vm.sendRecipient.value)
        val request = vm.scannedPayment.value
        assertTrue(request != null)
        request!!
        assertEquals("eth", request.chain)
        assertEquals("25", request.amount)
        assertEquals("0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", request.tokenContract)
        assertEquals(6, request.tokenDecimals)
        assertEquals(
            "Requested: 25 USDC on Ethereum — from a scanned payment link.",
            vm.scannedPaymentSummary(),
        )
    }

    @Test
    fun bip21ScanFillsParsedRecipientAndKeepsLabel() {
        val vm = viewModel()
        vm.openScanner(ScanTarget.SendRecipient)
        vm.onScanned("bitcoin:$btcAddress?amount=0.5&label=My%20Shop")

        assertEquals(btcAddress, vm.sendRecipient.value)
        val request = vm.scannedPayment.value
        assertTrue(request != null)
        request!!
        assertEquals("btc", request.chain)
        assertEquals("0.5", request.amount)
        assertEquals("My Shop", request.label)
        assertEquals(
            "Requested: 0.5 BTC on Bitcoin — from a scanned payment link.",
            vm.scannedPaymentSummary(),
        )
    }

    @Test
    fun plainAddressScanKeepsVerbatimBehaviour() {
        val vm = viewModel()
        vm.openScanner(ScanTarget.SendRecipient)
        vm.onScanned(ethAddress)

        assertEquals(ethAddress, vm.sendRecipient.value)
        assertEquals(ethAddress, vm.scannedAddress.value)
        assertNull(vm.scannedPayment.value)
        assertNull(vm.scannedPaymentSummary())
    }

    @Test
    fun unparseableUriScanKeepsVerbatimBehaviour() {
        val vm = viewModel()
        vm.openScanner(ScanTarget.SendRecipient)
        vm.onScanned("ethereum:$ethAddress@999999?value=1")

        assertEquals("ethereum:$ethAddress@999999?value=1", vm.sendRecipient.value)
        assertNull(vm.scannedPayment.value)
    }

    @Test
    fun receiveCheckScanNeverParses() {
        val vm = viewModel()
        vm.openScanner(ScanTarget.ReceiveCheck)
        vm.onScanned("bitcoin:$btcAddress?amount=0.5")

        assertEquals("bitcoin:$btcAddress?amount=0.5", vm.scannedAddress.value)
        assertEquals("", vm.sendRecipient.value)
        assertNull(vm.scannedPayment.value)
    }

    @Test
    fun handEditingRecipientClearsScannedPayment() {
        val vm = viewModel()
        vm.openScanner(ScanTarget.SendRecipient)
        vm.onScanned("bitcoin:$btcAddress?amount=0.5")
        assertTrue(vm.scannedPayment.value != null)

        vm.setSendRecipient(ethAddress)

        assertEquals(ethAddress, vm.sendRecipient.value)
        assertNull(vm.scannedPayment.value)
    }

    @Test
    fun scanWithoutRegistryKeepsVerbatimBehaviour() {
        val vm = WalletViewModel()
        vm.openScanner(ScanTarget.SendRecipient)
        vm.onScanned("bitcoin:$btcAddress?amount=0.5")

        assertEquals("bitcoin:$btcAddress?amount=0.5", vm.sendRecipient.value)
        assertNull(vm.scannedPayment.value)
    }
}
