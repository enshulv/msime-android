import unittest

from support import RepoTest

GUIDES = "engine/include/msime/types/mode_guide.h"
ORDER = "engine/src/modes/mode_order.def"
APP = "app/src/main/java/app/msime/android/ime/QuickMode.kt"
MODE = "engine/src/modes/emoji_mode.cpp"


class ModeListTest(RepoTest):
    def mode(self, letters="E", entries="E", listed="emoji"):
        self.write(GUIDES, "".join("    G%d = '%s',\n" % pair for pair in enumerate(letters)))
        self.write(APP, "".join("    ENTRY(\n        '%s',\n    ),\n" % letter for letter in entries))
        self.write(ORDER, "MSIME_MODE(%s)\n" % listed)
        self.write(MODE, "class EmojiMode : public LocalMode {};\nauto make_emoji_mode() {}\n")

    def test_a_described_and_listed_mode_is_allowed(self):
        self.mode()
        self.assertClean(rule="mode-list")

    def test_an_engine_mode_without_an_app_description_is_blocked(self):
        self.mode(letters="EQ")
        self.assertBlocked("mode-list", "QuickMode.kt")

    def test_a_description_without_an_engine_mode_is_blocked(self):
        self.mode(entries="EQ")
        self.assertBlocked("mode-list", "mode_guide.h")

    def test_a_letter_used_twice_is_blocked(self):
        self.mode(letters="EE")
        self.assertBlocked("mode-list", "同一个引导字母")

    def test_a_mode_left_out_of_the_order_file_is_blocked(self):
        self.mode(listed="symbol")
        self.assertBlocked("mode-list", "emoji_mode.cpp")


if __name__ == "__main__":
    unittest.main()
