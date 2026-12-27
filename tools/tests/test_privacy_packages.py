import unittest

from support import JAVA, RepoTest, run_checks

FUNCTION_ENTRY = """\
[[exempt]]
file = "upgrade/Copy"
functions = ["copy"]
why = "旧版已经存下的数据"
"""


def package_entry(package, why="搬旧版数据，不是输入框里打的内容"):
    return '[[exempt_package]]\npackage = "%s"\nwhy = "%s"\n' % (package, why)


WRITER = "class Copy {\n    fun copy(target: File) {\n        target.writeText(\"\")\n    }\n}"


class PrivacyPackageTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.kotlin("privacy/PrivacyGate.kt", "class PrivacyGate")
        self.kotlin("upgrade/Copy.kt", WRITER)
        self.register(package_entry("upgrade"))

    def register(self, *entries):
        self.write("contracts/privacy.toml", "\n".join(entries))

    def allow(self, package, use):
        path = "contracts/boundaries.toml"
        with open("%s/%s" % (self.root, path), encoding="utf-8") as handle:
            text = handle.read()
        declared = "\n%s = [" % package
        self.assertIn(declared, text)
        self.write(path, text.replace(declared, '%s"%s", ' % (declared, use), 1))

    def list_package(self, package):
        path = "contracts/boundaries.toml"
        with open("%s/%s" % (self.root, path), encoding="utf-8") as handle:
            text = handle.read()
        declared = "never_receives_typed_input = ["
        self.assertIn(declared, text)
        self.write(path, text.replace(declared, '%s"%s", ' % (declared, package), 1))

    def assertRefused(self, needle, writer="copy 会写盘"):
        self.assertBlocked("privacy", needle)
        self.assertBlocked("privacy", writer)

    def test_a_registered_package_needs_no_entry_per_function(self):
        self.assertClean()

    def test_a_package_that_is_not_registered_still_registers_each_function(self):
        self.kotlin("skin/Copy.kt", WRITER)
        self.assertBlocked("privacy", "copy 会写盘")

    def test_a_folder_without_its_own_registration_belongs_to_the_package(self):
        self.kotlin("upgrade/sub/Copy.kt", WRITER)
        self.assertClean()

    def test_a_registered_sub_package_is_not_covered(self):
        self.list_package("settings")
        self.register(package_entry("upgrade"), package_entry("settings"))
        self.kotlin("settings/ui/Copy.kt", WRITER)
        self.assertBlocked("privacy", "copy 会写盘")

    def test_writes_outside_methods_are_covered_too(self):
        self.kotlin("upgrade/Ready.kt", "val ready = File(\"x\").writeText(\"\")")
        self.assertClean()

    def test_a_package_allowed_to_use_ime_loses_the_registration(self):
        self.allow("upgrade", "ime")
        self.assertRefused("upgrade 能引用 ime")

    def test_a_package_that_reaches_ime_through_another_loses_it(self):
        self.allow("upgrade", "neural")
        self.assertRefused("upgrade 能引用 ime")

    def test_a_legacy_exception_letting_one_file_use_ime_loses_it(self):
        path = "%s/contracts/boundaries.toml" % self.root
        with open(path, "a", encoding="utf-8") as handle:
            handle.write('\n[[legacy.dependency]]\nfile = "upgrade/Copy"\nuses = "ime"\n')
        self.assertRefused("upgrade 能引用 ime")

    def test_a_package_outside_the_list_cannot_be_registered(self):
        for package, path in (("data", "data/Copy.kt"), ("settings", "settings/Copy.kt"),
                              ("upgrades", "upgrades/Copy.kt")):
            with self.subTest(package):
                self.kotlin(path, WRITER)
                self.register(package_entry("upgrade"), package_entry(package))
                self.assertRefused("%s 不在 android.never_receives_typed_input 里" % package)

    def test_a_listed_package_that_reaches_ime_is_still_refused(self):
        self.list_package("neural")
        self.kotlin("neural/Copy.kt", WRITER)
        self.register(package_entry("upgrade"), package_entry("neural"))
        self.assertRefused("neural 能引用 ime")

    def test_a_reason_is_required(self):
        self.register(package_entry("upgrade", why=" "))
        self.assertRefused("没写理由")

    def test_the_other_privacy_rules_still_apply_in_a_registered_package(self):
        self.kotlin("upgrade/Own.kt", "fun gate() = PrivacyGate()")
        self.assertBlocked("privacy", "另建一个 PrivacyGate")

    def test_a_registered_package_cannot_write_to_a_log(self):
        for body in ("import android.util.Log\n\nfun note(old: String) = Log.d(\"a\", old)",
                     "fun note(old: String) = android.util.Log.d(\"a\", old)",
                     "import android.util.*\n\nfun note(old: String) = Unit",
                     "import app.msime.android.data.diagnostics.DiagnosticLog\n\nfun note(log: DiagnosticLog) = Unit",
                     "fun note(log: app.msime.android.data.diagnostics.Logs) = Unit"):
            with self.subTest(body):
                self.write(JAVA + "upgrade/Note.kt", "package app.msime.android.upgrade\n\n" + body + "\n")
                self.assertBlocked("privacy", "日志")

    def test_a_package_registered_function_by_function_may_log(self):
        self.kotlin("data/Note.kt", "fun note() = android.util.Log.d(\"a\", \"b\")")
        self.assertClean()

    def test_naming_a_log_in_a_comment_is_not_using_it(self):
        self.kotlin("upgrade/Note.kt", "// android.util.Log\nfun note() = Unit")
        self.assertClean()

    def test_entries_per_function_left_beside_it_are_pointed_out(self):
        self.register(package_entry("upgrade"), FUNCTION_ENTRY)
        report = run_checks(self.root)
        self.assertEqual([], [str(f) for f in report.findings])
        self.assertTrue(any("整包已登记" in note and "upgrade/Copy" in note for note in report.notes), report.notes)

    def test_listing_another_package_together_with_product_code_is_blocked(self):
        self.commit_base()
        self.list_package("data")
        self.kotlin("upgrade/More.kt", "class More")
        self.assertBlocked("ratchet", "never_receives_typed_input 新增 data", base="base")

    def test_listing_another_package_on_its_own_is_only_noted(self):
        self.commit_base()
        self.list_package("data")
        report = run_checks(self.root, base="base")
        self.assertEqual([], [str(f) for f in report.findings])
        self.assertTrue(any("never_receives_typed_input 新增 data" in note for note in report.notes), report.notes)


if __name__ == "__main__":
    unittest.main()
