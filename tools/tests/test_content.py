import hashlib
import unittest

from support import RepoTest

ASSET = "app/src/main/assets/dict/a.tsv"


def entry(path, data, license_name="OFL-1.1"):
    return '[[asset]]\npath = "%s"\nsha256 = "%s"\nsource = "README.md"\nlicense = "%s"\n' % (
        path, hashlib.sha256(data).hexdigest(), license_name)


class AssetTest(RepoTest):

    def test_changed_content_is_blocked(self):
        self.write(ASSET, b"changed")
        self.write("contracts/assets.toml", "max_unknown = 0\n" + entry(ASSET, b"original"))
        self.assertBlocked("asset", "SHA256")

    def test_missing_license_is_blocked(self):
        self.write(ASSET, b"x")
        self.write("contracts/assets.toml", "max_unknown = 0\n" + entry(ASSET, b"x", ""))
        self.assertBlocked("asset", "license")


class SecretTest(RepoTest):
    def test_private_key_is_blocked(self):
        self.write("app/src/main/res/raw/k.txt", "-----BEGIN " + "RSA PRIVATE KEY-----\nabc\n")
        self.assertBlocked("secret", "k.txt")

    def test_assigned_secret_in_product_code_is_blocked(self):
        self.write("tools/x.py", 'api_key = "' + "9f8e7d6c5b4a39281706f5e4d3c2b1a0" + '"\n')
        self.assertBlocked("secret", "x.py")

    def test_ordinary_identifiers_are_allowed(self):
        self.write("tools/x.py", 'token = "opt_chinese_punctuation_enabled"\npassword = "请输入密码请输入密码请输入密码"\n'
                                 'key = "0123456789abcdef0123456789abcdef"\n'
                                 'secret = os.environ["MSIME_SECRET_NAME_2"]\n')
        self.assertClean()


class DocsTest(RepoTest):
    def test_broken_link_is_blocked(self):
        self.write("docs/a.md", "[x](missing.md)\n")
        self.assertBlocked("docs-link", "missing.md")

    def test_oversized_agents_chain_is_blocked(self):
        self.write("AGENTS.md", "a" * 20000)
        self.write("engine/AGENTS.md", "a" * 13000)
        self.assertBlocked("docs-agents", "engine/AGENTS.md")

    def test_decision_status_must_match_folder(self):
        self.write(".agents/notes/rejected/architecture/x.md", "# 决策：x\n\n状态：现行\n")
        self.assertBlocked("docs-note", "状态")

    def skill(self, directory, description):
        self.write(directory + "/add-x/SKILL.md", "---\nname: add-x\ndescription: %s\n---\n\n"
                   "读 `.agents/skills/add-x/SKILL.md` 并照做。\n" % description)

    def test_skill_without_pointer_is_blocked(self):
        self.skill(".agents/skills", "d")
        self.assertBlocked("docs-skill", "add-x")


class SettingsHookupTest(RepoTest):

    def test_stale_generated_files_are_blocked(self):
        self.write("contracts/settings/a.toml", "")
        self.write("tools/generate_settings.py", "import sys\nassert sys.argv[1] == '--check'\nprint('过期了')\nsys.exit(1)\n")
        self.assertBlocked("settings", "过期了")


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
