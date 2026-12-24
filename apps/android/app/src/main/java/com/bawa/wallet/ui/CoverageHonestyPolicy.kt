package com.bawa.wallet.ui
/** REDO C7 three-state honesty (A6 §8/A16 §4/A18 X12). Silence only when
 * complete; loading = skeleton/quiet Updating; incomplete settled =
 * ≥ figure + neutral line + Details naming chains. No badge word. */
object CoverageHonestyPolicy {
    enum class State { LOADING, COMPLETE, INCOMPLETE, FAILED_EMPTY }
    fun state(loading:Boolean, complete:Boolean, hasData:Boolean):State=when{
        complete->State.COMPLETE; loading&&!hasData->State.LOADING
        !hasData->State.FAILED_EMPTY; else->State.INCOMPLETE }
    // Spec 23 Dec: no ≥ on price numbers; quiet line + Details carry it.
    fun figurePrefix(state:State):String=""
    fun quietLine(state:State):String?=when(state){
        State.LOADING->"Updating…"; State.COMPLETE->null
        State.INCOMPLETE->"Some networks couldn't load"
        State.FAILED_EMPTY->"Couldn't load" }
    fun isAmbientNarration(text:String):Boolean{
        val t=text.lowercase()
        return listOf("still checking","can't check","networks checked so far",
            "couldn't load ","checking delegations","loading validators").any{t.contains(it)} }
    fun spokenTotal(figure:String,state:State):String=
        if(state==State.INCOMPLETE)"$figure or more, total incomplete" else figure
}
