package com.bawa.wallet.ui

/**
 * G31a (D12, wave-4 V10 / GPT-06 §8.5): the onboarding flow's
 * step model, extracted from Onboarding.kt so the progress and
 * transition-direction rules are JVM-pinned. Presentation only:
 * the flow's copy, order and mechanics are B16's and do not
 * change here — this file only decides (a) which steps carry a
 * "Step N of 4" progress indicator and (b) whether moving
 * between two steps reads as forward or back travel for the
 * shared-axis transition.
 *
 * The create path has four counted steps — backup intro,
 * backup, quiz, password. WELCOME is the doorway (no count) and
 * IMPORT is a side path: a user who imports reaches PASSWORD
 * without having walked the backup journey, so the password
 * step only shows progress when the create path produced it
 * ([progressFor] takes the path as an input for exactly this).
 */
enum class OnboardStage { WELCOME, BACKUP_INTRO, BACKUP, QUIZ, PASSWORD, IMPORT, WATCH, READY }

object OnboardingFlow {

    /** The counted create-path steps, in order. */
    val CREATE_PATH: List<OnboardStage> = listOf(
        OnboardStage.BACKUP_INTRO,
        OnboardStage.BACKUP,
        OnboardStage.QUIZ,
        OnboardStage.PASSWORD,
    )

    /**
     * Travel depth for transition direction: a step deeper in
     * the journey than the current one is forward travel.
     * IMPORT sits beside WELCOME (both are first moves off the
     * doorway); the quiz's "Back to words" (QUIZ → BACKUP) is
     * back travel.
     */
    fun depth(stage: OnboardStage): Int = when (stage) {
        OnboardStage.WELCOME -> 0
        // GP-C (§3.2): WATCH sits beside IMPORT — a first move
        // off the doorway that never enters the counted path.
        OnboardStage.WATCH -> 1
        OnboardStage.IMPORT -> 1
        OnboardStage.BACKUP_INTRO -> 1
        OnboardStage.BACKUP -> 2
        OnboardStage.QUIZ -> 3
        OnboardStage.PASSWORD -> 4
        // PR-1 (plan 1.1b): READY is the completion step
        // after vault creation — past the password step in
        // travel, but not a counted step (see progressFor).
        OnboardStage.READY -> 5
    }

    /** True when moving [from] → [to] travels forward. */
    fun isForward(from: OnboardStage, to: OnboardStage): Boolean =
        depth(to) >= depth(from)

    /**
     * The (stepNumber, stepTotal) pair to show for [stage], or
     * null when no progress indicator belongs on that step:
     * WELCOME and IMPORT never show one, and PASSWORD shows one
     * only on the create path. READY is not in CREATE_PATH, so
     * it shows none either — the completion step adds no count
     * to the existing "Step N of 4" (PR-1's frozen check).
     */
    fun progressFor(stage: OnboardStage, createPath: Boolean): Pair<Int, Int>? {
        // R4 (gap #10): the import path counts too — phrase
        // (1 of 2), then password (2 of 2). Before R4 import
        // showed no progress and no title: a bare field.
        if (!createPath) {
            return when (stage) {
                OnboardStage.IMPORT -> 1 to 2
                OnboardStage.PASSWORD -> 2 to 2
                else -> null
            }
        }
        val index = CREATE_PATH.indexOf(stage)
        if (index < 0) return null
        return (index + 1) to CREATE_PATH.size
    }

    /** One get-started checklist row on the ready step. */
    data class ChecklistItem(val label: String, val done: Boolean)

    /**
     * R4 (gap #10): the ready step's get-started checklist —
     * read state only. Wallet exists (done), backup state
     * from the vault record (verified/imported done,
     * postponed not done), funding is the next act (never
     * claimed done: no balance has been read here).
     */
    fun checklist(imported: Boolean, backupVerified: Boolean): List<ChecklistItem> = listOf(
        ChecklistItem("Wallet set up", done = true),
        ChecklistItem(
            when {
                imported -> "Recovery phrase imported"
                backupVerified -> "Recovery phrase backed up"
                else -> "Back up recovery phrase"
            },
            done = imported || backupVerified,
        ),
        ChecklistItem("Add funds", done = false),
    )

    /** The progress bar's fill for a [progressFor] result. */
    fun fraction(progress: Pair<Int, Int>): Float =
        progress.first.toFloat() / progress.second.toFloat()
}
