/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.testing.FakeContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsTransferTest {
    private val context = FakeContext()
    private val store = SettingsStore(context)
    private val values get() = context.preferences("msime_settings").values
    private val transfer = SettingsTransfer(store, { it() })

    private fun entry(key: String, control: SettingControl, storage: String = key, offline: String = "") =
        SettingEntry(key, storage, "标题 $key", SettingScope.APP, control, null, "", "", emptyList(), "", "", offline)

    private val catalog = listOf(
        entry("a.flag", SettingControl.Switch(false)),
        entry("a.mode", SettingControl.Choice(listOf("x", "y"), listOf(0, 1), listOf("X", "Y"), 0, emptyList())),
        entry(
            "a.name",
            SettingControl.Choice(listOf("p", "q"), listOf("p", "q"), listOf("P", "Q"), "p", listOf("custom/"))
        ),
        entry("a.num", SettingControl.Range(10, 100, 0, false, listOf(0L), emptyList(), emptyList(), 1, "")),
        entry("a.long", SettingControl.Range(0, 5, 1, true, emptyList(), emptyList(), emptyList(), 1, "")),
        entry("a.bits", SettingControl.Flags(listOf("1", "2", "3"), 0)),
        entry("a.text", SettingControl.Text("")),
        entry("a.list", SettingControl.Selection(listOf("u", "v", "w"), listOf("U", "V", "W"), listOf("u"), 2)),
        entry("a.free", SettingControl.TextList(emptyList())),
        entry("a.map", SettingControl.Table(emptyMap())),
        entry("a.secret", SettingControl.Secret, storage = ""),
        entry("a.engine_only", SettingControl.Switch(true), storage = ""),
        entry("sync.enabled", SettingControl.Switch(false), offline = "false"),
        entry("network.proxy_server", SettingControl.Text(""))
    )

    private val subject = SettingsTransfer(store, { it() }, catalog)

    @Test
    fun anOlderBackupKeepsItsShuangpinSpelling() {
        val field = "appearance.tsf_preedit_shuangpin_quanpin"
        val bar = "appearance.candidate_window_preedit_full_pinyin"
        val old = JSONObject()
            .put("input.shuangpin_preedit_mode", "quanpin")
            .put("appearance.candidate_window_preedit_shuangpin_quanpin", false)

        for (take in listOf<(String) -> Any?>(transfer::restore, transfer::adopt)) {
            values.clear()
            take(old.toString())
            assertEquals(listOf(true, true), listOf(values[field], values[bar] ?: true))
        }

        transfer.restore(JSONObject(old.toString()).put("appearance.tsf_preedit_style", "raw").toString())
        assertEquals(listOf(false, true), listOf(values[field], values[bar]))

        transfer.restore(JSONObject().put("input.shuangpin_preedit_mode", "shuangpin").toString())
        assertEquals(null, values[field])
    }

    @Test
    fun exportCarriesEveryStoredSettingByContractKeyAndNothingSecret() {
        values["a.mode"] = 1
        values["a.list"] = "v,w"
        values["a.map"] = "{\"k\":\"v\"}"
        values["a.secret"] = "hunter2"
        values["quick_phrases"] = "a\tb"
        val json = JSONObject(subject.export())
        val keys = catalog.filter { it.storage.isNotEmpty() && it.key != "network.proxy_server" }.map { it.key }.toSet()
        assertEquals(keys, json.keys().asSequence().toSet())
        assertEquals("y", json.getString("a.mode"))
        assertEquals(false, json.getBoolean("a.flag"))
        assertEquals(2, json.getJSONArray("a.list").length())
        assertEquals("v", json.getJSONObject("a.map").getString("k"))
        assertFalse(subject.export().contains("hunter2"))
    }

    @Test
    fun restoreOverwritesAllSettingsAndUnknownKeysAreIgnored() {
        values["a.text"] = "local"
        values["a.num"] = 50
        values["quick_phrases"] = "keep"
        val applied = subject.restore(JSONObject().put("a.flag", true).put("a.num", 20).put("zzz", 1).toString())
        assertTrue(applied != null)
        assertEquals(true, values["a.flag"])
        assertEquals(20, values["a.num"])
        assertFalse("a.text" in values)
        assertFalse("zzz" in values)
        assertEquals("keep", values["quick_phrases"])
    }

    @Test
    fun aBackupThatStillCarriesTheRemovedAutoLearnKeyRestoresQuietlyAndKeepsLearningOff() {
        val old = JSONObject()
            .put("android.candidate_auto_learn", true)
            .put(SettingKeys.AndroidLearning.KEY, false)
            .toString()

        assertEquals(emptyList<String>(), transfer.restore(old)!!.keptOff)
        assertEquals(false, values[SettingKeys.AndroidLearning.STORAGE])

        assertEquals(emptyList<String>(), transfer.adopt(old)!!.keptOff)
        assertEquals(false, values[SettingKeys.AndroidLearning.STORAGE])
        assertFalse(values.containsKey("android.candidate_auto_learn"))
        assertFalse(JSONObject(transfer.export()).has("android.candidate_auto_learn"))
    }

    @Test
    fun outOfRangeValuesAreClampedAndWrongTypesFallBackToDefaults() {
        val file = JSONObject()
            .put("a.num", 5000).put("a.long", -3).put("a.mode", "nope").put("a.name", "custom/mine")
            .put(
                "a.text",
                7
            ).put("a.flag", "true").put("a.bits", 255).put("a.list", JSONArray(listOf("w", "zz", "u", "v")))
            .put("a.map", "oops")
        subject.restore(file.toString())
        assertEquals(100, values["a.num"])
        assertEquals(0L, values["a.long"])
        assertEquals(0, values["a.mode"])
        assertEquals("custom/mine", values["a.name"])
        assertEquals("", values["a.text"])
        assertEquals(false, values["a.flag"])
        assertEquals(7, values["a.bits"])
        assertEquals("w,u", values["a.list"])
        assertEquals("{}", values["a.map"])
    }

    @Test
    fun aValueOutsideTheRangeButExplicitlyAllowedIsKept() {
        subject.restore(JSONObject().put("a.num", 0).toString())
        assertEquals(0, values["a.num"])
    }

    @Test
    fun anOffNetworkSwitchStaysOffAndIsReported() {
        val applied = subject.restore(JSONObject().put("sync.enabled", true).toString())!!
        assertEquals(listOf("标题 sync.enabled"), applied.keptOff)
        assertEquals(false, store.getBool("sync.enabled", false))
    }

    @Test
    fun anOnNetworkSwitchFollowsTheBackup() {
        values["sync.enabled"] = true
        val applied = subject.restore(JSONObject().put("sync.enabled", false).toString())!!
        assertEquals(emptyList<String>(), applied.keptOff)
        assertFalse(store.getBool("sync.enabled", false))
    }

    @Test
    fun syncAdoptsOnlyRemoteValuesThatDifferFromBothDefaultAndLocal() {
        values["a.name"] = "q"
        values["a.num"] = 30
        values["a.text"] = "mine"
        values["network.proxy_server"] = "甲"
        val remote = JSONObject()
            .put("a.name", "p")
            .put("a.num", 60)
            .put("a.text", "")
            .put("a.mode", "y")
            .put("network.proxy_server", "乙")
            .put("sync.enabled", true)
        val applied = subject.adopt(remote.toString())!!
        assertEquals("q", values["a.name"])
        assertEquals(60, values["a.num"])
        assertEquals("mine", values["a.text"])
        assertEquals(1, values["a.mode"])
        assertEquals("甲", values["network.proxy_server"])
        assertFalse("sync.enabled" in values)
        assertEquals(emptyList<String>(), applied.keptOff)
    }

    @Test
    fun syncLeavesAnOffNetworkSwitchOffAndReportsIt() {
        val switch = entry("general.cloud_candidates", SettingControl.Switch(false), offline = "false")
        val result = SettingsTransfer(store, { it() }, listOf(switch))
            .adopt(JSONObject().put("general.cloud_candidates", true).toString())!!
        assertEquals(1, result.keptOff.size)
        assertFalse("general.cloud_candidates" in values)
    }

    @Test
    fun aSwitchThatDeclaresWhatItSendsAlsoStaysOff() {
        val switch = entry("x.online", SettingControl.Switch(false), offline = "false")
        val result = SettingsTransfer(store, { it() }, listOf(switch))
            .restore(JSONObject().put("x.online", true).toString())!!
        assertEquals(1, result.keptOff.size)
        assertFalse("x.online" in values)
    }

    @Test
    fun unparsableSettingsChangeNothing() {
        values["a.flag"] = true
        assertEquals(null, subject.restore("[1"))
        assertEquals(null, subject.adopt("not json"))
        assertEquals(true, values["a.flag"])
        assertFalse(SettingsTransfer.isValid("[]"))
        assertTrue(SettingsTransfer.isValid("{}"))
    }

    @Test
    fun resetRestoresDefaultsAndLeavesEverythingElse() {
        values["a.flag"] = true
        values["sync.enabled"] = true
        values["quick_phrases"] = "keep"
        subject.reset()
        assertEquals(setOf("quick_phrases"), values.keys)
    }

    @Test
    fun theRealCatalogExportsAndRestoresItsOwnDefaults() {
        val exported = transfer.export()
        assertTrue(JSONObject(exported).has("sync.backend"))
        assertTrue(transfer.restore(exported)!!.keptOff.isEmpty())
        assertEquals(exported, transfer.export())
    }
}
