package com.ninatube.app

import androidx.annotation.StringRes
import com.ninatube.app.data.NoPlayableStreamException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.UnsupportedContentInCountryException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import java.io.IOException

@StringRes
fun errorMessage(error: Throwable): Int = when (error) {
    is ReCaptchaException, is SignInConfirmNotBotException -> R.string.error_blocked
    is AgeRestrictedContentException -> R.string.error_age
    is GeographicRestrictionException, is UnsupportedContentInCountryException -> R.string.error_country
    is PaidContentException, is YoutubeMusicPremiumContentException -> R.string.error_paid
    is PrivateContentException -> R.string.error_private
    is ContentNotAvailableException -> R.string.error_unavailable
    is NoPlayableStreamException -> R.string.error_no_stream
    is IOException -> R.string.error_network
    else -> R.string.error_extraction
}
