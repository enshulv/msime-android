import unittest

from realrepo import RealRepoTest

THEME = "contracts/settings/theme.toml"


class SettingTableTest(RealRepoTest):
    def test_a_changed_default_without_a_regenerated_table_is_blocked(self):
        self.write("docs/features/theme.md", "# 主题\n\n| 键 |\n|---|\n| `android.key_radius` |\n")
        self.generate()
        self.assertIn("| `android.key_radius` | 6 | 0 到 24 | 按键圆角（dp） | [theme](features/theme.md) |",
                      self.read("docs/settings.md"))
        self.replace(THEME, "default = 6", "default = 8")
        self.assertBlocked("settings", "docs/settings.md")
        self.generate()
        self.assertIn("| `android.key_radius` | 8 |", self.read("docs/settings.md"))


if __name__ == "__main__":
    unittest.main()
