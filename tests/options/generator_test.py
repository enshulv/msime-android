import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import tomllib
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
TOOL = ROOT / "tools" / "generate_settings.py"
KOTLIN = "app/src/main/java/app/msime/android/settings/SettingKeys.kt"
CATALOG = "app/src/main/java/app/msime/android/settings/SettingCatalog.kt"

VALID = """
[[setting]]
key = "general.sample"
storage = "sample"
type = "int"
default = 3
min = 1
max = 5
scope = "engine"
secret = false
title = "sample"
member = "sample"
cpp_type = "int"
effect = "none"
"""


def literal(value):
    if isinstance(value, dict):
        return "{ " + ", ".join(f"{k} = {literal(v)}" for k, v in value.items()) + " }" if value else "{}"
    if isinstance(value, list):
        return "[" + ", ".join(map(literal, value)) + "]"
    return json.dumps(value, ensure_ascii=False)


def entry(**fields):
    setting = {"storage": fields["key"], "scope": "app", "secret": False, "title": "t", **fields}
    return "[[setting]]\n" + "".join(f"{k} = {literal(v)}\n" for k, v in setting.items() if v is not None)


INT = {"key": "a.n", "type": "int", "default": 1, "min": 0, "max": 9}
ENUM = {"key": "a.e", "type": "enum", "default": "x", "values": ["x", "y"]}
LIST = {"key": "a.l", "type": "string_list", "default": []}
MAP = {"key": "a.m", "type": "map", "default": {}}
ENGINE = {"scope": "engine", "member": "probe", "effect": "none"}

INVALID = {
    "long outside range": {**INT, "type": "long", "max": 2**62, "default": 2**62 + 1},
    "int beyond 32 bits": {**INT, "max": 2**31},
    "value not allowed": {"key": "a.n", "type": "int", "default": 2, "allowed": [1, 3]},
    "allowed with range": {**INT, "allowed": [1]},
    "below range and not extra": {**INT, "min": 5, "default": 1, "extra": [0]},
    "stored_as unknown": {**ENUM, "stored_as": "long"},
    "bool storage with three values": {**ENUM, "values": ["x", "y", "z"], "stored_as": "bool"},
    "prefix with index storage": {**ENUM, "stored_as": "int", "prefixes": ["c/"]},
    "bare prefix as default": {**ENUM, "prefixes": ["c/"], "default": "c/"},
    "repeated enum value": {**ENUM, "values": ["x", "x"]},
    "list too long": {**LIST, "max_items": 1, "default": ["p", "q"]},
    "list item not offered": {**LIST, "items": ["p"], "default": ["q"]},
    "list item with separator": {**LIST, "default": ["p,q"]},
    "list with repeat": {**LIST, "default": ["p", "p"]},
    "map key not offered": {**MAP, "keys": ["a"], "default": {"b": "1"}},
    "map value too long": {**MAP, "max_value_length": 1, "default": {"a": "12"}},
    "map value not text": {**MAP, "default": {"a": 1}},
    "map too large": {**MAP, "max_entries": 0, "default": {"a": "1"}},
    "field of another type": {**INT, "max_items": 1},
    "secret with storage": {"key": "a.t", "type": "string", "default": "", "secret": True},
    "secret with value": {"key": "a.t", "type": "string", "default": "k", "secret": True, "storage": None},
    "effect outside engine": {**INT, "effect": "none"},
    "unknown effect": {**INT, **ENGINE, "cpp_type": "int", "effect": "redraw"},
    "secret in engine": {"key": "a.t", "type": "string", "default": "", "secret": True, "storage": None, **ENGINE},
    "member outside engine": {**INT, "member": "probe"},
    "list in engine": {**LIST, **ENGINE},
    "long in engine": {**INT, "type": "long", **ENGINE},
    "engine enum without C++ type": {**ENUM, **ENGINE},
    "engine int without C++ type": {**INT, **ENGINE},
    "C++ type on a string": {"key": "a.s", "type": "string", "default": "", "cpp_type": "int", **ENGINE},
    "option id on a string": {"key": "a.s", "type": "string", "default": "", "option_id": 1, **ENGINE},
}

APP_TYPES = (
    {"key": "a.flag", "type": "bool", "default": True},
    {"key": "a.big", "type": "long", "default": 5_000_000_000, "min": -(2**63), "max": 2**62},
    {"key": "a.steps", "type": "int", "default": 50, "allowed": [50, 100]},
    {"key": "a.wait", "type": "int", "default": 0, "min": 15, "max": 1440, "extra": [0]},
    {**ENUM, "key": "a.named", "default": "y"},
    {**ENUM, "key": "a.indexed", "stored_as": "int", "default": "y"},
    {**ENUM, "key": "a.switch", "stored_as": "bool", "default": "y"},
    {**ENUM, "key": "a.open", "prefixes": ["custom/"], "default": "custom/$mine"},
    {"key": "a.text", "type": "string", "default": 'say "$x"\n'},
    {**LIST, "key": "a.tools", "default": ["p", "q"], "items": ["p", "q"], "max_items": 6},
    {**LIST, "key": "a.none"},
    {**MAP, "key": "a.table", "default": {"a": ";"}, "keys": ["a", "b"], "max_value_length": 1},
    {**MAP, "key": "a.blank", "max_entries": 3},
)

KOTLIN_LINES = (
    "const val DEFAULT = 5000000000L",
    "const val MIN = Long.MIN_VALUE",
    "val ALLOWED =\n            listOf(\n                50,\n                100\n            )",
    "val EXTRA =\n            listOf(\n                0\n            )",
    'const val DEFAULT = "y"',
    "const val DEFAULT = 1\n",
    "const val DEFAULT = true",
    'const val DEFAULT = "custom/\\$mine"',
    'const val DEFAULT = "say \\"\\$x\\"\\n"',
    'val PREFIXES =\n            listOf(\n                "custom/"\n            )',
    'val DEFAULT =\n            listOf(\n                "p",\n                "q"\n            )',
    "val DEFAULT = emptyList<String>()",
    "const val MAX_ITEMS = 6",
    'const val SEPARATOR = ","',
    'val DEFAULT =\n            mapOf(\n                "a" to ";"\n            )',
    "val DEFAULT = emptyMap<String, String>()",
    "const val MAX_ENTRIES = 3",
    "const val MAX_VALUE_LENGTH = 1",
)

ENGINE_TYPES = (
    {"key": "test.flag", "type": "bool", "default": True, "scope": "engine", "effect": "none", "member": "probe_flag"},
    {**ENUM, "key": "test.switch", "stored_as": "bool", "default": "y", "scope": "engine", "effect": "none", "member": "probe_switch"},
    {"key": "test.count", "type": "int", "default": 0, "min": 15, "max": 1440, "extra": [0], "scope": "engine", "effect": "none",
     "member": "probe_count", "cpp_type": "int"},
    {"key": "test.size", "type": "int", "default": 50, "allowed": [50, 100], "scope": "engine", "effect": "none",
     "member": "probe_size", "cpp_type": "uint32_t"},
    {"key": "test.name", "type": "string", "default": 'a"b', "scope": "engine", "effect": "none", "member": "probe_name"},
    {**ENUM, "key": "test.plan", "values": ["x", "y"], "prefixes": ["custom/"], "scope": "engine", "effect": "none",
     "member": "probe_plan"},
)

PROGRAM = r"""
#include "msime/capi.h"
#include <cstdio>
#include <string>

static int failures = 0;
#define EXPECT(c) do { if (!(c)) { std::printf("line %d: %s\n", __LINE__, #c); ++failures; } } while (0)

static int number(MsimeSession *s, const char *key) {
    int value = -1;
    EXPECT(msime_get_option_by_key(s, key, &value) == 1);
    return value;
}

static std::string text(MsimeSession *s, const char *key) {
    const char *value = msime_get_option_text_by_key(s, key);
    return value ? value : "<unknown>";
}

static void set(MsimeSession *s, const char *key, int value) {
    EXPECT(msime_set_option_by_key(s, key, value) == 1);
}

int main() {
    MsimeSession *s = msime_create();
    EXPECT(number(s, "test.flag") == 1);
    EXPECT(number(s, "test.switch") == 1);
    set(s, "test.switch", 0);
    EXPECT(number(s, "test.switch") == 0);
    set(s, "test.count", 20);
    EXPECT(number(s, "test.count") == 20);
    set(s, "test.count", 5);
    EXPECT(number(s, "test.count") == 20);
    set(s, "test.count", 0);
    EXPECT(number(s, "test.count") == 0);
    set(s, "test.count", 99999);
    EXPECT(number(s, "test.count") == 1440);
    set(s, "test.size", 100);
    set(s, "test.size", 70);
    EXPECT(number(s, "test.size") == 100);
    EXPECT(text(s, "test.name") == "a\"b");
    EXPECT(msime_set_option_text_by_key(s, "test.name", "other") == 1);
    EXPECT(text(s, "test.name") == "other");
    EXPECT(text(s, "test.plan") == "x");
    EXPECT(msime_set_option_text_by_key(s, "test.plan", "custom/mine") == 1);
    EXPECT(msime_set_option_text_by_key(s, "test.plan", "custom/") == 0);
    EXPECT(msime_set_option_text_by_key(s, "test.plan", "z") == 0);
    EXPECT(text(s, "test.plan") == "custom/mine");
    EXPECT(msime_set_option_text_by_key(s, "test.unknown", "v") == 0);
    EXPECT(text(s, "test.unknown") == "<unknown>");
    EXPECT(text(s, "test.flag") == "<unknown>");
    msime_destroy(s);
    return failures;
}
"""


def generate(root, *flags):
    return subprocess.run(
        [sys.executable, str(TOOL), "--root", str(root), *flags], capture_output=True, text=True, encoding="utf-8"
    )


class GeneratorTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.root = Path(self.directory.name)
        (self.root / "contracts" / "settings").mkdir(parents=True)

    def tearDown(self):
        self.directory.cleanup()

    def contract(self, text, name="test"):
        (self.root / "contracts" / "settings" / f"{name}.toml").write_text(text, encoding="utf-8")

    def test_every_stored_engine_setting_is_in_the_table_unless_the_app_computes_it(self):
        keys = generate(ROOT, "--check")
        self.assertEqual(keys.returncode, 0, keys.stderr)
        generated = (ROOT / KOTLIN).read_text(encoding="utf-8")
        table = generated[generated.index("object EngineSettings") :]
        listed = set(re.findall(r'EngineSetting\(\s*"([^"]+)"', table))
        expected, by_app = set(), set()
        for path in (ROOT / "contracts" / "settings").glob("*.toml"):
            for setting in tomllib.loads(path.read_text(encoding="utf-8"))["setting"]:
                if setting["scope"] == "engine":
                    (by_app if setting.get("applied") == "app" else expected).add(setting["key"])
        self.assertEqual(expected, listed)
        self.assertEqual(
            {"android.engine_scheme", "android.helpcode_enabled", "android.input_mode",
             "android.key_grid", "android.learning", "android.shuangpin_custom", "input.paired_punctuation",
             "input.smart_punctuation"},
            by_app,
        )

    def test_an_engine_setting_without_a_storage_key_must_say_the_app_computes_it(self):
        self.contract(VALID.replace('storage = "sample"', 'storage = ""'))
        result = generate(self.root)
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("general.sample", result.stderr)
        self.contract(VALID.replace('storage = "sample"', 'storage = ""') + 'applied = "app"\n')
        self.assertEqual(generate(self.root).returncode, 0)
        self.assertNotIn('"general.sample"', (self.root / KOTLIN).read_text(encoding="utf-8").split("object EngineSettings", 1)[-1]
                         if "object EngineSettings" in (self.root / KOTLIN).read_text(encoding="utf-8") else "")

    def test_committed_files_match_contract(self):
        result = generate(ROOT, "--check")
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_check_reports_missing_and_stale_files_without_writing(self):
        self.contract(VALID)
        self.assertEqual(generate(self.root, "--check").returncode, 1)
        self.assertFalse((self.root / "engine").exists())
        self.assertEqual(generate(self.root).returncode, 0)
        self.assertEqual(generate(self.root, "--check").returncode, 0)
        self.contract(VALID.replace("default = 3", "default = 4"))
        stale = generate(self.root, "--check")
        self.assertEqual(stale.returncode, 1)
        self.assertIn("options.h", stale.stderr)

    def test_crlf_checkout_is_not_stale(self):
        self.contract(VALID)
        generate(self.root)
        header = self.root / "engine" / "include" / "msime" / "options.h"
        header.write_bytes(header.read_bytes().replace(b"\n", b"\r\n"))
        self.assertEqual(generate(self.root, "--check").returncode, 0)

    def test_invalid_contracts_are_rejected(self):
        cases = {
            "default outside range": VALID.replace("default = 3", "default = 6"),
            "wrong default type": VALID.replace("default = 3", "default = true"),
            "missing field": VALID.replace('title = "sample"\n', ""),
            "unknown field": VALID + 'colour = "red"\n',
            "bad key": VALID.replace("general.sample", "sample"),
            "duplicate key": VALID + VALID,
            "windows difference without reason": VALID + "windows_default = 2\n",
            "engine setting without member": VALID.replace('member = "sample"\n', ""),
            "engine setting without effect": VALID.replace('effect = "none"\n', ""),
            "int without range": VALID.replace("max = 5\n", ""),
            "broken toml": "[[setting]\n",
            "stray table": VALID + "[other]\n",
            "empty": "",
        }
        for name, text in cases.items():
            with self.subTest(name):
                self.contract(text)
                result = generate(self.root)
                self.assertEqual(result.returncode, 1, name)
                self.assertFalse((self.root / "engine").exists())

    def test_windows_difference_with_reason_is_accepted(self):
        self.contract(VALID + 'windows_default = 2\ndefault_reason = "published"\n')
        self.assertEqual(generate(self.root).returncode, 0)

    def test_invalid_typed_settings_are_rejected(self):
        for name, fields in INVALID.items():
            with self.subTest(name):
                self.contract(entry(**fields))
                result = generate(self.root)
                self.assertEqual(result.returncode, 1, f"{name}: {result.stderr}")
                self.assertFalse((self.root / "engine").exists())

    def test_every_type_reaches_kotlin(self):
        self.contract("\n".join(entry(**fields) for fields in APP_TYPES))
        result = generate(self.root)
        self.assertEqual(result.returncode, 0, result.stderr)
        kotlin = self.generated(KOTLIN)
        for expected in KOTLIN_LINES:
            self.assertIn(expected, kotlin)

    def test_secrets_have_no_storage_key_and_stand_apart(self):
        self.contract(entry(key="a.plain", type="string", default=""))
        self.contract(entry(key="a.token", type="string", default="", secret=True, storage=None), "other")
        self.assertEqual(generate(self.root).returncode, 0)
        plain, secret = self.generated(KOTLIN).split("object SecretKeys {")
        self.assertIn('STORAGE = "a.plain"', plain)
        self.assertNotIn("a.token", plain)
        self.assertIn('const val KEY = "a.token"', secret)
        self.assertNotIn("STORAGE", secret)

    def test_output_is_ordered_by_key_whatever_the_file_layout(self):
        first, second = entry(key="a.first", type="bool", default=True), entry(key="b.second", type="bool", default=True)
        self.contract(second + "\n" + first)
        self.assertEqual(generate(self.root).returncode, 0)
        together = self.generated(KOTLIN)
        self.contract(second, "test")
        self.contract(first, "zz")
        self.assertEqual(generate(self.root, "--check").returncode, 0)
        self.assertLess(together.index("a.first"), together.index("b.second"))

    def test_duplicate_key_across_files_names_the_file(self):
        self.contract(VALID)
        self.contract(VALID, "zz")
        result = generate(self.root)
        self.assertEqual(result.returncode, 1)
        self.assertIn("contracts/settings/zz.toml", result.stderr)

    def shown(self, **fields):
        return entry(**{"key": "a.shown", "type": "bool", "default": True, "page": "keyboard",
                        "title_en": "T", "section": "Keys", **fields})

    def test_english_names_are_not_required_before_any_setting_has_one(self):
        self.contract(self.shown(title_en=None, section="按键"))
        result = generate(self.root)
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_catalog_lists_every_setting_and_places_the_shown_ones(self):
        self.contract(self.shown(summary="hint", synonyms=["buzz"]) + "\n"
                      + entry(key="b.hidden", type="int", default=3, min=1, max=9, extra=[0]))
        result = generate(self.root)
        self.assertEqual(result.returncode, 0, result.stderr)
        catalog = self.generated(CATALOG)
        for expected in ('key = "a.shown"', "page = SettingPage.KEYBOARD", 'section = "Keys"', '"buzz"',
                         'key = "b.hidden"', "page = null", "SettingControl.Range("):
            self.assertIn(expected, catalog)

    def test_catalog_keeps_the_stored_values_of_an_enum(self):
        self.contract(self.shown(type="enum", default="two", values=["one", "two"], labels=["1", "2"],
                                 stored_as="bool"))
        self.assertEqual(generate(self.root).returncode, 0)
        catalog = self.generated(CATALOG)
        self.assertIn("default = true", catalog)
        self.assertIn('"two"', catalog)

    def test_catalog_is_checked_for_staleness(self):
        self.contract(self.shown())
        self.assertEqual(generate(self.root).returncode, 0)
        (self.root / CATALOG).write_text("stale", encoding="utf-8")
        self.assertEqual(generate(self.root, "--check").returncode, 1)

    def test_ui_fields_are_rejected_when_they_cannot_be_shown(self):
        ranged = {"type": "int", "default": 1, "min": 0, "max": 3}
        for name, text in (
            ("field without a page", entry(key="a.x", type="bool", default=True, section="S")),
            ("unknown page", self.shown(page="nowhere")),
            ("no section", entry(key="a.x", type="bool", default=True, page="keyboard")),
            ("enum without labels", self.shown(type="enum", default="one", values=["one", "two"])),
            ("label count", self.shown(type="enum", default="one", values=["one", "two"], labels=["1"])),
            ("choice outside range", self.shown(**ranged, choices=[1, 9])),
            ("flag count", self.shown(**ranged, flags=True, labels=["a", "b", "c"])),
            ("map", self.shown(type="map", default={})),
            ("editor on a number", self.shown(**ranged, editor="color")),
            ("notice on a number", self.shown(**ranged, notice="sends text")),
            ("no English title beside a named setting",
             self.shown(title_en=None) + "\n" + self.shown(key="a.named")),
            ("Chinese summary without English", self.shown(summary="说明")),
            ("Chinese section without English", self.shown(section="按键")),
            ("Chinese labels without English",
             self.shown(type="enum", default="one", values=["one", "two"], labels=["一", "二"])),
            ("Chinese in an English name", self.shown(title_en="标题")),
            ("two sections with one English name",
             self.shown(section="甲", section_en="Same") + "\n"
             + self.shown(key="a.other", section="乙", section_en="Same")),
        ):
            with self.subTest(name):
                self.contract(text)
                result = generate(self.root)
                self.assertEqual(result.returncode, 1, result.stdout)

    def test_a_setting_says_which_level_of_its_page_it_is_on(self):
        self.contract(self.shown(level="basic") + "\n" + self.shown(key="a.more", level="advanced") + "\n"
                      + self.shown(key="a.rare", level="search") + "\n" + entry(key="b.hidden", type="bool", default=True))
        result = generate(self.root)
        self.assertEqual(result.returncode, 0, result.stderr)
        catalog = self.generated(CATALOG)
        self.assertIn("enum class SettingLevel { BASIC, ADVANCED, SEARCH }", catalog)
        for level in ("BASIC", "ADVANCED", "SEARCH"):
            self.assertIn(f"level = SettingLevel.{level}", catalog)

    def test_levels_are_not_required_before_any_setting_has_one(self):
        self.contract(self.shown())
        result = generate(self.root)
        self.assertEqual(result.returncode, 0, result.stderr)
        catalog = self.generated(CATALOG)
        self.assertIn("val level: SettingLevel = SettingLevel.BASIC", catalog)
        self.assertNotIn("level =", catalog.split("object SettingCatalog", 1)[1])

    def test_every_shown_setting_needs_a_level_once_one_has_it(self):
        self.contract(self.shown(level="advanced") + "\n" + self.shown(key="a.unranked"))
        result = generate(self.root)
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("a.unranked: missing level", result.stderr)

    def test_a_level_must_be_known_and_needs_a_page(self):
        for name, text, reason in (
            ("unknown", self.shown(level="expert"), "level must be one of"),
            ("no page", entry(key="a.x", type="bool", default=True, level="basic"), "level needs a page"),
        ):
            with self.subTest(name):
                self.contract(text)
                result = generate(self.root)
                self.assertEqual(result.returncode, 1, result.stdout)
                self.assertIn(reason, result.stderr)

    def hidden(self, keys, reason="set elsewhere"):
        rows = f"[[hidden]]\nreason = {literal(reason)}\nkeys = {literal(keys)}\n"
        (self.root / "contracts" / "settings_hidden.toml").write_text(rows, encoding="utf-8")

    def test_a_setting_without_a_page_must_be_listed_as_hidden(self):
        unplaced = entry(key="a.unplaced", type="bool", default=True)
        self.contract(self.shown() + "\n" + unplaced)
        self.hidden([])
        result = generate(self.root)
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("a.unplaced", result.stderr)
        self.hidden(["a.unplaced"])
        self.assertEqual(generate(self.root).returncode, 0)

    def test_the_hidden_table_cannot_go_stale(self):
        self.contract(self.shown())
        for name, keys, reason in (
            ("shown and hidden", ["a.shown"], "set elsewhere"),
            ("unknown key", ["a.gone"], "set elsewhere"),
            ("no reason", [], ""),
        ):
            with self.subTest(name):
                self.hidden(keys, reason)
                result = generate(self.root)
                self.assertEqual(result.returncode, 1, result.stdout)

    def test_the_repository_keeps_a_hidden_table(self):
        self.assertTrue((ROOT / "contracts" / "settings_hidden.toml").is_file())

    def generated(self, path):
        return (self.root / path).read_text(encoding="utf-8")


class EngineSettingTest(unittest.TestCase):
    """Adds engine settings to a copy of the real contract and runs the engine, without editing engine code."""

    def test_new_engine_settings_work_through_the_c_api(self):
        compiler = os.environ.get("CXX") or shutil.which("g++") or shutil.which("c++")
        if not compiler:
            self.skipTest("no C++ compiler")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for part in ("engine", "contracts"):
                shutil.copytree(ROOT / part, root / part)
            (root / "contracts" / "settings" / "zz_test.toml").write_text(
                "\n".join(entry(**fields) for fields in ENGINE_TYPES), encoding="utf-8"
            )
            with (root / "contracts" / "settings_hidden.toml").open("a", encoding="utf-8") as table:
                keys = literal([fields["key"] for fields in ENGINE_TYPES])
                table.write(f'\n[[hidden]]\nreason = "probe"\nkeys = {keys}\n')
            result = generate(root)
            self.assertEqual(result.returncode, 0, result.stderr)
            (root / "main.cpp").write_text(PROGRAM, encoding="utf-8")
            flags = [compiler, "-std=c++17", "-Wall", "-Wextra", "-Werror", "-I", str(root / "engine" / "include"),
                     "-I", str(root / "engine" / "src"), "-isystem", str(root / "engine" / "third_party" / "kenlm"),
                     "-DKENLM_MAX_ORDER=6", "-DNDEBUG"]
            kenlm = root / "engine" / "third_party" / "kenlm"
            vendored = [path for folder in ("lm", "util", "util/double-conversion")
                        for path in (kenlm / folder).glob("*.cc") if not path.name.endswith("_main.cc")]
            sources = [root / "main.cpp", *sorted((root / "engine" / "src").rglob("*.cpp")), *sorted(vendored)]
            objects = [root / f"{index}.o" for index in range(len(sources))]

            def compile_one(pair):
                quiet = ["-w"] if pair[0].suffix == ".cc" else []
                command = [*flags, *quiet, "-c", str(pair[0]), "-o", str(pair[1])]
                return subprocess.run(command, capture_output=True, text=True)

            with ThreadPoolExecutor(4) as pool:
                for built in pool.map(compile_one, zip(sources, objects)):
                    self.assertEqual(built.returncode, 0, built.stderr)
            program = root / "program"
            linked = subprocess.run([compiler, *map(str, objects), "-o", str(program)], capture_output=True, text=True)
            self.assertEqual(linked.returncode, 0, linked.stderr)
            ran = subprocess.run([str(program)], capture_output=True, text=True)
            self.assertEqual(ran.returncode, 0, ran.stdout + ran.stderr)


if __name__ == "__main__":
    unittest.main()
