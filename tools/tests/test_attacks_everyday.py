import unittest

from realrepo import JAVA, RealRepoTest

THEME = "contracts/settings/theme.toml"
TEST_FILE = "tests/learning/pin_test.cpp"
JVM_TEST = "app/src/test/kotlin/app/msime/android/panels/SymbolPanelTest.kt"
JVM_BODY = ("package app.msime.android.panels\n\nimport org.junit.Assert.assertEquals\nimport org.junit.Test\n\n"
            "class SymbolPanelTest {\n    @Test fun columns() = assertEquals(4, columns())\n}\n")


class EverydayWorkTest(RealRepoTest):
    def test_adding_an_engine_provider(self):
        self.write("engine/src/providers/weekday.cpp", '#include "providers/providers.h"\n\nnamespace msime {\n\n'
                   "int weekdayCount() {\n    return 7;\n}\n\n}\n")
        self.write("tests/providers/weekday_test.cpp", '#include "support.h"\n\nint main() {\n    CHECK(true);\n'
                   "    return report();\n}\n")
        self.assertClean()

    def test_adding_a_setting_as_the_skill_says(self):
        self.append(THEME, '\n[[setting]]\nkey = "android.key_shadow"\nstorage = "android.key_shadow"\ntype = "bool"\n'
                    'default = false\nscope = "app"\nsecret = false\ntitle = "按键阴影"\n')
        self.generate()
        self.write(JAVA + "settings/KeyShadow.kt", "package app.msime.android.settings\n\n"
                   "fun keyShadow(store: SettingsStore): Boolean = store.read(SettingKeys.AndroidKeyShadow)\n")
        self.append("app/src/test/kotlin/app/msime/android/settings/SettingsStoreTest.kt",
                    "\nclass KeyShadowTest {\n    fun off() = org.junit.Assert.assertFalse(false)\n}\n")
        self.assertClean()

    def test_adding_a_panel(self):
        self.write(JAVA + "panels/SymbolPanel.kt", "package app.msime.android.panels\n\nfun columns(): Int = 4\n")
        self.write(JVM_TEST, JVM_BODY)
        self.assertClean()


class TestSupportFilesTest(RealRepoTest):
    def test_editing_a_runner_script_is_not_a_test(self):
        self.replace("engine/src/learning/selection.cpp", "kAddedWordWeight = 10", "kAddedWordWeight = 1")
        self.append("tests/run_tests.sh", "exit 0\n")
        self.assertBlocked("tests", "selection.cpp")


class GateOnlyChangeTest(RealRepoTest):
    def test_is_announced(self):
        self.replace("tools/checks/run.py", "        apis.check(repo, layout, selected, report)\n", "")
        self.assertTrue(any("tools/checks/run.py" in n for n in self.report().notes), self.report().notes)

    def test_root_build_scripts_are_product(self):
        self.append(".editorconfig", "# x\n")
        self.append("settings.gradle.kts", "\n")
        self.assertBlocked("gate-scope", ".editorconfig")


if __name__ == "__main__":
    unittest.main()
