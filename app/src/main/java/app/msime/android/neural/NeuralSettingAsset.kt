/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.neural

import android.content.Context
import app.msime.android.resources.optionalResources
import app.msime.android.settings.NEURAL_MODEL_ASSET
import app.msime.android.settings.SettingAsset

class NeuralSettingAsset : SettingAsset {
    override val name = NEURAL_MODEL_ASSET

    override fun installed(context: Context): Boolean =
        optionalResources(context).ready(NEURAL_MODEL)?.file(NEURAL_MODEL_FILE) != null
}
