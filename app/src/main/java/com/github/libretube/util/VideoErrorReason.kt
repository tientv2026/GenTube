package com.github.libretube.util

import android.content.Context
import androidx.annotation.StringRes
import com.github.libretube.R
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.SoundCloudGoPlusContentException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException

/**
 * Why YouTube refused a video, so the player shows our own sentence instead of the English text
 * the extractor carries. [isFinal]: retrying will not help, so "Thử lại" is hidden.
 */
enum class VideoErrorReason(@StringRes val message: Int, val isFinal: Boolean = true) {
    PRIVATE(R.string.video_error_private),
    AGE(R.string.video_error_age),
    REGION(R.string.video_error_region),
    PAID(R.string.video_error_paid),
    PREMIUM(R.string.video_error_premium),
    TERMINATED(R.string.video_error_terminated),
    BOT_CHECK(R.string.video_error_bot_check, isFinal = false),
    UNAVAILABLE(R.string.video_error_unavailable);

    companion object {
        /** Text for a toast: our sentence for YouTube's refusals, otherwise the error's own. */
        fun describe(context: Context, error: Throwable): String =
            of(error)?.let { context.getString(it.message) } ?: error.localizedMessage.orEmpty()

        /** null: not a refusal by YouTube (network, parsing...), the generic message applies. */
        fun of(error: Throwable): VideoErrorReason? {
            // the prefetch may hand the extractor error over wrapped
            return generateSequence(error) { it.cause }.take(8).firstNotNullOfOrNull { e ->
                when (e) {
                    is PrivateContentException -> PRIVATE
                    is AgeRestrictedContentException -> AGE
                    is GeographicRestrictionException -> REGION
                    is PaidContentException, is SoundCloudGoPlusContentException -> PAID
                    is YoutubeMusicPremiumContentException -> PREMIUM
                    is AccountTerminatedException -> TERMINATED
                    is SignInConfirmNotBotException -> BOT_CHECK
                    is ContentNotAvailableException -> UNAVAILABLE
                    else -> null
                }
            }
        }
    }
}
