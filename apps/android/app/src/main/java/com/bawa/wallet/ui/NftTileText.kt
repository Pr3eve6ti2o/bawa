package com.bawa.wallet.ui
/** REDO C6 NFT tile text: id-tail never ellipsised, collection dedupe,
 * presentation-only shortening; detail/TalkBack always full. */
object NftTileText {
    fun idTail(name:String):String?{
        val m=Regex("#\\s*([A-Za-z0-9][A-Za-z0-9_-]{0,30})\\s*$").find(name.trim())?:return null
        return "#"+m.groupValues[1] }
    fun head(name:String):String{
        val tail=idTail(name)?:return name.trim()
        return name.trim().removeSuffix(tail).trim().trimEnd('#').trim() }
    /** Fit to char budget keeping #id whole, middle-ellipsis head. */
    fun fitted(name:String, budget:Int=60):String{
        val n=name.trim(); if(n.length<=budget)return n
        val tail=idTail(n)
        if(tail==null) return n.take((budget-1).coerceAtLeast(1))+"…"
        val keep=(budget-tail.length-2).coerceAtLeast(4)
        val h=head(n); val left=(keep*2/3).coerceAtLeast(2); val right=(keep-left).coerceAtLeast(1)
        return h.take(left)+"…"+h.takeLast(right)+" "+tail }
    fun collectionLine(name:String, collection:String?):String?{
        val c=collection?.trim()?.takeIf{it.isNotBlank()}?:return null
        if(name.contains(c,true))return null
        if(head(name).equals(c,true))return null
        return c }
    fun columnsForWidth(widthDp:Int):Int=when{
        widthDp<320->2; widthDp<480->2; widthDp<640->3; else->4 }
    fun minTileDp():Int=160
}
