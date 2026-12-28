package com.github.libretube.util

import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.SoundCloudGoPlusContentException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import java.io.IOException

class VideoErrorReasonTest {
    @Test fun eachYoutubeRefusalHasItsOwnReason() {
        assertEquals(VideoErrorReason.PRIVATE, VideoErrorReason.of(PrivateContentException("This video is private")))
        assertEquals(VideoErrorReason.AGE, VideoErrorReason.of(AgeRestrictedContentException("Sign in to confirm your age")))
        assertEquals(VideoErrorReason.REGION, VideoErrorReason.of(GeographicRestrictionException("not available in your country")))
        assertEquals(VideoErrorReason.PAID, VideoErrorReason.of(PaidContentException("members only")))
        assertEquals(VideoErrorReason.PREMIUM, VideoErrorReason.of(YoutubeMusicPremiumContentException()))
        assertEquals(VideoErrorReason.TERMINATED, VideoErrorReason.of(AccountTerminatedException("terminated")))
        assertEquals(VideoErrorReason.BOT_CHECK, VideoErrorReason.of(SignInConfirmNotBotException("not a bot")))
    }

    @Test fun otherUnavailableContentIsUnavailable() {
        assertEquals(VideoErrorReason.UNAVAILABLE, VideoErrorReason.of(ContentNotAvailableException("Video unavailable")))
    }

    @Test fun wrappedRefusalIsStillRecognised() {
        assertEquals(VideoErrorReason.PRIVATE, VideoErrorReason.of(RuntimeException(PrivateContentException("private"))))
    }

    @Test fun soundCloudGoPlusCountsAsPaid() {
        assertEquals(VideoErrorReason.PAID, VideoErrorReason.of(SoundCloudGoPlusContentException()))
    }

    @Test fun networkErrorsAreNotAContentReason() {
        assertEquals(null, VideoErrorReason.of(IOException("timeout")))
    }

    @Test fun onlyContentReasonsHideRetry() {
        assertEquals(true, VideoErrorReason.PRIVATE.isFinal)
        assertEquals(true, VideoErrorReason.UNAVAILABLE.isFinal)
        // the bot check passes after a while: keep "Thử lại"
        assertEquals(false, VideoErrorReason.BOT_CHECK.isFinal)
    }
}
