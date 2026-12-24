package com.bawa.wallet.send

import com.bawa.wallet.qr.AddressValidation
import kotlinx.serialization.json.jsonPrimitive

/**
 * Recipient address screen via the GoPlus address_security API
 * (keyless tier) — the native-send counterpart of [TokenScreen]
 * (G5 addendum, 3 Dec 2026). A native send has no token contract
 * to screen, so the Defense System's screening check screens the
 * *recipient* instead; the result feeds the same review slot
 * family and the same Defense last-screen recording, with
 * identical semantics (a screen runs → its result is recorded;
 * a failed screen records its failure, never a pass).
 *
 * Any network, envelope or parse failure degrades to
 * UNAVAILABLE — the UI shows "not screened", never a false SAFE.
 * Note, recorded honestly: as of 3 Dec 2026 the address_security
 * endpoint refuses keyless calls (envelope code 5006 "Param
 * error" / 4012 signature-verification on the signed route,
 * verified live three ways while token_security still answers
 * keyless). Those responses land in the unusable-result path
 * below and classify PERMANENT — the screen runs, fails, and is
 * recorded as failed. The [evaluate] mapping follows GoPlus's
 * published address-security field list and is fixture-tested,
 * so the day the keyless tier answers again the verdicts are
 * already correct.
 */
object AddressScreen {
    suspend fun screen(chainId: Long, address: String): ScreenResult {
        // DEEP-FIX (DL-180): the address goes into the request
        // URL — validate it locally first instead of
        // interpolating whatever arrived.
        if (!AddressValidation.isValidEvmAddress(address)) {
            return ScreenResult(
                ScreenLevel.UNAVAILABLE, listOf("invalid address"),
                FailureTaxonomy.classifyUnusableResult(),
            )
        }
        val url = "https://api.gopluslabs.io/api/v1/address_security/$chainId" +
            "?addresses=${address.lowercase()}"
        return when (
            val fetch = GoPlusScreen.fetchEntry(url, address.lowercase(), "address not indexed by screen")
        ) {
            is GoPlusScreen.Fetch.Entry -> evaluate(fetch.entry)
            is GoPlusScreen.Fetch.Unavailable -> fetch.result
        }
    }

    /**
     * Pure verdict mapping over GoPlus's published
     * address-security fields ("1" = flagged). DANGER is the
     * unambiguous crime/sanction set; CAUTION is the
     * association/risk set. Absent fields are unflagged — the
     * API omits nothing it knows, and a field we don't
     * recognise never invents a verdict either way.
     */
    internal fun evaluate(entry: kotlinx.serialization.json.JsonObject): ScreenResult {
        fun flag(name: String): String? = entry[name]?.jsonPrimitive?.content
        fun on(name: String) = flag(name) == "1"
        val flags = mutableListOf<String>()
        var level = ScreenLevel.SAFE
        fun danger(name: String, label: String) {
            if (on(name)) {
                flags.add(label)
                level = ScreenLevel.DANGER
            }
        }
        fun caution(name: String, label: String) {
            if (on(name)) {
                flags.add(label)
                level = maxScreenLevel(level, ScreenLevel.CAUTION)
            }
        }
        danger("sanctioned", "sanctioned address")
        danger("phishing_activities", "phishing activity")
        danger("stealing_attack", "stealing attack")
        danger("blackmail_activities", "blackmail activity")
        danger("cybercrime", "cybercrime")
        danger("financial_crime", "financial crime")
        danger("honeypot_related_address", "honeypot-related address")
        caution("money_laundering", "money laundering")
        caution("darkweb_transactions", "dark-web transactions")
        caution("mixer_user", "mixer user")
        caution("fake_kyc", "fake KYC")
        caution("blacklist_doubt", "blacklist doubt")
        caution("gas_abusing", "gas abusing")
        caution("malicious_mining_activities", "malicious mining")
        caution("reinit", "reinit attack")
        caution("fake_standard_interface", "fake standard interface")
        val maliciousContracts = flag("number_of_malicious_contracts_created")?.toIntOrNull() ?: 0
        if (maliciousContracts > 0) {
            flags.add("created malicious contracts")
            level = maxScreenLevel(level, ScreenLevel.CAUTION)
        }
        return ScreenResult(level, flags)
    }

}
