import unittest

from realrepo import RealRepoTest

JAVA = "app/src/main/java/app/msime/android/"
CATALOG = JAVA + "resources/ResourceCatalog.kt"
READER = JAVA + "ime/Probe.kt"
THEME = "contracts/settings/theme.toml"
OPTIONS = "engine/include/msime/options.h"

APP_SWITCH = """
[[setting]]
key = "android.probe_switch"
storage = "probe_switch"
type = "bool"
default = false
scope = "app"
secret = false
title = "探针开关"
"""

ENGINE_SWITCH = """
[[setting]]
key = "android.probe_engine_switch"
storage = "probe_engine_switch"
type = "bool"
default = false
scope = "engine"
effect = "none"
member = "probe_engine_switch"
secret = false
title = "引擎探针开关"
"""


def catalog(*names):
    constants = "".join('const val %s = "%s"\n' % (name, name.lower()) for name in names)
    return "package app.msime.android.resources\n\n" + constants


class SwitchReaderTest(RealRepoTest):
    def add(self, declaration):
        self.append(THEME, declaration)
        self.generate()

    def test_a_switch_nothing_reads_is_blocked(self):
        self.add(APP_SWITCH)
        self.assertBlocked("readers", "android.probe_switch", base=None)

    def test_a_switch_the_application_reads_passes(self):
        self.add(APP_SWITCH)
        self.write(READER, "package app.msime.android.ime\n\nval probe = SettingKeys.AndroidProbeSwitch.STORAGE\n")
        self.assertNotIn("readers", str(self.report(None).findings))

    def test_an_import_is_not_a_read(self):
        self.add(APP_SWITCH)
        self.write(READER, "package app.msime.android.ime\n\n"
                           "import app.msime.android.settings.SettingKeys.AndroidProbeSwitch\n")
        self.assertBlocked("readers", "android.probe_switch", base=None)

    def test_carrying_a_value_over_from_an_old_version_is_not_a_read(self):
        self.add(APP_SWITCH)
        for name in ("SettingsTransfer", "HelpcodeMigration"):
            self.write(JAVA + "settings/%s.kt" % name,
                       "package app.msime.android.settings\n\nval probe = SettingKeys.AndroidProbeSwitch.STORAGE\n")
        self.assertBlocked("readers", "android.probe_switch", base=None)

    def test_an_engine_switch_only_the_generated_options_hold_is_blocked(self):
        self.add(ENGINE_SWITCH)
        self.assertBlocked("readers", "android.probe_engine_switch", base=None)

    def test_an_engine_switch_the_engine_reads_passes(self):
        self.add(ENGINE_SWITCH)
        self.write("engine/src/providers/probe.cpp", "bool read(const O &o) { return o.probe_engine_switch; }\n")
        self.assertNotIn("readers", str(self.report(None).findings))


class ResourceReaderTest(RealRepoTest):
    def test_a_resource_nothing_reads_is_blocked(self):
        self.write(CATALOG, catalog("PROBE_MODEL"))
        self.assertBlocked("readers", "PROBE_MODEL", base=None)

    def test_a_resource_that_is_read_passes(self):
        self.write(CATALOG, catalog("PROBE_MODEL"))
        self.write(READER, "package app.msime.android.ime\n\nval probe = ready(PROBE_MODEL)\n")
        self.assertNotIn("readers", str(self.report(None).findings))

    def test_importing_the_name_or_mentioning_it_in_a_comment_is_not_a_read(self):
        self.write(CATALOG, catalog("PROBE_MODEL"))
        self.write(READER, "package app.msime.android.ime\n\n"
                           "import app.msime.android.resources.PROBE_MODEL\n\n// PROBE_MODEL\n")
        self.assertBlocked("readers", "PROBE_MODEL", base=None)

    def test_a_resource_still_waiting_for_its_reader_passes_until_it_has_one(self):
        self.write(CATALOG, catalog("PACK_WORKS"))
        self.assertNotIn("readers", str(self.report(None).findings))
        self.write(READER, "package app.msime.android.ime\n\nval probe = ready(PACK_WORKS)\n")
        self.assertBlocked("readers", "PACK_WORKS", base=None)


if __name__ == "__main__":
    unittest.main()
