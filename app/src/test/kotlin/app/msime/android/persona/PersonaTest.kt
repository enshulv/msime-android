/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val DAILY_MESSAGES = 4

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h800dp-mdpi")
class PersonaTest {
    private fun day(model: String, persona: String = "quanpin_chat", also: String? = null) {
        val plan = Plan.generate(persona, DAILY_SEED)
        val added = listOfNotNull(also?.let { wanted -> plan.messages.first { it.expect == wanted } })
        typeDay(plan, model, plan.messages.take(DAILY_MESSAGES) + added)
    }

    @Test
    fun aChatDayInASystemField() = day("system")

    @Test
    fun aChatDayInAChatApp() = day("chat", also = MIXED_MESSAGE)

    @Test
    fun aChatDayInAWebField() = day("web")

    @Test
    fun aChatDayInAnAddressBar() = day("address")

    @Test
    fun aChatDayInAComposeField() = day("compose")

    @Test
    fun aChatDayInASluggishApp() = day("sluggish")

    @Test
    fun aChatDayInATerminal() = day("terminal")

    @Test
    fun aNineKeyDay() = day("chat", "nine_one_hand")

    @Test
    fun aHeavyUsersDay() = day("chat", "heavy_user")

    @Test
    fun aWubiDay() = day("chat", "wubi_short")

    @Test
    fun aZhuyinDay() = day("chat", "zhuyin_short")
}
