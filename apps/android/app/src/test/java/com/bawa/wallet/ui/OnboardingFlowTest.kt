package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G31a (D12): onboarding progress + transition direction.
 * The create path counts four steps (intro, backup, quiz,
 * password); WELCOME and IMPORT never show progress, and the
 * password step shows it only when the create path produced it.
 * Direction is travel depth: deeper is forward, the quiz's
 * "Back to words" is back.
 */
class OnboardingFlowTest {

    @Test
    fun createPathProgressCountsFourSteps() {
        assertEquals(1 to 4, OnboardingFlow.progressFor(OnboardStage.BACKUP_INTRO, createPath = true))
        assertEquals(2 to 4, OnboardingFlow.progressFor(OnboardStage.BACKUP, createPath = true))
        assertEquals(3 to 4, OnboardingFlow.progressFor(OnboardStage.QUIZ, createPath = true))
        assertEquals(4 to 4, OnboardingFlow.progressFor(OnboardStage.PASSWORD, createPath = true))
    }

    @Test
    fun doorwayShowsNoProgressImportCountsTwo() {
        // R4 (gap #10): import counts its own two steps.
        assertNull(OnboardingFlow.progressFor(OnboardStage.WELCOME, createPath = true))
        assertNull(OnboardingFlow.progressFor(OnboardStage.WELCOME, createPath = false))
        assertEquals(1 to 2, OnboardingFlow.progressFor(OnboardStage.IMPORT, createPath = false))
    }

    @Test
    fun importPathPasswordIsStepTwoOfTwo() {
        assertEquals(2 to 2, OnboardingFlow.progressFor(OnboardStage.PASSWORD, createPath = false))
        assertNull(OnboardingFlow.progressFor(OnboardStage.BACKUP, createPath = false))
    }

    @Test
    fun readyStageShowsNoProgress() {
        // PR-1 (plan 1.1b): READY is the completion step
        // after vault creation — it is not a counted step on
        // either path, so the "Step N of 4" never becomes 5.
        assertNull(OnboardingFlow.progressFor(OnboardStage.READY, createPath = true))
        assertNull(OnboardingFlow.progressFor(OnboardStage.READY, createPath = false))
    }

    @Test
    fun readyStageIsNotInTheCountedCreatePath() {
        assertEquals(4, OnboardingFlow.CREATE_PATH.size)
        assertFalse(OnboardStage.READY in OnboardingFlow.CREATE_PATH)
    }

    @Test
    fun readyTravelsForwardFromPassword() {
        // The completion step is past the password step in
        // travel: PASSWORD → READY is forward, never back.
        assertTrue(OnboardingFlow.depth(OnboardStage.READY) > OnboardingFlow.depth(OnboardStage.PASSWORD))
        assertTrue(OnboardingFlow.isForward(OnboardStage.PASSWORD, OnboardStage.READY))
        assertFalse(OnboardingFlow.isForward(OnboardStage.READY, OnboardStage.PASSWORD))
    }

    @Test
    fun watchStageShowsNoProgress() {
        // GP-C (§3.2): WATCH is a doorway side path like
        // IMPORT — never a counted create-path step.
        assertNull(OnboardingFlow.progressFor(OnboardStage.WATCH, createPath = true))
        assertNull(OnboardingFlow.progressFor(OnboardStage.WATCH, createPath = false))
    }

    @Test
    fun watchTravelsBesideImport() {
        assertEquals(OnboardingFlow.depth(OnboardStage.IMPORT), OnboardingFlow.depth(OnboardStage.WATCH))
        assertTrue(OnboardingFlow.isForward(OnboardStage.WELCOME, OnboardStage.WATCH))
        assertFalse(OnboardingFlow.isForward(OnboardStage.WATCH, OnboardStage.WELCOME))
    }

    @Test
    fun fractionIsStepOverTotal() {
        assertEquals(0.25f, OnboardingFlow.fraction(1 to 4), 0.0001f)
        assertEquals(0.5f, OnboardingFlow.fraction(2 to 4), 0.0001f)
        assertEquals(1f, OnboardingFlow.fraction(4 to 4), 0.0001f)
    }

    @Test
    fun forwardTravelIsDeeperTravel() {
        assertTrue(OnboardingFlow.isForward(OnboardStage.WELCOME, OnboardStage.BACKUP_INTRO))
        assertTrue(OnboardingFlow.isForward(OnboardStage.WELCOME, OnboardStage.IMPORT))
        assertTrue(OnboardingFlow.isForward(OnboardStage.BACKUP_INTRO, OnboardStage.BACKUP))
        assertTrue(OnboardingFlow.isForward(OnboardStage.BACKUP, OnboardStage.QUIZ))
        assertTrue(OnboardingFlow.isForward(OnboardStage.QUIZ, OnboardStage.PASSWORD))
        assertTrue(OnboardingFlow.isForward(OnboardStage.IMPORT, OnboardStage.PASSWORD))
    }

    @Test
    fun backTravelIsShallowerTravel() {
        assertFalse(OnboardingFlow.isForward(OnboardStage.QUIZ, OnboardStage.BACKUP))
        assertFalse(OnboardingFlow.isForward(OnboardStage.IMPORT, OnboardStage.WELCOME))
        assertFalse(OnboardingFlow.isForward(OnboardStage.BACKUP, OnboardStage.WELCOME))
    }
}
