import unittest

from realrepo import RealRepoTest

SOURCE = "app/src/main/java/app/msime/android/ime/Probe.kt"


class HandwrittenSettingKeyTest(RealRepoTest):
    def test_published_storage_name_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = "key_radius"\n')
        self.assertBlocked("settings", "key_radius")

    def test_engine_option_name_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = "opt_learning"\n')
        self.assertBlocked("settings", "opt_learning")

    def test_contract_name_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = "android.key_radius"\n')
        self.assertBlocked("settings", "android.key_radius")

    def test_name_in_a_triple_quoted_string_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = """key_radius"""\n')
        self.assertBlocked("settings", "key_radius")

    def test_name_inside_a_template_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nfun f(m: Map<String, Int>) = "v=${m["key_radius"]}"\n')
        self.assertBlocked("settings", "key_radius")

    def test_name_in_a_comment_or_a_longer_string_passes(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\n// "key_radius"\nconst val KEY = "key_radius_hint"\n')
        self.assertClean(base=None)

    def test_a_misnamed_table_is_explained(self):
        path = "contracts/settings/theme.toml"
        self.write(path, self.read(path).replace("[[setting]]", "[setting]", 1).split("[[setting]]")[0])
        self.assertBlocked("settings", "%s: write each setting as a [[setting]] table" % path)
        self.assertNotIn("Traceback", "\n".join(str(f) for f in self.report().findings))


if __name__ == "__main__":
    unittest.main()
