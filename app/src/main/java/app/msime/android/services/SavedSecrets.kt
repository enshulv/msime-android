/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.services

import android.content.Context
import app.msime.android.credentials.CredentialEditor

fun clearSavedSecrets(context: Context): Boolean = CredentialEditor.open(context).reset()
