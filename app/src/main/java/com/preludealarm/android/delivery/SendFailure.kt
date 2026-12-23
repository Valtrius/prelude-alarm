package com.preludealarm.android.delivery

import androidx.annotation.StringRes
import com.preludealarm.android.R
import com.preludealarm.android.mqtt.ConnectionRefused
import com.preludealarm.android.mqtt.MqttException
import com.preludealarm.android.mqtt.SubscriptionRefused
import kotlinx.serialization.Serializable

@Serializable
enum class SendFailure(@StringRes val message: Int) {
    NOT_CONFIGURED(R.string.error_not_configured),
    UNREACHABLE(R.string.error_unreachable),
    UNEXPECTED(R.string.error_unexpected),
    PROTOCOL(R.string.error_protocol),
    CLIENT_ID(R.string.error_client_id),
    UNAVAILABLE(R.string.error_unavailable),
    CREDENTIALS(R.string.error_credentials),
    NOT_AUTHORIZED(R.string.error_not_authorized);

    companion object {
        fun of(error: Exception): SendFailure = when (error) {
            is ConnectionRefused -> refused(error.code)
            is SubscriptionRefused -> NOT_AUTHORIZED
            is MqttException -> UNEXPECTED
            else -> UNREACHABLE
        }

        /** Maps a CONNACK return code. */
        private fun refused(code: Int): SendFailure = when (code) {
            1 -> PROTOCOL
            2 -> CLIENT_ID
            3 -> UNAVAILABLE
            4 -> CREDENTIALS
            5 -> NOT_AUTHORIZED
            else -> UNEXPECTED
        }
    }
}
