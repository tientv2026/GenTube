package com.github.libretube.util

/**
 * Decides when to play again after another app (Zalo, Facebook...) took the sound away for good.
 *
 * Android tells the player it lost the sound but never tells it when the other app is done,
 * so the service checks once a second whether any other app is still making sound.
 *
 * - Nothing heard from the other app yet: wait. It may still be loading its video, and playing
 *   now would take the sound back from it.
 * - The other app has been quiet for [quietMs]: play again.
 * - [windowMs] passed since the sound was lost: give up, so a long listen in another app does not
 *   end with GenTube starting by surprise. It must stay below Media3's 10 minute limit after which
 *   a paused service leaves the foreground: past that, playing again with the screen off is refused.
 *
 * Times are [android.os.SystemClock.elapsedRealtime] milliseconds.
 */
class FocusResume(
    private val quietMs: Long = 3_000,
    private val windowMs: Long = 9 * 60_000
) {
    enum class Step { WAIT, RESUME, GIVE_UP }

    private var lostAt: Long? = null
    private var heardOther = false
    private var quietSince: Long? = null

    val isWaiting get() = lostAt != null

    private var lastPlayWhenReady = false

    /**
     * Call on every play/pause change of the player. Returns whether the wait starts, i.e. the
     * player was playing and lost the sound for good. Any other change ends a wait.
     *
     * The "was playing" part matters: after the user pauses, the app still holds the sound,
     * so another app taking it is reported as a loss as well.
     */
    fun onPlayWhenReadyChanged(now: Long, playWhenReady: Boolean, focusLost: Boolean): Boolean {
        val wasPlaying = lastPlayWhenReady
        lastPlayWhenReady = playWhenReady
        cancel()
        if (playWhenReady || !focusLost || !wasPlaying) return false
        onFocusLost(now)
        return true
    }

    fun onFocusLost(now: Long) {
        lostAt = now
        heardOther = false
        quietSince = null
    }

    fun cancel() {
        lostAt = null
    }

    fun check(now: Long, otherAppPlaying: Boolean): Step {
        val start = lostAt ?: return Step.GIVE_UP
        if (now - start >= windowMs) {
            cancel()
            return Step.GIVE_UP
        }
        if (otherAppPlaying) {
            heardOther = true
            quietSince = null
            return Step.WAIT
        }
        if (!heardOther) return Step.WAIT

        val since = quietSince ?: now.also { quietSince = it }
        if (now - since < quietMs) return Step.WAIT
        cancel()
        return Step.RESUME
    }
}
