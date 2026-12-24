package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV B4 connect/people pins (DApps §21,
 * Accounts §26, Contacts
 * §27, Search §28, Add token §29, Scan §12): identity /
 * consequence / grouped-rows composition mechanisms so
 * the card-soup layout cannot relapse. Signing warnings,
 * gates, acks, tags and handlers are unchanged;
 * presentation only (plus the recorded two-step contact
 * delete and Reject-above-swipe order).
 */
class Makeover4B4Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun dappsSearchScanAndGroupedRows() {
        val discover = read("ui/screens/Discover.kt")
        assertTrue(discover.contains("\"discover-scan\""))
        assertTrue(discover.contains("\"discover-search\""))
        assertTrue(discover.contains("HouseGroupCard {"))
        // Catalogue + phishing gate intact.
        assertTrue(discover.contains("DiscoverCatalog.filter"))
        assertTrue(discover.contains("PhishingDomains"))
    }

    @Test fun accountsAvatarColourAndFigures() {
        val accounts = read("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("private fun AccountAvatar"))
        assertTrue(accounts.contains("ManageWalletPolicy.formatTotal("))
        assertTrue(accounts.contains("ManageWalletPolicy.formatRowBalance("))
        assertTrue(accounts.contains("\"account-worth-")) // RETEST10H Manage wallet
        assertTrue(accounts.contains("\"accounts-add-watch\""))
        assertTrue(accounts.contains("WatchBadge(strong = true)")) // Wave18 opt-in
    }

    @Test fun contactsGroupedAndDeleteConfirm() {
        val contacts = read("ui/screens/Contacts.kt")
        assertTrue(contacts.contains("HouseGroupCard {"))
        assertTrue(contacts.contains("EmptyScene.CONTACTS"))
        // Two-step delete, same tag/handler.
        assertTrue(contacts.contains("confirmDelete"))
        assertTrue(contacts.contains("\"contact-delete\""))
        assertTrue(contacts.contains("\"contact-send-\$index\""))
    }

    @Test fun searchAddTokenScanStates() {
        val search = read("ui/screens/GlobalSearch.kt")
        assertTrue(search.contains("HouseGroupCard {"))
        assertTrue(search.contains("\"global-search-no-results\""))
        assertTrue(search.contains("\"global-search-trending-failed\""))
        val add = read("ui/screens/AddToken.kt")
        // Fake-token warning verbatim, field first.
        // SA-01 batch10: keys wired, EN copy verbatim in I18nSliceTest.
        assertTrue(add.contains("R.string.addtoken_names_faked_mint"))
        assertTrue(add.contains("R.string.addtoken_names_faked_contract"))
        assertTrue(
            add.indexOf("\"addtoken-fetch\"") <
                add.indexOf("R.string.addtoken_names_faked_mint"),
        )
        assertTrue(add.contains("\"addtoken-screen-ack\""))
        val scan = read("ui/screens/Scan.kt")
        // SA-07: dead ScanPermissionContent wrapper deleted.
        assertFalse(scan.contains("ScanPermissionContent"))
        assertTrue(scan.contains("ScanRouting.classify"))
        assertTrue(scan.contains("\"scan-use-pasted\""))
    }
}
