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

    def test_name_in_a_comment_or_a_longer_string_passes(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\n// "key_radius"\nconst val KEY = "key_radius_hint"\n')
        self.assertClean(base=None)


if __name__ == "__main__":
    unittest.main()
