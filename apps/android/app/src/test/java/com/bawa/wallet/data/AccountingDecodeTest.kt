package com.bawa.wallet.data

import com.bawa.wallet.accounting.AccountingEvent
import com.bawa.wallet.accounting.EventKind
import com.bawa.wallet.accounting.Family
import com.bawa.wallet.accounting.PriceTier
import com.bawa.wallet.accounting.Provenance
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigInteger

/**
 * DEEP-FIX (DL-112): a stored accounting row this build
 * cannot decode is skipped (null), never fatal to the whole
 * pool read — the strict decode threw on valueOf / BigInteger.
 */
class AccountingDecodeTest {

    private fun validEntity(): AccountingEventEntity = AccountingEvent(
        id = 0L,
        account = "0xabc",
        family = Family.EVM,
        chainId = 8453,
        txHash = "0xhash",
        legIndex = 0,
        timestampMillis = 1000L,
        kind = EventKind.ACQUIRE,
        assetKey = "8453:native",
        amountRaw = BigInteger("100"),
        unitPriceUsd = null,
        priceTier = PriceTier.UNKNOWN,
        provenance = Provenance.JOURNAL,
        feeAssetKey = null,
        feeAmountRaw = null,
        feeUsd = null,
    ).toEntity()

    @Test
    fun validRowDecodes() {
        assertNotNull(validEntity().toDomainOrNull(1L))
    }

    @Test
    fun unrecognisedEnumRowIsSkippedNotFatal() {
        assertNull(validEntity().copy(kind = "FUTURE_KIND").toDomainOrNull(1L))
        assertNull(validEntity().copy(family = "FUTURE_FAMILY").toDomainOrNull(1L))
        assertNull(validEntity().copy(priceTier = "FUTURE_TIER").toDomainOrNull(1L))
    }

    @Test
    fun unparseableNumberRowIsSkippedNotFatal() {
        assertNull(validEntity().copy(amountRaw = "not-a-number").toDomainOrNull(1L))
    }
}
