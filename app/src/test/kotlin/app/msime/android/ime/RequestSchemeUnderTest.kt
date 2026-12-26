package app.msime.android.ime

import app.msime.android.core.MsimeEngine

internal fun MsimeEngine.useNumberedScheme(number: Int) = setScheme(schemeNumbered(number))

internal fun MsimeEngine.snapshotNumbered(number: Int): CompositionSnapshot? =
    snapshot(schemeNumbered(number), MsimeEngine.MODE_CHINESE)
