package com.bawa.wallet.ui

import com.bawa.wallet.ui.screens.EmptyScene
import com.bawa.wallet.ui.theme.SceneTint

/**
 * VR-6 (visual redesign spec section 3.7): which palette
 * slot each empty-state scene's ground disc takes. The
 * assignment is a strict three-slot cycle over the
 * EmptyScene declaration order (indigo, violet, teal,
 * repeating) — the SettingsHubPolicy.tintFor idiom — so
 * adjacent scenes in the enum never share a tint and the
 * mapping is a rule, not five hand-picked choices. The
 * palette itself is fixed by the spec (indigo, violet and
 * the success teal, all existing token hues at tint
 * alpha); this policy only assigns. Pure and JVM-pinned
 * by SceneTintTest.
 */
object SceneTintPolicy {

    private val CYCLE = listOf(SceneTint.INDIGO, SceneTint.VIOLET, SceneTint.TEAL)

    fun tintFor(scene: EmptyScene): SceneTint = CYCLE[scene.ordinal % CYCLE.size]
}
