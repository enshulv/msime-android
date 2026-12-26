import re
import unittest

from realrepo import JAVA, RealRepoTest

B = "contracts/boundaries.toml"
THEME = "contracts/settings/theme.toml"
TEST_FILE = "tests/learning/pin_test.cpp"
BLOAT = "\nnamespace {\nint bloat(int v) {\n" + "    v += 1;\n" * 200 + "    return v;\n}\n}\n"


class BoundaryRatchetTest(RealRepoTest):
    def with_bloat(self):
        self.append("engine/src/session.cpp", BLOAT)
        self.write("tests/session/noop_test.cpp", "int main() { return 0; }\n")

    def rewrite(self, pattern, replacement):
        text, count = re.subn(pattern, replacement, self.read(B), count=1, flags=re.S)
        self.assertEqual(1, count, pattern)
        self.write(B, text)

    def test_limit_retargeted(self):
        self.replace(B, 'paths = ["engine/src/session.cpp", "engine/src/session"]', 'paths = ["engine/src/sess.cpp"]')
        self.assertBlocked("growth", "匹配不到")
        self.with_bloat()
        self.assertBlocked("ratchet", "Session")

    def test_limit_deleted(self):
        self.rewrite(r'\[\[limit\]\]\nname = "Session".*?max_lines = \d+\n', "")
        self.with_bloat()
        self.assertBlocked("ratchet", "Session")

    def test_limit_renamed(self):
        self.rewrite(r'name = "Session"(.*?)max_lines = \d+', r'name = "SessionCore"\1max_lines = 9000')
        self.with_bloat()
        self.assertBlocked("ratchet", "Session")

    def test_limit_raised(self):
        self.rewrite(r'(name = "Session".*?)max_lines = \d+', r"\g<1>max_lines = 9000")
        self.with_bloat()
        self.assertBlocked("ratchet", "Session")

    def test_package_permissions_widened(self):
        self.replace(B, 'keyboard = ["candidates",', 'keyboard = ["engine", "ime", "candidates",')
        self.write(JAVA + "keyboard/Direct.kt", "package app.msime.android.keyboard\n\nval x = 1\n")
        self.assertBlocked("ratchet", "keyboard")

    def test_new_engine_layer_member(self):
        self.replace(B, '["utf8"],', '["utf8", "misc"],')
        self.write("engine/src/misc/misc.cpp", "int misc() {\n    return 1;\n}\n")
        self.write("tests/session/noop_test.cpp", "int main() { return 0; }\n")
        self.assertBlocked("ratchet", "misc")

    def test_new_package_and_code_root(self):
        self.replace(B, "e2e = []\n", 'e2e = []\nhelpers = []\n')
        self.replace(B, '  "tools",\n]', '  "tools",\n  "helper",\n]')
        self.write(JAVA + "helpers/A.kt", "package app.msime.android.helpers\n\nval x = 1\n")
        self.assertBlocked("ratchet", "helpers")
        self.assertBlocked("ratchet", "helper")

    def test_legacy_exception_swapped(self):
        self.replace(B, 'file = "theme/ThemeManager"\nmax = 1', 'file = "keyboard/KeyboardView"\nmax = 1')
        self.append(JAVA + "keyboard/KeyboardView.kt", "\nval y = 1\n")
        self.assertBlocked("ratchet", "keyboard/KeyboardView")

    def test_legacy_ceiling_raised(self):
        self.replace(B, "api_max = 2\n", "api_max = 3\n")
        self.append(JAVA + "keyboard/KeyboardView.kt", "\nval y = 1\n")
        self.assertBlocked("ratchet", "api_max")

    def test_loosening_alone_is_listed_not_blocked(self):
        self.replace(B, 'keyboard = ["candidates",', 'keyboard = ["engine", "candidates",')
        self.assertClean()
        self.assertTrue(any("keyboard" in n for n in self.report().notes), self.report().notes)

    def test_lowering_a_limit_with_product_change_passes(self):
        self.rewrite(r'(name = "MsimeInputService".*?)max_lines = \d+', r"\g<1>max_lines = 39")
        path = JAVA + "core/MsimeInputService.kt"
        self.write(path, self.read(path).replace("\n\n", "\n", 1))
        self.append(TEST_FILE, "\nstatic void extra() { CHECK(true); }\n")
        self.assertClean()


class SettingsRatchetTest(RealRepoTest):
    def publish(self):
        self.generate()
        self.append(TEST_FILE, "\nstatic void extra() { CHECK(true); }\n")

    def test_storage_key_renamed(self):
        self.replace(THEME, 'storage = "keyboard_theme"', 'storage = "keyboard_skin"')
        self.publish()
        self.assertBlocked("settings-ratchet", "keyboard_theme")

    def test_contract_file_removed(self):
        self.remove(THEME)
        self.publish()
        self.assertBlocked("settings-ratchet", "keyboard_theme")

    def test_default_changed(self):
        self.replace(THEME, 'default = 6\nmin = 0\nmax = 24', 'default = 7\nmin = 0\nmax = 24')
        self.publish()
        self.assertBlocked("settings-ratchet", "key_radius")

    def test_enum_values_reordered_or_removed(self):
        self.replace(THEME, '["auto", "material_light", "material_dark",', '["auto", "material_dark", "material_light",')
        self.publish()
        self.assertBlocked("settings-ratchet", "keyboard_theme")

    def test_stored_as_changed(self):
        self.replace("contracts/settings/language_mode.toml", 'stored_as = "bool"', 'stored_as = "int"')
        self.publish()
        self.assertBlocked("settings-ratchet", "japanese_mode")

    def test_enum_value_appended_passes(self):
        self.replace(THEME, '"transparent_dark"]', '"transparent_dark", "paper"]')
        self.publish()
        self.assertClean()

    def test_migration_without_test_is_blocked(self):
        self.replace(THEME, 'storage = "keyboard_theme"', 'storage = "keyboard_skin"\nmigrated_from = "keyboard_theme"')
        self.publish()
        self.assertBlocked("settings-ratchet", "迁移测试")

    def test_declared_migration_with_test_passes(self):
        self.replace(THEME, 'storage = "keyboard_theme"', 'storage = "keyboard_skin"\nmigrated_from = "keyboard_theme"')
        self.generate()
        self.write("app/src/test/kotlin/app/msime/android/settings/ThemeMigrationTest.kt",
                   'package app.msime.android.settings\n\nimport org.junit.Assert.assertEquals\n\n'
                   'class ThemeMigrationTest {\n    fun old() = assertEquals("keyboard_theme", "keyboard_theme")\n}\n')
        self.assertClean()


if __name__ == "__main__":
    unittest.main()
