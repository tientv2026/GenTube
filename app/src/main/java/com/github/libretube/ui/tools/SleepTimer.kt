package com.github.libretube.ui.tools

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.util.Log
import android.widget.Toast
import androidx.media3.session.MediaController
import com.github.libretube.BuildConfig
import com.github.libretube.R
import com.github.libretube.helpers.BackgroundHelper
import com.github.libretube.helpers.ContextHelper
import com.github.libretube.ui.base.BaseActivity
import com.github.libretube.util.OrderedTargetQueue
import com.google.android.material.snackbar.Snackbar
import java.util.Timer
import kotlin.concurrent.scheduleAtFixedRate
import kotlin.math.pow

object SleepTimer {
    private const val TIMER_DELAY = 500L // 500ms for smoother fade out
    private const val FADE_OUT_START_SECONDS = 10L
    private const val SNACKBAR_START_SECONDS = 5L
    private const val MAX_VOLUME = 1.0f
    private const val CLOSE_DELAY = 500L // Pause before stopping playback
    private const val STOPPED_MESSAGE_DURATION = 2600 // spec: normal messages ~2.6 s
    private const val VOLUME_CHECK_DELAY = 3000L // debug builds: read back the volume after a stop
    private const val TAG = "GenTubeSleep"

    var timeLeftMillis: Long = 0L
        private set
    private var timer: Timer? = null
    private var snackBar: Snackbar? = null
    private val handler = Handler(Looper.getMainLooper())

    /** Not cleared by [cleanup], so a pending controller connection still reaches its queue. */
    private val connectHandler = Handler(Looper.getMainLooper())

    /**
     * One controller for the whole timer run, so fade / mute / stop reach the player in order.
     * (One controller per call, as before, could deliver a late "volume 0" after the restore.)
     * Main thread only.
     */
    private var playerQueue: OrderedTargetQueue<MediaController>? = null


    /**
     * Start the sleep timer that pauses playback after the specified delay
     *
     * @param context This must not be the applicationContext, but an activity context!
     * @param delayInMinutes The delay in minutes before the timer ends
     */
    fun start(context: Context, delayInMinutes: Long) {
        if (delayInMinutes == 0L) return

        // Stop any existing timer first
        stop(context)

        timeLeftMillis = delayInMinutes * DateUtils.MINUTE_IN_MILLIS

        timer = Timer()
        timer?.scheduleAtFixedRate(TIMER_DELAY, TIMER_DELAY) {
            onTimerTick(context)
        }
    }

    /**
     * Stop the sleep timer and restore volume to maximum
     */
    fun stop(context: Context) {
        cleanup()
        handler.post {
            closePlayer(context) { it.volume = MAX_VOLUME }
        }
    }

    private fun player(context: Context): OrderedTargetQueue<MediaController> {
        playerQueue?.let { return it }
        val queue = OrderedTargetQueue<MediaController> { it.release() }
        playerQueue = queue
        BackgroundHelper.startCurrentMediaService(context) { controller ->
            connectHandler.post { queue.attach(controller) }
        }
        return queue
    }

    private fun setPlayerVolume(context: Context, volume: Float) {
        player(context).run { it.volume = volume.coerceIn(0f, MAX_VOLUME) }
    }

    /** Run [finalOp] after everything queued so far, then release the controller. */
    private fun closePlayer(context: Context, finalOp: (MediaController) -> Unit) {
        val queue = player(context)
        playerQueue = null
        queue.close(finalOp)
    }


    private fun onTimerTick(context: Context) {
        timeLeftMillis -= TIMER_DELAY
        val secondsLeft = timeLeftMillis / DateUtils.SECOND_IN_MILLIS
        val fadeOutDuration = FADE_OUT_START_SECONDS * DateUtils.SECOND_IN_MILLIS

        // Smooth exponential fade out during last 10 seconds
        if (timeLeftMillis > 0 && timeLeftMillis <= fadeOutDuration) {
            val progress = (timeLeftMillis / fadeOutDuration.toFloat()).coerceIn(0f, 1f)
            val volume = progress.pow(2.0f) // Quadratic curve for natural fade
            handler.post {
                setPlayerVolume(context, volume)
            }
        }

        // Update snackbar only on whole seconds to avoid excessive UI updates
        val isWholeSecond = timeLeftMillis % DateUtils.SECOND_IN_MILLIS == 0L
        if (secondsLeft in 1..SNACKBAR_START_SECONDS && isWholeSecond) {
            val activity = ContextHelper.tryUnwrapActivity<BaseActivity>(context)?.takeIf {
                !it.isFinishing && !it.isDestroyed
            }
            if (activity != null) {
                handler.post {
                    showOrUpdateSnackBar(activity)
                }
            }
        }

        // Stop playback with a pause after fade out completes (spec 4.1: "Hẹn giờ dừng phát")
        if (timeLeftMillis <= 0) {
            timer?.cancel()
            timer = null
            handler.post {
                setPlayerVolume(context, 0.0f)
            }
            handler.postDelayed({
                stopPlayback(context)
            }, CLOSE_DELAY)
        }
    }


    private fun showOrUpdateSnackBar(activity: BaseActivity) {
        val secondsLeft = timeLeftMillis / DateUtils.SECOND_IN_MILLIS
        val message = "${activity.getString(R.string.take_a_break)}: $secondsLeft"

        if (snackBar?.isShownOrQueued == true) {
            snackBar?.setText(message)
        } else {
            snackBar = Snackbar.make(
                activity.window.decorView.rootView,
                message,
                Snackbar.LENGTH_INDEFINITE
            ).setAction(R.string.cancel) {
                stop(activity)
            }
            snackBar?.show()
        }
    }

    /**
     * Pause the player, restore its volume and tell the user "Đã dừng theo hẹn giờ".
     * (LibreTube used to kill the whole app here.)
     */
    private fun stopPlayback(context: Context) {
        cleanup()
        // same controller as the fade, so the restore can't be overtaken by a late "volume 0"
        closePlayer(context) { controller ->
            controller.pause()
            controller.volume = MAX_VOLUME
        }
        if (BuildConfig.DEBUG) logPlayerVolumeLater(context)

        val activity = ContextHelper.tryUnwrapActivity<BaseActivity>(context)?.takeIf {
            !it.isFinishing && !it.isDestroyed
        }
        if (activity != null) {
            Snackbar.make(
                activity.window.decorView.rootView,
                R.string.sleep_timer_stopped,
                STOPPED_MESSAGE_DURATION
            ).show()
        } else {
            Toast.makeText(
                context.applicationContext,
                R.string.sleep_timer_stopped,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** Debug builds: read the player's volume back through a fresh controller after a stop. */
    private fun logPlayerVolumeLater(context: Context) {
        connectHandler.postDelayed({
            BackgroundHelper.startCurrentMediaService(context) { controller ->
                Log.d(TAG, "volume after sleep stop: ${controller.volume}")
                controller.release()
            }
        }, VOLUME_CHECK_DELAY)
    }

    private fun cleanup() {
        handler.removeCallbacksAndMessages(null)
        handler.post {
            snackBar?.dismiss()
            snackBar = null
        }

        timer?.cancel()
        timer = null
        timeLeftMillis = 0L
    }
}
