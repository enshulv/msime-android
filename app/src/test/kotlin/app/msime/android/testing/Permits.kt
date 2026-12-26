package app.msime.android.testing

import app.msime.android.privacy.PrivacyGate
import app.msime.android.privacy.RecordPermit

val permit: RecordPermit = checkNotNull(PrivacyGate().permit())
