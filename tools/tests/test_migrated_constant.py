import re
import unittest

from realrepo import RealRepoTest

THEME = "contracts/settings/theme.toml"
KOTLIN = "app/src/main/java/app/msime/android/settings/SettingKeys.kt"


class MigratedConstantTest(RealRepoTest):
    def declaration(self, name):
        return re.split(r"object %s\b" % name, self.read(KOTLIN))[1].split("}")[0]

    def test_a_migrated_setting_gets_its_old_storage_key_as_a_constant(self):
        self.replace(THEME, 'storage = "keyboard_theme"', 'storage = "keyboard_skin"\nmigrated_from = "keyboard_theme"')
        self.generate()
        self.assertIn('const val MIGRATED_FROM = "keyboard_theme"', self.declaration("AndroidKeyboardTheme"))

    def test_a_setting_that_never_moved_has_no_such_constant(self):
        self.generate()
        self.assertNotIn("MIGRATED_FROM", self.declaration("AndroidKeyboardTheme"))


if __name__ == "__main__":
    unittest.main()
