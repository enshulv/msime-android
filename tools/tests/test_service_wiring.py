import os
import unittest

from support import JAVA, RepoTest

SERVICE = "core/MsimeInputService.kt"
DISPATCH = JAVA + "ime/KeyDispatch.kt"


class ServiceWiringTest(RepoTest):
    def service(self, body, imports=()):
        self.kotlin(SERVICE, body, imports)

    def test_callbacks_and_registration_are_allowed(self):
        self.service("class MsimeInputService {\n    fun onCreate() {\n        features.add(Feature(settings))\n    }\n}",
                     ["app.msime.android.keyboard.KeyAction"])
        self.assertClean(rule="service-wiring")

    def test_a_key_action_branch_is_blocked(self):
        self.service("fun onKey(key: Key) = when (key) {\n    KeyAction.Enter -> enter()\n}")
        self.assertBlocked("service-wiring", "按键动作")

    def test_reading_a_setting_is_blocked(self):
        self.service("fun limit() = settings.clipboardLimit()")
        self.assertBlocked("service-wiring", "读设置")

    def test_a_setting_key_is_blocked(self):
        self.service("fun key() = SettingKeys.AndroidFullWidth")
        self.assertBlocked("service-wiring", "读设置")

    def test_a_dictionary_file_is_blocked(self):
        self.service('val words = "words.msd"')
        self.assertBlocked("service-wiring", "词库")

    def test_a_dictionary_loader_in_a_split_off_service_file_is_blocked(self):
        self.write(JAVA + "core/MsimeInputServiceLoading.kt", "fun load() = BundledDictionaries.open()\n")
        self.assertBlocked("service-wiring", "词库")

    def test_removing_the_key_dispatch_module_is_blocked(self):
        os.remove(os.path.join(self.root, DISPATCH))
        self.assertBlocked("service-wiring", "按键分派模块不在了")

    def test_renaming_the_key_dispatch_module_is_blocked(self):
        os.rename(os.path.join(self.root, DISPATCH), os.path.join(self.root, JAVA + "ime/Keys.kt"))
        self.assertBlocked("service-wiring", "按键分派模块不在了")


if __name__ == "__main__":
    unittest.main()
