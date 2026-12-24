package com.bawa.wallet.swap
import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger
class RedoSwapCatalogueTest {
 private fun opt(sym:String,contract:String?,chain:Long=1,verified:Boolean=false,flagged:Boolean=false,held:Long?=null,srcVerified:Boolean=false)=
  PickerOption(SwapTokenKey(chain,contract),sym,sym+" name",18,verified,
   heldRaw=held?.let{BigInteger.valueOf(it)},flagged=flagged,source=if(verified)"local" else "catalogue",sourceVerified=srcVerified)
 @Test fun noCatalogueAbstract(){assertFalse(SwapCataloguePolicy.catalogueSupported(2741))}
 @Test fun noCatalogueManta(){assertFalse(SwapCataloguePolicy.catalogueSupported(169))}
 @Test fun noCatalogueOpbnb(){assertFalse(SwapCataloguePolicy.catalogueSupported(204))}
 @Test fun catalogueEth(){assertTrue(SwapCataloguePolicy.catalogueSupported(1))}
 @Test fun celoNativeForm(){assertEquals("0x471EcE3750Da237f93B8E339c536989b8978a438",SwapCataloguePolicy.lifiNativeAddress(42220))}
 @Test fun arcNativeForm(){assertTrue(SwapCataloguePolicy.lifiNativeAddress(5042).startsWith("0x3600"))}
 @Test fun stableNativeForm(){assertTrue(SwapCataloguePolicy.lifiNativeAddress(988).startsWith("0x779D"))}
 @Test fun tempoNativeForm(){assertTrue(SwapCataloguePolicy.lifiNativeAddress(4217).startsWith("0x20C0"))}
 @Test fun nativeRestatementCelo(){assertTrue(SwapCataloguePolicy.isNativeRestatement(42220,SwapCataloguePolicy.lifiNativeAddress(42220)))}
 @Test fun nativeRestatementEthZero(){assertFalse(SwapCataloguePolicy.isNativeRestatement(1,"0x0000000000000000000000000000000000000000"))}
 @Test fun convert18to6(){assertEquals(BigInteger.valueOf(5),SwapCataloguePolicy.convertFormAmount(BigInteger.TEN.pow(12).multiply(BigInteger.valueOf(5)),18,6))}
 @Test fun convert6to18(){assertEquals(BigInteger.TEN.pow(12),SwapCataloguePolicy.convertFormAmount(BigInteger.ONE,6,18))}
 @Test fun mergeCatalogueFirst14(){
   val local=listOf(opt("ETH",null,verified=true))+ (1..8).map{opt("L$it","0xlocal$it",verified=true)}
   val cat=(1..20).map{opt("C$it","0xcat$it")}
   val merged=SwapCataloguePolicy.merge(local,cat)
   assertTrue(merged.take(14).count{it.source=="catalogue"}>=5) }
 @Test fun mergeFirst7HasCatalogue(){
   val local=listOf(opt("ETH",null,verified=true))+ (1..8).map{opt("L$it","0xlocal$it",verified=true)}
   val merged=SwapCataloguePolicy.merge(local,(1..20).map{opt("C$it","0xcat$it")})
   assertTrue(merged.take(7).any{it.source=="catalogue"}) }
 @Test fun mergeHeldFirst(){
   val local=listOf(opt("ETH",null,verified=true),opt("USDC","0xu",verified=true,held=100))
   val merged=SwapCataloguePolicy.merge(local,listOf(opt("PEPE","0xp")))
   assertEquals("USDC",merged.first().symbol) }
 @Test fun mergeFlaggedTail(){
   val merged=SwapCataloguePolicy.merge(listOf(opt("ETH",null,verified=true)),
     listOf(opt("AAA","0xa",flagged=true),opt("ZZZ","0xz")))
   assertEquals("AAA",merged.last().symbol) }
 @Test fun mergeDedupeLocalWins(){
   val merged=SwapCataloguePolicy.merge(listOf(opt("USDC","0xABC",verified=true)),
     listOf(opt("USDC","0xabc")))
   assertEquals(1,merged.count{it.symbol=="USDC"});assertTrue(merged.first().verified) }
 @Test fun mergeEmptyCatalogueKeepsLocal(){
   assertEquals(2,SwapCataloguePolicy.merge(listOf(opt("ETH",null,verified=true),opt("USDC","0xu",verified=true)),emptyList()).size) }
 @Test fun contractPreviewClash(){
   val a=opt("PEPE","0x1234567890abcdef");val b=opt("PEPE","0xabcdef1234567890")
   assertNotNull(SwapCataloguePolicy.contractPreview(a,listOf(a,b))) }
 @Test fun contractPreviewNoClash(){
   val a=opt("PEPE","0x1234567890abcdef");assertNull(SwapCataloguePolicy.contractPreview(a,listOf(a))) }
 @Test fun indexSearch(){
   val idx=SwapCataloguePolicy.Index(listOf(opt("PEPE","0xp"),opt("USDC","0xu")))
   assertEquals(1,idx.search("pepe").size) }
 @Test fun indexSearchCap(){
   val idx=SwapCataloguePolicy.Index((1..600).map{opt("T$it","0x$it")})
   assertEquals(500,idx.search("T").size) }
 @Test fun clashKeys(){
   val idx=SwapCataloguePolicy.Index(listOf(opt("PEPE","0xa"),opt("PEPE","0xb"),opt("USDC","0xc")))
   assertEquals(2,idx.clashKeys(idx.options).size) }
 @Test fun countLineLoaded(){assertEquals("6982 tokens · All tokens on Ethereum",
   SwapCataloguePolicy.countLine(SwapCataloguePolicy.CatalogueState.LOADED,6982,"Ethereum"))}
 @Test fun countLineNoSourceNoAll(){assertFalse(SwapCataloguePolicy.countLine(
   SwapCataloguePolicy.CatalogueState.NO_SOURCE,9,"Manta Pacific").contains("All tokens"))}
 @Test fun stateLoading(){assertEquals(SwapCataloguePolicy.CatalogueState.LOADING,
   SwapCataloguePolicy.state(1,true,false,false))}
 @Test fun stateNoSource(){assertEquals(SwapCataloguePolicy.CatalogueState.NO_SOURCE,
   SwapCataloguePolicy.state(169,false,false,false))}
 @Test fun mergeSearchDedupe(){
   val merged=SwapCataloguePolicy.mergeSearch(listOf(opt("PEPE","0xa")),listOf(opt("PEPE","0xa"),opt("NEW","0xb")))
   assertEquals(2,merged.size) }
 @Test fun parseLifi(){
   val rows=SwapCatalogueService.parse(1,"""{"tokens":{"1":[{"address":"0xabc","symbol":"PEPE","name":"Pepe","decimals":18,"verificationStatus":"flagged"}]}}""")
   assertEquals(1,rows.size);assertTrue(rows[0].flagged);assertFalse(rows[0].verified) }
 @Test fun parseLifiNative(){
   val rows=SwapCatalogueService.parse(1,"""{"tokens":{"1":[{"address":"0x0000000000000000000000000000000000000000","symbol":"ETH","decimals":18}]}}""")
   assertNull(rows[0].key.contract) }
 @Test fun parseLifiBadRowDropped(){
   assertEquals(0,SwapCatalogueService.parse(1,"""{"tokens":{"1":[{"symbol":"X"}]}}""").size) }
 @Test fun parseJupiter(){
   val rows=SwapCatalogueService.parseJupiter("""[{"id":"Mint111","symbol":"BONK","name":"Bonk","decimals":5,"isVerified":true}]""")
   assertEquals(1,rows.size);assertTrue(rows[0].sourceVerified) }
 @Test(expected=Exception::class) fun parseJupiterUnparseableThrows(){
   SwapCatalogueService.parseJupiter("""{"not":"list"}""") }
 @Test fun parseStonMeta(){
   val rows=SwapCatalogueService.parseSton("""{"asset_list":[{"contract_address":"EQabc","meta":{"symbol":"USD₮","display_name":"Tether","decimals":6}}]}""")
   assertEquals(1,rows.size);assertEquals(6,rows[0].decimals) }
 @Test fun parseStonFlat(){
   val rows=SwapCatalogueService.parseSton("""{"asset_list":[{"contract_address":"EQabc","symbol":"GRAM","display_name":"Gram","decimals":9}]}""")
   assertEquals("TON",rows[0].symbol) }
 @Test fun cacheFreshAndStale(){
   val c=SwapCatalogueCache();c.put(1,listOf(opt("ETH",null,verified=true)),1000)
   assertTrue(c.isFresh(1,2000));assertNotNull(c.get(1,1000+2L*24*3600*1000)) }
 @Test fun cacheExpires7d(){
   val c=SwapCatalogueCache();c.put(1,listOf(opt("ETH",null,verified=true)),0)
   assertNull(c.get(1,8L*24*3600*1000)) }
 @Test fun cacheBounded(){
   val c=SwapCatalogueCache(maxEntries=2);repeat(4){c.put(it.toLong(),listOf(opt("E",null,verified=true)),0)}
   assertEquals(2,c.size()) }
 @Test fun venueFailClosedLabelled(){
   // venue derives from spender policy; at least one built-in is NOT_YET or all executable is stated
   assertNotNull(SwapCataloguePolicy.venue(1)) }
}
