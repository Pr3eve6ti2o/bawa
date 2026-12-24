package com.bawa.wallet.ui
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.HouseQuickAction
import com.bawa.wallet.ui.screens.SwapTokenPickerContent
import com.bawa.wallet.ui.screens.LearnScreen
import com.bawa.wallet.ui.screens.SwapBuySheetContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.SizeTokens
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger
/** REDO capture harness: real PNG via captureToImage (FLAG_SECURE black is not evidence). */
class RedoCaptureTest {
 @get:Rule val rule=createComposeRule()
 private fun save(name:String){
  val roots=rule.onAllNodes(isRoot())
  val n=roots.fetchSemanticsNodes().size
  // Sheet lives in its own window root; save every root, keep largest non-blank.
  var best:Bitmap?=null; var bestScore=-1
  for(i in 0 until n){ val b=roots[i].captureToImage().asAndroidBitmap()
   var score=0; val px=IntArray(b.width*b.height); b.getPixels(px,0,b.width,0,0,b.width,b.height)
   for(c in px) if(c!=-1 && c!=0) score++
   if(score>bestScore){bestScore=score;best=b} }
  val bmp=best!!
  val dir=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
    .targetContext.getExternalFilesDir(null)
  FileOutputStream(File(dir,name)).use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)} }
 @Test fun captureHomeActions(){
  rule.setContent{ BawaWalletTheme{ Surface(Modifier.size(411.dp,914.dp)){
   Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
    Text("≥$3.50",style=MaterialTheme.typography.headlineLarge)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
     HouseQuickAction(AppIcons.AddOutline,"Deposit",{},true,Modifier.weight(1f),"home-action-receive",discSize=SizeTokens.ActionPillHeight,widePill=true,homePressed=true)
     HouseQuickAction(AppIcons.SendOutline,"Send",{},true,Modifier.weight(1f),"home-action-send",discSize=SizeTokens.ActionPillHeight,widePill=true,homePressed=true)
     HouseQuickAction(AppIcons.SwapOutline,"Swap",{},true,Modifier.weight(1f),"home-action-swap",discSize=SizeTokens.ActionPillHeight,widePill=true,homePressed=true)
     HouseQuickAction(AppIcons.MoreHorizOutline,"More",{},true,Modifier.weight(1f),"home-action-more",discSize=SizeTokens.ActionPillHeight,widePill=true,homePressed=true)
    }
    Text(NftTileText.fitted("Very Long Collection Name That Keeps Going And Going #8962"),
      style=MaterialTheme.typography.titleSmall,maxLines=3)
   } } } }
  rule.onNodeWithText("Deposit").assertIsDisplayed(); save("redo-home.png") }
 @Test fun capturePickerCatalogue(){
  val opts=listOf(
   PickerOption(SwapTokenKey(1,null),"ETH","Ether",18,true,heldRaw=BigInteger.ZERO),
   PickerOption(SwapTokenKey(1,"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"),"USDC","USD Coin",6,true),
   PickerOption(SwapTokenKey(1,"0x1f9840a85d5aF5bf1D1762F925BDADdC4201F984"),"UNI","Uniswap",18,false,source="catalogue",sourceVerified=true),
   PickerOption(SwapTokenKey(1,"0x6982508145454Ce325dDbE47a25d4ec3d2311933"),"PEPE","Pepe",18,false,source="catalogue"),
   PickerOption(SwapTokenKey(1,"0x1111111111111111111111111111111111111111"),"PEPE","Pepe copy",18,false,source="catalogue",flagged=true),
  )
  rule.setContent{ BawaWalletTheme{ Surface(Modifier.size(411.dp,914.dp)){
   SwapTokenPickerContent(options=opts,addressChain=Chain.ETHEREUM,allowAddressEntry=true,
    scopeChainId=1L,onPick={},onPickAddress={_,_->}) } } }
  rule.onNodeWithTag("swap-picker-count").assertIsDisplayed(); save("redo-picker.png") }
 @Test fun captureNews(){
  rule.setContent{ BawaWalletTheme{ Surface(Modifier.size(411.dp,914.dp)){
   LearnScreen(focusSearch=false,onBack={},onOpenArticle={_,_->},onOpenBundled={}) } } }
  rule.waitForIdle(); Thread.sleep(4000); rule.waitForIdle()
  save("redo-news.png") }
 @Test fun captureBuy(){
  rule.setContent{ BawaWalletTheme{ Surface(Modifier.size(411.dp,914.dp)){
   SwapBuySheetContent(symbol="ETH",watching=false,showSwapHeld=true,onReceive={},onSwapHeld={}) } } }
  rule.onNodeWithTag("swap-buy-receive").assertIsDisplayed(); save("redo-buy.png") }
}
