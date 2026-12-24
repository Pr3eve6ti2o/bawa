package com.bawa.wallet

import com.bawa.wallet.nft.NftCollection
import com.bawa.wallet.nft.NftHideRules
import com.bawa.wallet.nft.NftItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEEPENING D5: NFT claim-bait spam segregation. */
class DeepenD5Test {
    private fun item(
        name: String? = "Seal #7",
        description: String? = "A seal.",
        collectionName: String? = "Seals",
    ) = NftItem(
        chainId = 1,
        contract = "0xAAAA000000000000000000000000000000000001",
        tokenId = "7",
        name = name,
        imageUrl = "https://example.com/7.png",
        collectionName = collectionName,
        collectionSymbol = "SEAL",
        tokenType = "ERC-721",
        description = description,
        attributes = emptyList(),
    )

    private fun collection(item: NftItem, name: String? = "Seals") =
        NftCollection(
            contract = item.contract,
            name = name,
            symbol = "SEAL",
            tokenType = "ERC-721",
            items = listOf(item),
            chainId = 1,
        )

    @Test fun claimBaitDomainInNameSegregated() {
        val spam = item(
            name = "ethrew.com reward",
            description = "Claim your ETH reward now",
            collectionName = "ethrew.com",
        )
        assertTrue(
            NftHideRules.isSuspectedSpam(
                collection(spam, name = "ethrew.com"), spam,
            ),
        )
    }

    @Test fun spacedDomainNameSegregated() {
        val spam = item(name = "ethrew . com", description = null)
        assertTrue(
            NftHideRules.isSuspectedSpam(
                collection(spam, name = "ethrew . com"), spam,
            ),
        )
    }

    @Test fun domainOnlyInDescriptionStaysVisible() {
        val legit = item(
            description = "Official site seals.example.com — claim nothing",
        )
        assertFalse(
            NftHideRules.isSuspectedSpam(collection(legit), legit),
        )
    }

    @Test fun baitWordingWithoutDomainStaysVisible() {
        val legit = item(
            name = "Free Reward Seal",
            description = "A free airdrop commemorative",
        )
        assertFalse(
            NftHideRules.isSuspectedSpam(collection(legit), legit),
        )
    }

    @Test fun domainNameWithoutBaitStaysVisible() {
        val legit = item(name = "seals.io #7", description = "A seal.")
        assertFalse(
            NftHideRules.isSuspectedSpam(
                collection(legit, name = "seals.io"), legit,
            ),
        )
    }
}
