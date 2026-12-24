package com.bawa.wallet.ui
import org.junit.Assert.*
import org.junit.Test
import java.io.File
class RedoCoverageNftTest {
 private fun read(rel:String):String{val a=File("src/main");val b=File("app/src/main");val r=if(a.exists())a else b;return File(r,"java/com/bawa/wallet/$rel").readText()}
 @Test fun completeSilent(){assertNull(CoverageHonestyPolicy.quietLine(CoverageHonestyPolicy.State.COMPLETE))}
 @Test fun loadingQuiet(){assertEquals("Updating…",CoverageHonestyPolicy.quietLine(CoverageHonestyPolicy.State.LOADING))}
 @Test fun incompleteLine(){assertTrue(CoverageHonestyPolicy.quietLine(CoverageHonestyPolicy.State.INCOMPLETE)!!.contains("couldn't load"))}
 @Test fun gePrefix(){assertEquals("",CoverageHonestyPolicy.figurePrefix(CoverageHonestyPolicy.State.INCOMPLETE))} // spec 23 Dec
 @Test fun noPrefixComplete(){assertEquals("",CoverageHonestyPolicy.figurePrefix(CoverageHonestyPolicy.State.COMPLETE))}
 @Test fun spokenIncomplete(){assertTrue(CoverageHonestyPolicy.spokenTotal("$3",CoverageHonestyPolicy.State.INCOMPLETE).contains("incomplete"))}
 @Test fun ambientStillChecking(){assertTrue(CoverageHonestyPolicy.isAmbientNarration("Still checking 1 network"))}
 @Test fun ambientCantCheck(){assertTrue(CoverageHonestyPolicy.isAmbientNarration("Can't check Base"))}
 @Test fun subjectNotAmbient(){assertFalse(CoverageHonestyPolicy.isAmbientNarration("Checking Ethereum…"))}
 @Test fun stateComplete(){assertEquals(CoverageHonestyPolicy.State.COMPLETE,CoverageHonestyPolicy.state(true,true,true))}
 @Test fun stateLoading(){assertEquals(CoverageHonestyPolicy.State.LOADING,CoverageHonestyPolicy.state(true,false,false))}
 @Test fun stateIncomplete(){assertEquals(CoverageHonestyPolicy.State.INCOMPLETE,CoverageHonestyPolicy.state(false,false,true))}
 @Test fun chipToneWarning(){assertTrue(read("ui/screens/HouseKit.kt").contains("enum class ChipTone { NEUTRAL, OK, WARNING, FAILED }"))}
 @Test fun noChipTonePartial(){assertFalse(read("ui/screens/HouseKit.kt").contains("ChipTone.PARTIAL"))}
 @Test fun costBasisLabelOnly(){assertFalse(read("ui/CostBasisWording.kt").contains("Cost basis ·"))}
 @Test fun positionsChipWhatsIncluded(){assertTrue(read("positions/PositionsPolicy.kt").contains("CoverageChip.PARTIAL -> \"What's included · some unpriced\""))}
 @Test fun nftIdTail(){assertEquals("#8962",NftTileText.idTail("Bored Ape Yacht Club #8962"))}
 @Test fun nftHead(){assertEquals("Bored Ape Yacht Club",NftTileText.head("Bored Ape Yacht Club #8962"))}
 @Test fun nftFittedKeepsTail(){val f=NftTileText.fitted("A".repeat(80)+" #12345",60);assertTrue(f.endsWith("#12345"));assertTrue(f.length<=62)}
 @Test fun nftFittedShort(){assertEquals("Okay Bear #239",NftTileText.fitted("Okay Bear #239"))}
 @Test fun nftFittedNoTail(){assertTrue(NftTileText.fitted("B".repeat(100),60).length<=60)}
 @Test fun nftCollectionDedupe(){assertNull(NftTileText.collectionLine("Bored Ape #1","Bored Ape"))}
 @Test fun nftCollectionShown(){assertEquals("Apes",NftTileText.collectionLine("Token #1","Apes"))}
 @Test fun nftCollectionBlank(){assertNull(NftTileText.collectionLine("Token #1"," "))}
 @Test fun nftColumns411(){assertEquals(2,NftTileText.columnsForWidth(411))}
 @Test fun nftColumns600(){assertEquals(3,NftTileText.columnsForWidth(600))}
 @Test fun nftColumns800(){assertEquals(4,NftTileText.columnsForWidth(800))}
 @Test fun nftMinTile160(){assertEquals(160,NftTileText.minTileDp())}
 @Test fun nftTileTitleSmall(){assertTrue(read("ui/screens/Collectibles.kt").contains("REDO C6 fitted"))}
 @Test fun nftTile3Lines(){assertTrue(read("ui/screens/NftMarketplace.kt").contains("maxLines = 3"))}
 @Test fun recipientInvalidShape(){assertTrue(RecipientShapePolicy.isClearlyInvalid("invalid!!address",true))}
 @Test fun recipientValid(){assertFalse(RecipientShapePolicy.isClearlyInvalid("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"))}
 @Test fun newsPaginationDeleted(){assertFalse(read("ui/MiniFeaturesPolicy.kt").contains("NEWS_READER_PAGE"))}
 @Test fun newsLazy(){assertTrue(read("ui/screens/LearnLiveUi.kt").contains("testTag(\"news-list\")"))}
 @Test fun newsReaderNoComposed(){assertFalse(read("ui/screens/LearnLiveUi.kt").contains("newsReaderShouldGrow"))}
}
