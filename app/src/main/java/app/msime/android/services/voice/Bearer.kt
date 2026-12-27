package app.msime.android.services.voice

import app.msime.android.net.Attachment
import app.msime.android.net.SecretUse

internal fun bearer(tokenKey: String) = SecretUse(listOf(tokenKey)) { values ->
    values.single()?.let { Attachment(headers = listOf("Authorization" to "Bearer $it")) }
}
