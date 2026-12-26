import subprocess
import sys
import unittest

from realrepo import RealRepoTest

SOURCE = "app/src/main/java/app/msime/android/ime/Probe.kt"


class HandwrittenSettingKeyTest(RealRepoTest):
    def test_published_storage_name_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = "key_radius"\n')
        self.assertBlocked("settings", "key_radius")

    def test_engine_option_name_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = "opt_learning"\n')
        self.assertBlocked("settings", "opt_learning")

    def test_contract_name_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = "android.key_radius"\n')
        self.assertBlocked("settings", "android.key_radius")

    def test_name_in_a_triple_quoted_string_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = """key_radius"""\n')
        self.assertBlocked("settings", "key_radius")

    def test_name_inside_a_template_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nfun f(m: Map<String, Int>) = "v=${m["key_radius"]}"\n')
        self.assertBlocked("settings", "key_radius")

    def test_name_in_a_comment_or_a_longer_string_passes(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\n// "key_radius"\nconst val KEY = "key_radius_hint"\n')
        self.assertClean(base=None)

    def test_a_registered_external_field_name_passes(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = "key_radius"\n')
        self.append("contracts/boundaries.toml",
                    '\n[[external_name]]\npath = "%s"\nnames = ["key_radius"]\n' % SOURCE)
        self.assertClean(base=None)

    def test_registering_an_external_field_name_is_listed_as_loosening(self):
        self.append("contracts/boundaries.toml",
                    '\n[[external_name]]\npath = "%s"\nnames = ["key_radius"]\n' % SOURCE)
        self.assertIn("external_name 新增 %s 的 key_radius" % SOURCE, "\n".join(self.report().notes))

    def test_only_the_listed_names_pass_in_a_registered_file(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val A = "key_radius"\nconst val B = "keyboard_theme"\n')
        self.append("contracts/boundaries.toml",
                    '\n[[external_name]]\npath = "%s"\nnames = ["key_radius"]\n' % SOURCE)
        self.assertBlocked("settings", "keyboard_theme")
        self.assertNotIn("key_radius", "\n".join(str(f) for f in self.report().findings if "[settings]" in str(f)))

    def test_a_handwritten_secret_name_points_at_the_secret_constants(self):
        self.write("contracts/settings/secret.toml",
                   '[[setting]]\nkey = "ai_openai.token"\ntype = "string"\ndefault = ""\n'
                   'title = "Token"\nscope = "app"\nsecret = true\n')
        self.generate()
        self.write(SOURCE, 'package app.msime.android.ime\n\nconst val KEY = "ai_openai.token"\n')
        self.assertBlocked("settings", "SecretKeys")

    def test_an_unterminated_string_with_many_templates_is_read_quickly(self):
        source = '"' + "${a}" * 60 + "\n"
        probe = "import sys; sys.path.insert(0, 'tools'); from checks.source import string_literals; list(string_literals(%r))"
        subprocess.run([sys.executable, "-B", "-c", probe % source], cwd=self.root, check=True, timeout=30)

    def test_a_misnamed_table_is_explained(self):
        path = "contracts/settings/theme.toml"
        self.write(path, self.read(path).replace("[[setting]]", "[setting]", 1).split("[[setting]]")[0])
        self.assertBlocked("settings", "%s: write each setting as a [[setting]] table" % path)
        self.assertNotIn("Traceback", "\n".join(str(f) for f in self.report().findings))

    def test_passing_a_storage_name_next_to_a_default_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nfun read(s: SettingsStore) = s.getBool(\n'
                   '    SettingKeys.InputSmartPunctuation.STORAGE,\n    SettingKeys.InputPairedPunctuation.DEFAULT\n)\n')
        self.assertBlocked("settings", "分开手传")

    def test_renaming_half_of_a_key_is_blocked(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nval F9 = SettingKeys.InputSmartPunctuation.STORAGE\n')
        self.assertBlocked("settings", "分开手传")

    def test_passing_the_whole_key_passes(self):
        self.write(SOURCE, 'package app.msime.android.ime\n\nfun read(s: SettingsStore) = s.read(SettingKeys.InputSmartPunctuation)\n')
        self.assertClean(base=None)


if __name__ == "__main__":
    unittest.main()
