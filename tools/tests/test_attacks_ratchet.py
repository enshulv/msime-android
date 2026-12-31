import contextlib
import re
import unittest
from unittest import mock

from realrepo import JAVA, RealRepoTest

from checks import releases  # noqa: E402
from checks import repo as git_access  # noqa: E402

B = "contracts/boundaries.toml"
THEME = "contracts/settings/theme.toml"
LANGUAGE = "contracts/settings/language_mode.toml"
TEST_FILE = "tests/learning/pin_test.cpp"
BLOAT = "\nnamespace {\nint bloat(int v) {\n" + "    v += 1;\n" * 200 + "    return v;\n}\n}\n"


def failing_git(rejects):
    real = git_access.git

    def git(root, *args):
        if rejects(args):
            raise git_access.GitError("broken")
        return real(root, *args)

    @contextlib.contextmanager
    def patched():
        with mock.patch.object(git_access, "git", git), mock.patch.object(releases, "git", git):
            yield

    return patched()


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


class PublishedSettingRestoreTest(RealRepoTest):
    def tearDown(self):
        for tag in self.git("tag", "--list").decode().split():
            self.git("tag", "-d", tag)
        super().tearDown()

    def commit(self, message="chore: change"):
        self.git("add", "-A")
        self.git("commit", "-q", "-m", message, "--allow-empty")

    def radius(self, old, new):
        self.replace(THEME, "default = %d\nmin = 0\nmax = 24" % old, "default = %d\nmin = 0\nmax = 24" % new)
        self.generate()

    def radius_type(self, old, new):
        self.replace(THEME, 'type = "%s"\ndefault = 6\nmin = 0' % old, 'type = "%s"\ndefault = 6\nmin = 0' % new)
        self.generate()

    def break_radius(self, tag="preview-1"):
        self.git("tag", tag)
        self.radius(6, 7)
        self.commit()

    def change_tests(self):
        self.append(TEST_FILE, "\nstatic void extra() { CHECK(true); }\n")

    def assertRestored(self):
        self.change_tests()
        self.assertClean(base="HEAD")

    def assertStillBlocked(self, needle="key_radius"):
        self.change_tests()
        self.assertBlocked("settings-ratchet", needle, base="HEAD")

    def test_restoring_the_published_default_passes_and_names_the_release(self):
        self.break_radius()
        self.radius(7, 6)
        self.assertRestored()
        notes = self.report("HEAD").notes
        self.assertTrue(any("key_radius" in n and "preview-1" in n for n in notes), notes)

    def test_annotated_version_tag_counts_as_a_release(self):
        self.git("tag", "-a", "-m", "release", "v1.2.0-rc1")
        self.radius(6, 7)
        self.commit()
        self.radius(7, 6)
        self.assertRestored()

    def test_restoring_the_published_type_passes(self):
        self.git("tag", "preview-1")
        self.radius_type("int", "long")
        self.commit()
        self.radius_type("long", "int")
        self.assertRestored()

    def test_restoring_an_enum_to_the_published_string_passes(self):
        published = ('\n[[setting]]\nkey = "android.font_name"\nstorage = "font_name"\ntype = "string"\n'
                     'default = "system"\nscope = "app"\nsecret = false\ntitle = "字体"\n')
        self.append(THEME, published)
        self.generate()
        self.commit()
        self.git("tag", "preview-1")
        self.replace(THEME, 'type = "string"\n', 'type = "enum"\nvalues = ["system", "serif"]\n')
        self.generate()
        self.commit()
        self.replace(THEME, 'type = "enum"\nvalues = ["system", "serif"]\n', 'type = "string"\n')
        self.generate()
        self.assertRestored()

    def test_third_value_is_blocked(self):
        self.break_radius()
        self.radius(7, 8)
        self.assertStillBlocked()

    def test_without_any_tag_is_blocked(self):
        self.radius(6, 7)
        self.commit()
        self.radius(7, 6)
        self.assertStillBlocked()

    def test_other_tags_are_not_releases(self):
        for tag in ("resources-v1", "preview-1-rc", "preview-", "backup/preview-1", "version-1", "xv1"):
            self.git("tag", tag)
        self.radius(6, 7)
        self.commit()
        self.radius(7, 6)
        self.assertStillBlocked()

    def test_release_that_is_not_an_ancestor_of_the_base_is_blocked(self):
        self.radius(6, 8)
        self.commit()
        self.git("checkout", "-q", "-b", "side")
        self.append(TEST_FILE, "\nstatic void side() { CHECK(true); }\n")
        self.commit()
        self.git("tag", "preview-1")
        self.git("checkout", "-q", "main")
        self.git("branch", "-q", "-D", "side")
        self.radius(8, 7)
        self.commit()
        self.radius(7, 8)
        self.assertStillBlocked()

    def test_only_the_release_nearest_to_the_base_counts(self):
        self.git("tag", "preview-9")
        self.radius(6, 8)
        self.commit()
        self.git("tag", "preview-10")
        self.radius(8, 7)
        self.commit()
        self.radius(7, 6)
        self.assertStillBlocked()
        self.radius(6, 8)
        self.assertClean(base="HEAD")

    def test_equally_near_releases_that_disagree_are_blocked(self):
        self.git("checkout", "-q", "-b", "side")
        self.append(TEST_FILE, "\nstatic void side() { CHECK(true); }\n")
        self.commit()
        self.git("tag", "preview-2")
        self.git("checkout", "-q", "main")
        self.radius(6, 8)
        self.commit()
        self.git("tag", "preview-1")
        self.git("merge", "-q", "--no-ff", "-m", "chore: merge", "side")
        self.git("branch", "-q", "-D", "side")
        self.radius(8, 7)
        self.commit()
        for old, new in ((7, 6), (6, 8)):
            self.radius(old, new)
            self.assertStillBlocked()

    def test_setting_that_the_release_does_not_have_is_blocked(self):
        self.replace(THEME, 'storage = "key_radius"', 'storage = "old_radius"')
        self.generate()
        self.commit()
        self.git("tag", "preview-1")
        self.replace(THEME, 'storage = "old_radius"', 'storage = "key_radius"')
        self.radius(6, 7)
        self.commit()
        self.radius(7, 6)
        self.assertStillBlocked()

    def test_release_without_any_setting_is_blocked(self):
        theme, language = self.read(THEME), self.read(LANGUAGE)
        self.remove(THEME)
        self.remove(LANGUAGE)
        self.commit()
        self.git("tag", "preview-1")
        self.write(THEME, theme)
        self.write(LANGUAGE, language)
        self.radius(6, 7)
        self.commit()
        self.radius(7, 6)
        self.assertStillBlocked()

    def test_release_with_an_unparsable_contract_is_blocked(self):
        language = self.read(LANGUAGE)
        self.write(LANGUAGE, language + "\n[[setting\n")
        self.commit()
        self.git("tag", "preview-1")
        self.write(LANGUAGE, language)
        self.radius(6, 7)
        self.commit()
        self.radius(7, 6)
        self.assertStillBlocked()

    def test_git_failing_while_looking_for_the_release_is_blocked(self):
        self.break_radius()
        self.radius(7, 6)
        self.change_tests()
        for command in ("for-each-ref", "rev-list"):
            with self.subTest(command), failing_git(lambda args: args[0] == command):
                self.assertBlocked("settings-ratchet", "key_radius", base="HEAD")

    def test_git_failing_to_read_one_file_of_the_release_is_blocked(self):
        self.break_radius()
        release = self.git("rev-parse", "preview-1").decode().strip()
        self.radius(7, 6)
        self.change_tests()
        with failing_git(lambda args: args[0] == "show" and args[1] == "%s:%s" % (release, LANGUAGE)):
            self.assertBlocked("settings-ratchet", "key_radius", base="HEAD")

    def test_removed_storage_key_is_blocked(self):
        self.break_radius()
        self.replace(THEME, 'storage = "key_radius"', 'storage = "corner"')
        self.generate()
        self.assertStillBlocked()

    def test_restored_default_does_not_excuse_a_changed_stored_as(self):
        self.git("tag", "preview-1")
        self.replace(LANGUAGE, 'default = "chinese"\nvalues = ["chinese", "japanese"]',
                     'default = "japanese"\nvalues = ["chinese", "japanese"]')
        self.generate()
        self.commit()
        self.replace(LANGUAGE, 'default = "japanese"\nvalues = ["chinese", "japanese"]',
                     'default = "chinese"\nvalues = ["chinese", "japanese"]')
        self.replace(LANGUAGE, 'stored_as = "bool"', 'stored_as = "int"')
        self.generate()
        self.assertStillBlocked("stored_as")

    def test_restored_default_does_not_excuse_a_removed_enum_value(self):
        self.git("tag", "preview-1")
        self.replace(THEME, 'default = "auto"', 'default = "material_dark"')
        self.generate()
        self.commit()
        self.replace(THEME, 'default = "material_dark"', 'default = "auto"')
        self.replace(THEME, ', "transparent_dark"]', "]")
        self.generate()
        self.assertStillBlocked("keyboard_theme")


if __name__ == "__main__":
    unittest.main()
