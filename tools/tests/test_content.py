import hashlib
import unittest

from support import RepoTest, run_checks

ASSET = "app/src/main/assets/dict/a.tsv"
FONT = "app/src/main/res/font/a.ttf"


def entry(path, data, license_name="OFL-1.1"):
    return '[[asset]]\npath = "%s"\nsha256 = "%s"\nsource = "README.md"\nlicense = "%s"\n' % (
        path, hashlib.sha256(data).hexdigest(), license_name)


class AssetTest(RepoTest):
    def test_registered_asset_passes(self):
        self.write(ASSET, b"a\tb\n")
        self.write("contracts/assets.toml", "max_unknown = 0\n" + entry(ASSET, b"a\tb\n"))
        self.assertClean()

    def test_unregistered_font_is_blocked(self):
        self.write(FONT, b"font")
        self.assertBlocked("asset", "a.ttf")

    def test_changed_content_is_blocked(self):
        self.write(ASSET, b"changed")
        self.write("contracts/assets.toml", "max_unknown = 0\n" + entry(ASSET, b"original"))
        self.assertBlocked("asset", "SHA256")

    def test_entry_without_file_is_blocked(self):
        self.write("contracts/assets.toml", "max_unknown = 0\n" + entry(ASSET, b"x"))
        self.assertBlocked("asset", "不存在")

    def test_missing_license_is_blocked(self):
        self.write(ASSET, b"x")
        self.write("contracts/assets.toml", "max_unknown = 0\n" + entry(ASSET, b"x", ""))
        self.assertBlocked("asset", "license")

    def test_unknown_over_ceiling_is_blocked(self):
        self.write(ASSET, b"x")
        self.write("contracts/assets.toml", "max_unknown = 0\n" + entry(ASSET, b"x", "unknown"))
        self.assertBlocked("asset", "unknown")


class SecretTest(RepoTest):
    def test_private_key_is_blocked(self):
        self.write("app/src/main/res/raw/k.txt", "-----BEGIN " + "RSA PRIVATE KEY-----\nabc\n")
        self.assertBlocked("secret", "k.txt")

    def test_provider_token_is_blocked_even_in_tests(self):
        self.write("tests/a/t.cpp", 'auto k = "' + "sk-" + "a1B2c3D4e5F6g7H8i9J0k1L2m3N4" + '";\n')
        self.assertBlocked("secret", "t.cpp")

    def test_assigned_secret_in_product_code_is_blocked(self):
        self.write("tools/x.py", 'api_key = "' + "9f8e7d6c5b4a39281706f5e4d3c2b1a0" + '"\n')
        self.assertBlocked("secret", "x.py")

    def test_example_strings_in_tests_are_allowed(self):
        self.write("app/src/test/java/T.kt", 'val token = "' + "abc123abc123abc123abc123abc123" + '"\n')
        self.write("tests/t.cpp", 'auto k = "' + "sk-" + "EXAMPLEEXAMPLEEXAMPLE1234" + '";\n')
        self.assertClean()

    def test_ordinary_identifiers_are_allowed(self):
        self.write("tools/x.py", 'token = "opt_chinese_punctuation_enabled"\npassword = "请输入密码请输入密码请输入密码"\n'
                                 'key = "0123456789abcdef0123456789abcdef"\n'
                                 'secret = os.environ["MSIME_SECRET_NAME_2"]\n')
        self.assertClean()


class DocsTest(RepoTest):
    def test_broken_link_is_blocked(self):
        self.write("docs/a.md", "[x](missing.md)\n")
        self.assertBlocked("docs-link", "missing.md")

    def test_valid_links_of_every_shape_pass(self):
        self.write("docs/术语表.md", "# 一\n")
        self.write("docs/b c.md", "x\n")
        self.write("docs/a.md", "[锚点](术语表.md#一) [编码](%E6%9C%AF%E8%AF%AD%E8%A1%A8.md) [页内](#x)\n"
                                "[网页](https://example.invalid/x) [邮件](mailto:a@example.invalid) [空格](<b c.md>)\n"
                                "[上级](../docs/b%20c.md) ![图](术语表.md) [标题](术语表.md \"t\")\n"
                                "```\n[示例](nowhere.md)\n```\n`[行内](nowhere.md)`\n")
        self.assertClean()

    def test_oversized_agents_chain_is_blocked(self):
        self.write("AGENTS.md", "a" * 20000)
        self.write("engine/AGENTS.md", "a" * 13000)
        self.assertBlocked("docs-agents", "engine/AGENTS.md")

    def test_agents_within_limit_pass(self):
        self.write("AGENTS.md", "a" * 20000)
        self.write("engine/AGENTS.md", "a" * 12000)
        self.write("app/AGENTS.md", "a" * 12000)
        self.assertClean()

    def test_decision_status_must_match_folder(self):
        self.write(".agents/notes/rejected/architecture/x.md", "# 决策：x\n\n状态：现行\n")
        self.assertBlocked("docs-note", "状态")

    def test_decision_status_matching_folder_passes(self):
        self.write(".agents/notes/implemented/architecture/中文.md", "# 决策：x\n\n状态：现行\n")
        self.write(".agents/notes/rejected/architecture/y.md", "# 决策：y\n\n状态：已否决\n")
        self.write(".agents/notes/superseded/architecture/z.md",
                   "# 决策：z\n\n状态：已被取代，见 [x](../../implemented/architecture/中文.md)\n")
        self.write(".agents/notes/README.md", "# 决策记录\n")
        self.assertClean()

    def skill(self, directory, description):
        self.write(directory + "/add-x/SKILL.md", "---\nname: add-x\ndescription: %s\n---\n\n"
                   "读 `.agents/skills/add-x/SKILL.md` 并照做。\n" % description)

    def test_skill_without_pointer_is_blocked(self):
        self.skill(".agents/skills", "d")
        self.assertBlocked("docs-skill", "add-x")

    def test_pointer_with_other_description_is_blocked(self):
        self.skill(".agents/skills", "d")
        self.skill(".claude/skills", "other")
        self.assertBlocked("docs-skill", "description")

    def test_pointer_without_source_is_blocked(self):
        self.skill(".claude/skills", "d")
        self.assertBlocked("docs-skill", "add-x")

    def test_matching_pointer_passes(self):
        self.skill(".agents/skills", "d")
        self.skill(".claude/skills", "d")
        self.assertClean()


class SettingsHookupTest(RepoTest):
    def test_missing_contract_is_skipped_with_a_line(self):
        report = run_checks(self.root)
        self.assertEqual([], report.findings)
        self.assertTrue(any("contracts/settings" in n for n in report.notes))

    def test_stale_generated_files_are_blocked(self):
        self.write("contracts/settings/a.toml", "")
        self.write("tools/generate_settings.py", "import sys\nassert sys.argv[1] == '--check'\nprint('过期了')\nsys.exit(1)\n")
        self.assertBlocked("settings", "过期了")

    def test_fresh_generated_files_pass(self):
        self.write("contracts/settings/a.toml", "")
        self.write("tools/generate_settings.py", "import sys\nsys.exit(0)\n")
        self.assertClean()


class HanLiteralTest(RepoTest):
    ALLOWED = "tools/checks/han_literals.toml"
    SOURCE = "app/src/main/java/app/msime/android/ime/Words.kt"

    def allow(self, count):
        self.write(self.ALLOWED, '[content]\n"%s" = %d\n' % (self.SOURCE, count))

    def source(self, body):
        self.write(self.SOURCE, "package app.msime.android.ime\n" + body + "\n")

    def test_a_new_chinese_literal_is_blocked(self):
        self.write(self.ALLOWED, "[content]\n")
        self.source('val a = "你好"')
        self.assertBlocked("han-literal", "Words.kt:2")

    def test_allowed_literals_pass_and_one_more_is_blocked(self):
        self.allow(1)
        self.source('val a = "你好"')
        self.assertClean()
        self.source('val a = "你好"\nval b = """再见"""')
        self.assertBlocked("han-literal", "2 条")

    def test_comments_and_other_text_are_not_counted(self):
        self.write(self.ALLOWED, "[content]\n")
        self.source('// "你好"\nval a = "hello"')
        self.assertClean()


class TranslationsTest(RepoTest):
    BASE = "app/src/main/res/values/strings.xml"
    ENGLISH = "app/src/main/res/values-en/strings.xml"

    def resources(self, *entries):
        return "<resources>\n" + "\n".join(entries) + "\n</resources>\n"

    def string(self, name, extra=""):
        return '    <string name="%s"%s>x</string>' % (name, extra)

    def test_a_text_written_in_one_language_is_blocked(self):
        self.write(self.BASE, self.resources(self.string("greeting"), self.string("alone")))
        self.write(self.ENGLISH, self.resources(self.string("greeting")))
        self.assertBlocked("translation", "alone")

    def test_a_translation_without_a_default_text_is_blocked(self):
        self.write(self.BASE, self.resources(self.string("greeting")))
        self.write(self.ENGLISH, self.resources(self.string("greeting"), self.string("orphan")))
        self.assertBlocked("translation", "orphan")

    def test_arrays_and_plurals_need_the_same_number_of_items_or_a_translation(self):
        array = '    <string-array name="pages"><item>a</item><item>b</item></string-array>'
        self.write(self.BASE, self.resources(array))
        self.write(self.ENGLISH, self.resources())
        self.assertBlocked("translation", "pages")
        self.write(self.ENGLISH, self.resources('    <string-array name="pages"><item>a</item></string-array>'))
        self.assertBlocked("translation", "pages")

    def test_untranslatable_texts_other_qualifiers_and_complete_sets_pass(self):
        self.write(self.BASE, self.resources(self.string("greeting"), self.string("brand", ' translatable="false"')))
        self.write(self.ENGLISH, self.resources(self.string("greeting")))
        self.write("app/src/main/res/values-night/colors.xml", self.resources('    <color name="c">#000000</color>'))
        self.assertClean()

    def test_every_language_directory_is_compared(self):
        self.write(self.BASE, self.resources(self.string("greeting")))
        self.write(self.ENGLISH, self.resources(self.string("greeting")))
        self.write("app/src/main/res/values-zh-rTW/strings.xml", self.resources())
        self.assertBlocked("translation", "values-zh-rTW")


if __name__ == "__main__":
    unittest.main()
