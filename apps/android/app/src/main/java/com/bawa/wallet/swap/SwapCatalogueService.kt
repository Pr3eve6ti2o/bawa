package com.bawa.wallet.swap
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
/** REDO C3: LI.FI EVM catalogue + Jupiter SOL trending/search + STON TON
 * popular/exact. Disk cache filesDir/swap-catalogue 24h fresh, SWR to 7d,
 * <=8 files/12MB, atomic, corrupt=miss, no account data. Prefetch max2. */
object SwapCatalogueService {
    const val SOURCE="catalogue"; const val SOURCE_SOL="jupiter"; const val SOURCE_TON="ston"
    private val json=Json{ignoreUnknownKeys=true}
    private val http=com.bawa.wallet.net.HouseHttp.client(10,30)
    private val cache=SwapCatalogueCache()
    @Volatile private var dir: File?=null
    // BH-S12: last disk-cache write failure, class name
    // only (no path/message) — diagnosable, not silent.
    @Volatile var lastCacheWriteError: String?=null
        private set
    private val gate=kotlinx.coroutines.sync.Semaphore(2)
    fun init(filesDir: File){ dir=File(filesDir,"swap-catalogue") }
    private fun fileFor(chainId:Long)=dir?.let{File(it,"chain-$chainId.json")}
    private fun readDisk(chainId:Long): Pair<Long,String>? { return try{
        val f=fileFor(chainId)?:return null; if(!f.exists()||f.length()>3_500_000) return null
        val meta=File(f.parentFile,"chain-$chainId.meta"); val at=meta.readText().trim().toLongOrNull()?:return null
        if(System.currentTimeMillis()-at>7L*24*3600*1000) return null
        at to f.readText() }catch(e:Exception){null} }
    private fun writeDisk(chainId:Long,text:String){ try{ val d=dir?:return; d.mkdirs()
        val f=fileFor(chainId)?:return; val tmp=File(d,"chain-$chainId.tmp")
        tmp.writeText(text); if(!tmp.renameTo(f)){f.writeText(text);tmp.delete()}
        File(d,"chain-$chainId.meta").writeText(System.currentTimeMillis().toString())
        val files=d.listFiles()?.filter{it.name.endsWith(".json")}?.sortedBy{it.lastModified()}?:emptyList()
        var total=files.sumOf{it.length()}; var i=0
        while((files.size-i>8||total>12_000_000)&&i<files.size){total-=files[i].length();files[i].delete();i++}
    }catch(e:Exception){ lastCacheWriteError=e.javaClass.simpleName } }
    suspend fun catalogue(chainId:Long): List<PickerOption>? {
        if(!SwapCataloguePolicy.catalogueSupported(chainId)) return null
        val now=System.currentTimeMillis()
        cache.get(chainId,now)?.let{ if(cache.isFresh(chainId,now)) return it
            // SWR: serve stale, refresh in background
            CoroutineScope(Dispatchers.IO).launch{ runCatching{fetchAndStore(chainId)} }; return it }
        readDisk(chainId)?.let{(at,text)-> val parsed=runCatching{parse(chainId,text)}.getOrNull()
            if(!parsed.isNullOrEmpty()){cache.put(chainId,parsed,at)
                if(now-at>24L*3600*1000) CoroutineScope(Dispatchers.IO).launch{runCatching{fetchAndStore(chainId)}}
                return parsed} }
        return runCatching{fetchAndStore(chainId)}.getOrNull()
    }
    private suspend fun fetchAndStore(chainId:Long):List<PickerOption>{
        gate.acquire(); try{
        val text=withContext(Dispatchers.IO){
            val url="https://li.quest/v1/tokens".toHttpUrl().newBuilder().addQueryParameter("chains",chainId.toString()).build()
            http.newCall(Request.Builder().url(url).get().build()).execute().use{r->
                val body=com.bawa.wallet.net.HouseHttp.cappedBodyText(r.body,4_000_000)
                    ?:throw IllegalStateException("empty")
                if(!r.isSuccessful) throw IllegalStateException("http"); body } }
        val parsed=parse(chainId,text); if(parsed.isEmpty()) throw IllegalStateException("empty parse")
        writeDisk(chainId,text); cache.put(chainId,parsed,System.currentTimeMillis()); return parsed
        } finally { gate.release() } }
    /** Prefetch Swap-entry only, max 2 chains, cancellable by caller scope. */
    fun prefetch(scope:CoroutineScope, chainIds:List<Long>){
        chainIds.distinct().take(2).forEach{id-> scope.launch(Dispatchers.IO){ runCatching{catalogue(id)} } } }
    fun parse(chainId:Long,text:String):List<PickerOption>{
        val root=json.parseToJsonElement(text).jsonObject
        val tokens=root["tokens"]?.jsonObject?.get(chainId.toString())?.jsonArray?:return emptyList()
        val out=ArrayList<PickerOption>(tokens.size)
        for(el in tokens){ val obj=runCatching{el.jsonObject}.getOrNull()?:continue
            fun str(k:String)=obj[k]?.jsonPrimitive?.contentOrNull?.takeIf{it.isNotBlank()}
            val address=str("address")?:continue; val symbol=str("symbol")?:continue
            val decimals=str("decimals")?.toIntOrNull()?:continue; if(decimals !in 0..36)continue
            val isNative=address.equals("0x0000000000000000000000000000000000000000",true)
            val status=str("verificationStatus")?.lowercase()
            // BH-102/701: a catalogue row that IS a bundled
            // registry token is wallet-verified by identity,
            // whatever the payload claims — canonical
            // PEPE/SHIB must not wear "Unverified" or hit the
            // interstitial. Payload status stays in
            // sourceVerified/flagged only.
            val registry = if(isNative) null else
                com.bawa.wallet.tokens.TokenRegistry.find(chainId,address)
            out+=PickerOption(SwapTokenKey(chainId,if(isNative)null else address),
                registry?.symbol ?: symbol,
                registry?.name ?: str("name") ?: symbol,
                registry?.decimals ?: decimals,
                verified=isNative || registry != null,source=SOURCE,
                flagged=status=="flagged",sourceVerified=status=="verified") }
        return out }
    // SOL Jupiter Tokens v2 (probe: trending 50, search 20, 429 real)
    suspend fun solanaTrending():List<PickerOption>?=runCatching{
        parseJupiter(getText("https://api.jup.ag/tokens/v2/toptrending/24h"))}.getOrNull()
    suspend fun solanaSearch(q:String):List<PickerOption>?=runCatching{
        parseJupiter(getText("https://api.jup.ag/tokens/v2/search?query="+
            java.net.URLEncoder.encode(q,"UTF-8")))}.getOrNull()
    fun parseJupiter(text:String):List<PickerOption>{
        val arr=json.parseToJsonElement(text).jsonArray // unparseable 200 = failure, throws
        return arr.mapNotNull{el->val o=runCatching{el.jsonObject}.getOrNull()?:return@mapNotNull null
            fun s(k:String)=o[k]?.jsonPrimitive?.contentOrNull?.takeIf{it.isNotBlank()}
            val mint=s("id")?:return@mapNotNull null; val sym=s("symbol")?:return@mapNotNull null
            val dec=s("decimals")?.toIntOrNull()?:return@mapNotNull null; if(dec !in 0..36)return@mapNotNull null
            PickerOption(SwapTokenKey(-2L,mint),sym,s("name")?:sym,dec,verified=false,
                source=SOURCE_SOL,sourceVerified=s("isVerified")=="true") } }
    // TON STON popular rest + exact lookup; free-text search absent upstream (probe)
    suspend fun tonPopular():List<PickerOption>?=runCatching{
        val body="""{"condition":"asset:popular","limit":50}"""
        parseSton(postText("https://api.ston.fi/v1/assets/query",body))}.getOrNull()
    fun parseSton(text:String):List<PickerOption>{
        val root=json.parseToJsonElement(text).jsonObject
        val arr=root["asset_list"]?.jsonArray?:root["assets"]?.jsonArray?:return emptyList()
        return arr.mapNotNull{el->val o=runCatching{el.jsonObject}.getOrNull()?:return@mapNotNull null
            val meta=o["meta"]?.jsonObject
            fun s(k:String)=(meta?.get(k)?:o[k])?.jsonPrimitive?.contentOrNull?.takeIf{it.isNotBlank()}
            val addr=o["contract_address"]?.jsonPrimitive?.contentOrNull?:s("contract_address")?:return@mapNotNull null
            val sym=s("symbol")?:return@mapNotNull null
            val dec=s("decimals")?.toIntOrNull()?:return@mapNotNull null
            val tags=o["tags"]?.jsonArray?.mapNotNull{it.jsonPrimitive.contentOrNull}?:emptyList()
            PickerOption(SwapTokenKey(-3L,addr),if(sym=="GRAM")"TON" else sym,
                s("display_name")?:sym,dec,verified=false,source=SOURCE_TON,
                flagged=tags.any{it.contains("fake",true)||it.contains("suspicious",true)||it.contains("honeypot",true)}) } }
    private suspend fun getText(url:String):String=withContext(Dispatchers.IO){
        http.newCall(Request.Builder().url(url).get().build()).execute().use{r->
            val b=com.bawa.wallet.net.HouseHttp.cappedBodyText(r.body,2_000_000)?:throw IllegalStateException("empty")
            if(!r.isSuccessful)throw IllegalStateException("http");b}}
    private suspend fun postText(url:String,body:String):String=withContext(Dispatchers.IO){
        val req=Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType())).build()
        http.newCall(req).execute().use{r->
            val b=com.bawa.wallet.net.HouseHttp.cappedBodyText(r.body,2_000_000)?:throw IllegalStateException("empty")
            if(!r.isSuccessful)throw IllegalStateException("http");b}}
}
