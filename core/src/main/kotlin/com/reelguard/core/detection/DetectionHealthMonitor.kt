package com.reelguard.core.detection

/**
 * Decides when Reels detection has genuinely stopped working (for example after an Instagram
 * update), as opposed to a momentary loading screen. When unhealthy, the app tells the user that
 * Reels time is not being counted rather than showing numbers it cannot vouch for.
 */
class DetectionHealthMonitor(
    private val playerGraceMillis: Long = 8_000,
    private val unrecognizedThresholdMillis: Long = 30_000,
    private val maxStepMillis: Long = 5_000,
    initial: Health = Health.OK,
) {
    enum class Health { OK, PLAYER_NOT_RECOGNIZED, SCREEN_NOT_RECOGNIZED }

    var health: Health = initial
        private set

    private var playerMissingSince: Long? = null
    private var unrecognizedMillis = 0L
    private var lastElapsed: Long? = null

    fun record(classification: Classification, elapsedMillis: Long): Health {
        val step = lastElapsed?.let { (elapsedMillis - it).coerceIn(0, maxStepMillis) } ?: 0
        lastElapsed = elapsedMillis

        when (classification) {
            is Classification.Reels -> {
                health = Health.OK
                playerMissingSince = null
                unrecognizedMillis = 0
            }

            is Classification.NotReels -> {
                playerMissingSince = null
                unrecognizedMillis = 0
                // A missing player stays a problem until a player is actually recognised again.
                if (health == Health.SCREEN_NOT_RECOGNIZED) health = Health.OK
            }

            is Classification.Uncertain -> when (classification.reason) {
                UncertainReason.PLAYER_NOT_RECOGNIZED -> {
                    val since = playerMissingSince ?: elapsedMillis.also { playerMissingSince = it }
                    if (elapsedMillis - since >= playerGraceMillis) health = Health.PLAYER_NOT_RECOGNIZED
                }

                UncertainReason.SCREEN_NOT_RECOGNIZED -> {
                    playerMissingSince = null
                    unrecognizedMillis += step
                    if (unrecognizedMillis >= unrecognizedThresholdMillis && health == Health.OK) {
                        health = Health.SCREEN_NOT_RECOGNIZED
                    }
                }
            }
        }
        return health
    }

    /** Call when Instagram leaves the foreground so that time away is never accumulated. */
    fun pause() {
        lastElapsed = null
        playerMissingSince = null
    }

    fun reset() {
        pause()
        unrecognizedMillis = 0
        health = Health.OK
    }
}
