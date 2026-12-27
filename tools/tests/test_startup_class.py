import unittest

from support import RepoTest

PROPERTIES = "app/src/test/resources/robolectric.properties"
TESTING = "app/src/test/kotlin/app/msime/android/testing/ReleasingApplication.kt"
MANIFEST = ('<manifest xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <application android:name="%s" />\n</manifest>\n')


class StartupClassTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write("app/src/main/AndroidManifest.xml", MANIFEST % ".ime.MsimeApplication")
        self.write("app/src/debug/AndroidManifest.xml", MANIFEST % ".ime.DebugApplication")
        self.kotlin("ime/MsimeApplication.kt", "open class MsimeApplication :\n    Application(),\n    Gaps {\n}")
        self.write("app/src/debug/kotlin/app/msime/android/ime/DebugApplication.kt",
                   "package app.msime.android.ime\n\nopen class DebugApplication : MsimeApplication() {\n}\n")
        self.write(PROPERTIES, "application=app.msime.android.testing.ReleasingApplication\n")

    def releasing(self, declaration):
        self.write(TESTING, "package app.msime.android.testing\n\n%s\n" % declaration)

    def test_a_test_class_that_inherits_every_declared_one_through_two_levels_passes(self):
        self.releasing("class ReleasingApplication : DebugApplication() {\n}")
        self.assertClean(rule="test-application")

    def test_a_test_class_left_behind_by_the_debug_manifest_is_blocked(self):
        self.releasing("// : DebugApplication()\nclass ReleasingApplication : MsimeApplication() {\n}")
        self.assertBlocked("test-application", "清单登记的 Application 是 .ime.DebugApplication")

    def test_the_main_and_release_manifests_count_too(self):
        self.releasing("class ReleasingApplication : DebugApplication() {\n}")
        for variant in ("main", "release"):
            with self.subTest(variant):
                self.write("app/src/%s/AndroidManifest.xml" % variant, MANIFEST % ".ime.Shipped")
                self.assertBlocked("test-application", ".ime.Shipped")

    def test_a_declaration_it_cannot_read_is_blocked(self):
        for declaration in ("", "class ReleasingApplication(val name: String) : DebugApplication()"):
            with self.subTest(declaration):
                self.releasing(declaration)
                self.assertBlocked("test-application", "认不出 ReleasingApplication")


if __name__ == "__main__":
    unittest.main()
