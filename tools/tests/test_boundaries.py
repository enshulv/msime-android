import unittest

from project import BOUNDARIES
from support import JAVA, RepoTest, run_checks

SERVICE = "app/src/main/java/app/msime/android/core/MsimeInputService.kt"


class DependencyTest(RepoTest):
    def test_view_importing_engine_is_blocked(self):
        self.kotlin("panels/EmojiPanel.kt", imports=["app.msime.android.engine.Engine"])
        self.assertBlocked("dependency", "panels/EmojiPanel.kt")

    def test_qualified_reference_without_import_is_blocked(self):
        self.kotlin("keyboard/Key.kt", "val e: app.msime.android.engine.Engine? = null")
        self.assertBlocked("dependency", "engine")

    def test_a_registered_subpackage_has_its_own_rules_and_its_parent_may_not_use_it(self):
        self.write("contracts/boundaries.toml",
                   BOUNDARIES.replace('\nsettings = ["theme"]\n', '\nsettings = []\n"settings/ui" = ["settings", "theme"]\n'))
        page = "package app.msime.android.settings.ui\n\nimport app.msime.android.theme.Ui\n\nclass Page(val look: Ui)\n"
        self.write(JAVA + "settings/ui/Page.kt", page)
        self.assertClean(base=None)
        self.write(JAVA + "settings/Store.kt",
                   "package app.msime.android.settings\n\nimport app.msime.android.settings.ui.Page\n\nclass Store(val page: Page)\n")
        self.assertBlocked("dependency", "settings 引用了 settings/ui", base=None)

    def test_a_legacy_file_acting_as_a_subpackage_follows_its_rules(self):
        self.write("contracts/boundaries.toml",
                   BOUNDARIES.replace('\nsettings = ["theme"]\n', '\nsettings = []\n"settings/ui" = ["settings", "theme"]\n').replace("android_files_max = 1", "android_files_max = 2")
                   + '\n[[legacy.android_file]]\nfile = "settings/Screen"\nacts_as = "settings/ui"\n')
        self.write(JAVA + "settings/Screen.kt",
                   "package app.msime.android.settings\n\nimport app.msime.android.theme.Ui\n\nclass Screen(val look: Ui)\n")
        self.assertClean(base=None)
        self.write(JAVA + "settings/Store.kt",
                   "package app.msime.android.settings\n\nimport app.msime.android.settings.Screen\n\nclass Store(val screen: Screen)\n")
        self.assertBlocked("dependency", "settings 引用了 settings/ui", base=None)

    def test_removing_a_registration_whose_files_remain_is_listed_as_loosening(self):
        split = (BOUNDARIES.replace('\nsettings = ["theme"]\n', '\nsettings = []\n"settings/ui" = ["settings", "theme"]\n')
                 .replace("android_files_max = 1", "android_files_max = 2")
                 + '\n[[legacy.android_file]]\nfile = "settings/Screen"\nacts_as = "settings/ui"\n')
        self.write("contracts/boundaries.toml", split)
        self.write(JAVA + "settings/Screen.kt", "package app.msime.android.settings\n\nclass Screen\n")
        self.write(JAVA + "settings/ui/Page.kt", "package app.msime.android.settings.ui\n\nclass Page\n")
        self.commit_base()
        self.write("contracts/boundaries.toml", BOUNDARIES)
        report = run_checks(self.root, base="base")
        notes = "\n".join([str(f) for f in report.findings] + report.notes)
        self.assertIn("删掉了子包登记 settings/ui", notes)
        self.assertIn("删掉了 legacy.android_file 里还在的 settings/Screen", notes)

    def test_services_may_not_use_each_other(self):
        self.kotlin("services/cloud/Cloud.kt", imports=["app.msime.android.services.ai.Ai"])
        self.assertBlocked("dependency", "services.ai")

    def test_engine_lower_layer_may_not_include_higher(self):
        self.write("engine/src/providers/emoji.cpp", '#include "msime/session.h"\n')
        self.assertBlocked("dependency", "session")

    def test_engine_may_not_include_android_headers(self):
        self.write("engine/src/session.cpp", "#include <android/log.h>\n")
        self.assertBlocked("dependency", "android/log.h")


class PlaintextSecretTest(RepoTest):
    def blocked(self, body, name, imports=()):
        self.kotlin("services/ai/Providers.kt", body, imports)
        self.assertBlocked("api", name)

    def test_reading_with_a_provider_id_is_blocked(self):
        self.blocked("fun f() = credentials.revealForTransport(tokenId(id), o)", "revealForTransport")

    def test_reading_with_a_setting_key_is_blocked(self):
        self.blocked("fun f() = credentials.revealForTransport(SecretKeys.VoiceInputAsrAppKey.KEY, o)",
                     "revealForTransport")

    def test_reading_inside_a_lambda_is_blocked(self):
        self.blocked("val secret = { key: String -> credentials.revealForTransport(key, o) }", "revealForTransport")

    def test_passing_the_entry_as_a_method_reference_is_blocked(self):
        self.blocked("val secret: (String, String) -> Any = credentials::revealForTransport", "revealForTransport")

    def test_reaching_the_entry_through_the_vault_is_blocked(self):
        self.blocked("fun f(vault: CredentialVault) = vault.transportSecrets", "transportSecrets")

    def test_importing_the_store_under_another_name_is_blocked(self):
        self.blocked("fun f() = Shelf.directory(context)", "CredentialStore",
                     imports=("app.msime.android.credentials.CredentialStore as Shelf",))

    def test_decrypting_the_files_by_hand_is_blocked(self):
        self.blocked("fun f(bytes: ByteArray) = KeystoreCipher().open(bytes, bytes)", "KeystoreCipher")

    def test_reading_inside_a_string_template_is_blocked(self):
        self.blocked('fun f() = "${credentials.revealForTransport(id, o)}"', "revealForTransport")

    def test_editor_and_opaque_vault_are_allowed(self):
        self.kotlin("services/ai/Providers.kt",
                    "// revealForTransport\n"
                    "class P(private val editor: CredentialEditor, val vault: CredentialVault) {\n"
                    "    fun release(id: String) = editor.clear(id)\n}")
        self.assertClean()

    def test_request_layer_and_store_may_use_the_entry(self):
        self.kotlin("net/Secrets.kt", "fun f(s: TransportSecrets) = s.revealForTransport(a, b)")
        self.kotlin("credentials/CredentialStore.kt", "class CredentialStore : TransportSecrets")
        self.assertClean()


class NativeGraphicsTest(RepoTest):
    TEST = "app/src/test/kotlin/app/msime/android/ProbeTest.kt"

    def test_the_annotation_in_a_unit_test_is_blocked(self):
        self.write(self.TEST, "@GraphicsMode(GraphicsMode.Mode.NATIVE)\nclass ProbeTest\n")
        self.assertBlocked("api", "NATIVE")

    def test_the_tests_that_only_measure_text_may_use_it(self):
        for name in ("EnglishPanelWidthTest", "CandidateLargeFontTest"):
            self.write("app/src/test/kotlin/app/msime/android/keyboard/%s.kt" % name,
                       "package app.msime.android.keyboard\n\n@GraphicsMode(GraphicsMode.Mode.NATIVE)\nclass %s\n" % name)
        self.assertClean()

    def test_an_imported_mode_is_blocked(self):
        self.write(self.TEST, "import org.robolectric.annotation.GraphicsMode.Mode.NATIVE\n\n"
                              "@GraphicsMode(NATIVE)\nclass ProbeTest\n")
        self.assertBlocked("api", "NATIVE")

    def test_the_project_wide_property_is_blocked(self):
        self.write("app/src/test/resources/robolectric.properties", "graphicsMode=NATIVE\n")
        self.assertBlocked("api", "NATIVE")

    def test_the_other_mode_and_comments_pass(self):
        self.write(self.TEST, "package app.msime.android\n\n// GraphicsMode.Mode.NATIVE\n@GraphicsMode(GraphicsMode.Mode.LEGACY)\nclass ProbeTest\n")
        self.write("app/src/test/resources/robolectric.properties", "# graphicsMode=NATIVE\n")
        self.assertClean()


class ForbiddenApiTest(RepoTest):

    def test_legacy_write_count_may_not_grow(self):
        body = "val ic: InputConnection? = null\n" + "fun f() { ic?.commitText(\"a\", 1) }\n" * 60
        self.write(SERVICE, body)
        self.assertBlocked("api", "上限")

    def test_shared_preferences_outside_settings_is_blocked(self):
        self.kotlin("panels/RecentPanel.kt", "fun f(c: Context) = c.getSharedPreferences(\"x\", 0)")
        self.assertBlocked("api", "getSharedPreferences")

    def test_the_test_editor_page_may_host_a_web_view_and_nothing_else_of_the_network(self):
        page = "app/src/debug/kotlin/app/msime/android/e2e/Page.kt"
        self.write(page, "package app.msime.android.e2e\nimport android.webkit.WebView\n")
        self.assertClean()
        self.write(page, "package app.msime.android.e2e\nimport java.net.HttpURLConnection\n")
        self.assertBlocked("api", "HttpURLConnection")

    def test_a_web_view_in_the_product_is_still_networking(self):
        self.kotlin("e2e/Page.kt", "import android.webkit.WebView")
        self.assertBlocked("api", "WebView")

    def test_engine_networking_is_blocked(self):
        self.write("engine/src/providers/cloud.cpp", "#include <sys/socket.h>\n")
        self.assertBlocked("api", "sys/socket.h")

    def test_external_function_outside_engine_is_blocked(self):
        self.kotlin("data/Stats.kt", "private external fun nativeCount(): Int")
        self.assertBlocked("api", "external")


class GrowthTest(RepoTest):
    def test_unregistered_engine_module_is_blocked(self):
        self.write("engine/src/helpers/a.cpp", "int a;\n")
        self.assertBlocked("growth", "helpers")

    def test_unregistered_android_package_is_blocked(self):
        self.kotlin("utils/Helpers.kt")
        self.assertBlocked("growth", "utils")

    def test_session_over_line_limit_is_blocked(self):
        self.write("engine/src/session.cpp", "int a;\n" * 3000)
        self.assertBlocked("growth", "Session")

    def test_session_split_across_directory_counts_together(self):
        self.write("engine/src/session.cpp", "int a;\n" * 400)
        self.write("engine/src/session/more.cpp", "int a;\n" * 400)
        self.assertBlocked("growth", "Session")


class LanguageTest(RepoTest):
    def test_new_java_file_is_blocked(self):
        self.write(JAVA + "panels/New.java", "class New {}\n")
        self.assertBlocked("language", "New.java")

    def test_rust_is_blocked(self):
        self.write("engine/Cargo.toml", "[package]\n")
        self.write("tools/x.rs", "fn main() {}\n")
        self.assertEqual(2, len(self.findings("language")))


if __name__ == "__main__":
    unittest.main()
