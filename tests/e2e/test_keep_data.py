import io
import os
import subprocess
import sys
import tempfile
import unittest
from contextlib import redirect_stdout
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import driver  # noqa: E402
import upgrade  # noqa: E402

SYSTEM_IME = "com.android.inputmethod.latin/.LatinIME"
OURS = driver.PACKAGE + "/app.msime.android.MSIMEInputService"
NEW_REPOSITORY = driver.PACKAGE + "/app.msime.android.core.MsimeInputService"
ELSEWHERE = driver.PACKAGE + "/app.msime.android.ime.AnotherService"
SETTINGS = b"<map><string name='theme'>dark</string></map>"


class FreshlyInstalled(unittest.TestCase):
    def test_the_keyboard_is_enabled_only_once_the_system_lists_it(self):
        device = Recorder(listed_after=3)
        with mock.patch.object(driver.time, "sleep", lambda s: None):
            driver.Session(device, None, {}).reset()
        commands = device.commands
        enable = next(i for i, c in enumerate(commands) if c.startswith("ime enable"))
        self.assertEqual(4, commands[:enable].count("ime list -a -s"))


class TheKeyboardUnderTestIsTheOnlyOne(unittest.TestCase):
    def reset_commands(self, device):
        with mock.patch.object(driver.time, "sleep", lambda s: None):
            driver.Session(device, None, {}).reset()
        return device.commands

    def test_other_keyboards_are_disabled_and_the_broadcasts_drained_before_ours_is_set(self):
        commands = self.reset_commands(Recorder())
        stop = commands.index(f"am force-stop {driver.PACKAGE}")
        drained = commands.index("am wait-for-broadcast-idle")
        disabled = commands.index("ime disable com.example.other/.Keyboard")
        chosen = next(i for i, c in enumerate(commands) if "ime set" in c)
        self.assertTrue(stop < drained < chosen and disabled < chosen, commands)
        self.assertNotIn(f"ime disable {OURS}", commands)
        self.assertIn("settings get secure default_input_method", commands[chosen:])

    def test_a_keyboard_that_did_not_become_the_default_fails_at_once_and_is_named(self):
        device = Recorder()
        device.current = "com.example.other/.Keyboard"
        with self.assertRaises(driver.Failure) as raised:
            self.reset_commands(device)
        self.assertIn("当前输入法是 com.example.other/.Keyboard", raised.exception.what)


def answering(device):
    return lambda command, **_: subprocess.CompletedProcess(command, 0, device(command), b"")


class UpgradedDevice:
    def __init__(self, can_set=True, drops_on_install=False, drops_late=False, keeps_old=False,
                 installs_new=True, forgets=False, installed=OURS, installs=OURS):
        self.typed, self.keeps_old, self.installs_new, self.forgets = False, keeps_old, installs_new, forgets
        self.ime, self.can_set, self.drops = SYSTEM_IME, can_set, drops_on_install
        self.listed, self.installs = installed, installs
        self.late, self.pending, self.enabled = drops_late, False, set()
        self.enabled_at_install = None

    def __call__(self, command):
        words = " ".join(command[command.index("-s") + 2:])
        if words == "shell id -u":
            return b"0\n"
        if words == "shell ime list -a -s":
            return f"{SYSTEM_IME}\n{self.listed}\n".encode()
        if words.startswith("shell ime enable"):
            self.enabled.add(words.split()[-1])
        if words == "shell am wait-for-broadcast-idle" and self.pending:
            self.ime, self.pending = SYSTEM_IME, False
        if words.startswith("install"):
            self.enabled_at_install = set(self.enabled)
            self.pending = self.late
            if self.listed != self.installs:
                self.listed, self.ime = self.installs, SYSTEM_IME
        if words.startswith("shell am force-stop") and self.ime == self.listed:
            self.ime = SYSTEM_IME
        if words.startswith("shell ime set") and self.can_set:
            self.ime = words.split()[-1]
        if words.startswith("install") and self.drops:
            self.ime = SYSTEM_IME
        if words.startswith("shell settings get secure default_input_method"):
            return (self.ime + "\n").encode()
        if "find ." in words:
            old = not self.typed or self.keeps_old
            new = self.typed and self.installs_new
            names = ["./shared_prefs/s.xml", upgrade.USERDATA + "journal.tsv"]
            names += ["./files/dict/pinyin.dict"] * old + ["./files/dict/pinyin.msd"] * new
            return ("\n".join(names) + "\n").encode()
        if words.endswith("cat './files/userdata/journal.tsv'"):
            records = ["1\tentry\tpinyin\tshi'jie\t时节\t1\t0\tadded\t0\taa",
                       "2\tentry\tpinyin\twqa\t低\t1\t0\tadded\t0\tbb"]
            if self.typed and self.forgets:
                records.pop()
            return "\n".join(["H\tjournal", *records]).encode()
        if "then cat shared_prefs" in words:
            return SETTINGS
        return b""


    def type_on_the_new_version(self, device, out):
        self.typed = True


class UpgradeKeepsTheDefaultKeyboard(unittest.TestCase):
    def check(self, device):
        with tempfile.TemporaryDirectory() as directory, mock.patch.object(driver.subprocess, "run", answering(device)), \
                mock.patch.object(upgrade.time, "sleep", lambda s: None), \
                mock.patch.object(upgrade, "shipped_dictionaries", lambda apk: ["./files/dict/pinyin.msd"]), \
                mock.patch.object(upgrade, "type_on_the_new_version", device.type_on_the_new_version), \
                mock.patch.dict(os.environ, {"E2E_OWNED_SERIAL": "emulator-5580"}), \
                redirect_stdout(io.StringIO()) as out:
            code = upgrade.main(["--package", driver.PACKAGE, "--out", directory, "--new", "new.apk",
                                 "-s", "emulator-5580"])
        return code, out.getvalue()

    def test_it_passes_when_the_new_version_is_still_the_default(self):
        self.assertEqual(0, self.check(UpgradedDevice())[0])

    def test_it_fails_when_the_default_is_lost_on_install(self):
        code, out = self.check(UpgradedDevice(drops_on_install=True))
        self.assertEqual(1, code)
        self.assertIn("默认输入法", out)

    def test_it_fails_when_the_default_is_only_lost_once_the_broadcasts_arrive(self):
        self.assertEqual(1, self.check(UpgradedDevice(drops_late=True))[0])

    def test_another_keyboard_is_there_to_be_switched_to_during_the_install(self):
        device = UpgradedDevice()
        self.check(device)
        self.assertIn(SYSTEM_IME, device.enabled_at_install)

    def test_it_fails_when_the_keyboard_was_never_the_default(self):
        code, out = self.check(UpgradedDevice(can_set=False))
        self.assertEqual(1, code)
        self.assertIn("默认输入法", out)

    def test_it_reads_the_files_only_after_the_new_version_has_been_typed_on(self):
        device = UpgradedDevice()
        code, out = self.check(device)
        self.assertEqual((0, True), (code, device.typed), out)

    def test_it_fails_when_the_retired_dictionaries_are_left_behind(self):
        code, out = self.check(UpgradedDevice(keeps_old=True))
        self.assertEqual(1, code)
        self.assertIn("旧词库没清掉 ./files/dict/pinyin.dict", out)

    def test_it_fails_when_a_packed_dictionary_was_not_installed(self):
        code, out = self.check(UpgradedDevice(installs_new=False))
        self.assertEqual(1, code)
        self.assertIn("新词库没装上 ./files/dict/pinyin.msd", out)

    def test_it_fails_when_the_new_version_drops_a_learned_word(self):
        code, out = self.check(UpgradedDevice(forgets=True))
        self.assertEqual(1, code)
        self.assertIn("wqa", out)


    def test_the_one_known_rename_may_clear_the_default(self):
        code, out = self.check(UpgradedDevice(installed=NEW_REPOSITORY))
        self.assertEqual(0, code, out)
        self.assertIn("改名", out)

    def test_it_fails_when_the_component_is_renamed_any_other_way(self):
        for installed, installs in ((OURS, NEW_REPOSITORY), (NEW_REPOSITORY, ELSEWHERE), (OURS, ELSEWHERE)):
            code, out = self.check(UpgradedDevice(installed=installed, installs=installs))
            self.assertEqual(1, code, (installed, installs, out))

    def test_it_fails_when_the_new_package_lists_no_keyboard(self):
        self.assertEqual(1, self.check(UpgradedDevice(installed=NEW_REPOSITORY, installs=""))[0])


class TheSystemNamesTheKeyboard(unittest.TestCase):
    def test_whatever_component_the_installed_package_lists_is_the_one_set(self):
        for ours in (OURS, NEW_REPOSITORY):
            device = Recorder()
            device.ours = device.current = ours
            with mock.patch.object(driver.time, "sleep", lambda s: None):
                driver.Session(device, None, {}).reset()
            self.assertIn(f"ime enable {ours}; ime set {ours}", device.commands)


class EveryWayOfLosingData(unittest.TestCase):
    def test_each_is_listed(self):
        before = {"files": ["./files/user.db"], "prefs": {"s.xml": {"theme": "dark", "n": "1"}},
                  "databases": {"./d.db": {"words": ["ni|你", "hao|好"]}}}
        self.assertEqual([], upgrade.lost(before, before))
        after = {"files": [], "prefs": {"s.xml": {"theme": "light"}}, "databases": {"./d.db": {"words": ["ni|你"]}}}
        self.assertEqual(["./files/user.db", "hao|好", "n", "theme"],
                         sorted(i["item"] for i in upgrade.lost(before, after)))

    def test_a_retired_dictionary_may_go_but_nothing_else_beside_it(self):
        before = {"prefs": {}, "databases": {}, "files": ["./files/dict/pinyin.dict", "./files/dict/radical.tsv"]}
        after = {"prefs": {}, "databases": {}, "files": []}
        self.assertEqual(["./files/dict/radical.tsv"], [i["item"] for i in upgrade.lost(before, after)])

    BEFORE = ["entry\tpinyin\tshi'jie\t时节\t1\t0\tadded\t0", "entry\tpinyin\tshi'jie\t时节\t2\t0\tadded\t0",
              "entry\tpinyin\twqa\t低\t1\t0\tadded\t0", "phrase\tbvbq\tphrasehello\t10\t0",
              "delete\tpinyin\tni\t泥\t5", "fix\tpinyin\tni\tni\t你\t1"]
    AFTER = ["entry\tpinyin\tshi'jie\t时节\t900\t9\tlearned\t7", "entry\twubi\twqa\t低\t800\t8\tlearned\t7",
             "phrase\tbvbq\tphrasehello\t10\t7", "delete\tpinyin\tni\t泥\t5", "fix\tpinyin\tni\tni\t你\t1"]

    def missing(self, after):
        journal = ["H\tmsime-userdata\t1\tjournal\t00",
                   *(f"{n}\t{record}\tcc" for n, record in enumerate(self.BEFORE, 1))]
        snapshot = ["H\tmsime-userdata\t2\tsnapshot\t7\tcc", *(f"{record}\tcc" for record in after),
                    f"E\t{len(after)}\tcc", ""]
        state = lambda userdata: {"files": [], "prefs": {}, "databases": {}, "userdata": userdata}
        rotated = state({"snapshot.tsv": snapshot, "journal.prev.tsv": journal})
        return [item["item"] for item in upgrade.lost(state({"journal.tsv": journal}), rotated)]

    def test_words_folded_into_the_snapshot_by_the_new_format_are_found_there(self):
        self.assertEqual([], self.missing(self.AFTER))

    def test_a_record_the_snapshot_lost_is_listed_though_the_old_journal_is_still_beside_it(self):
        for gone in range(len(self.AFTER)):
            self.assertEqual(1, len(self.missing(self.AFTER[:gone] + self.AFTER[gone + 1:])), self.AFTER[gone])

    def test_a_smaller_weight_and_another_origin_are_listed(self):
        smaller = [self.AFTER[0].replace("900", "1"), *self.AFTER[1:]]
        self.assertEqual(["词 pinyin shi'jie 时节"], self.missing(smaller))
        other = [self.AFTER[0].replace("learned", "temp"), *self.AFTER[1:]]
        self.assertEqual(["词 pinyin shi'jie 时节"], self.missing(other))

    def test_several_records_of_one_line_and_later_journal_lines_count(self):
        userdata = {"journal.tsv": ["1\t" + "\x1e".join(self.BEFORE[:3]) + "\tcc",
                                    "2\tremove\tpinyin\tshi'jie\t时节\tcc"]}
        self.assertEqual({"词 pinyin wqa 低"}, {" ".join(name) for name in upgrade.words(userdata)})

    KINDS = {"slot\twriting\tfa\t髮 2": "槽位 writing fa", "order\tdate\trq\t1,0": "次序 date rq",
             "recent\tpinyin\t64426\tni'hao\t你好": "最近选词 pinyin 64426",
             "personal\tni'hao\t你好\t3": "个人次数 ni'hao 你好",
             "source\ts1\t词表\ttext\tready\t5": "导入来源 s1", "meta\tphrases_imported\t1": "标记 phrases_imported",
             "count\tpinyin\tni\tni\t尼\t2": "上下文次数 pinyin ni ni 尼",
             "fix\tpinyin\tni\tni\t尼\t2": "固定位置 pinyin ni ni 尼",
             "phrase\tbvbq\thello\t10\t0": "短语 bvbq hello",
             "delete\tpinyin\tni\t泥\t5": "删除标记 pinyin ni 泥",
             "entry\tpinyin\twqa\t低\t1\t0\tadded\t0": "词 pinyin wqa 低",
             "tomorrow\ta\tb": "不认识的记录 tomorrow\ta\tb"}

    def gone(self, before, after):
        state = lambda records: {"files": [], "prefs": {}, "databases": {}, "userdata": {"journal.tsv": [
            f"{n}\t{record}\tcc" for n, record in enumerate(records, 1)]}}
        return [item["item"] for item in upgrade.lost(state(before), state(after))]

    def test_each_kind_says_how_many_it_had_and_one_without_any_is_called_unchecked(self):
        journal = lambda *records: {"journal.tsv": [f"{n}\t{r}\tcc" for n, r in enumerate(records, 1)]}
        both = ["recent\tpinyin\t1\tni\t你", "recent\tpinyin\t2\tni\t尼"]

        lines = upgrade.counted_kinds(journal(*both), journal(both[0], "meta\ta\t1"))

        self.assertIn("最近选词: 升级前 2 条，升级后 1 条", lines)
        self.assertIn("标记: 升级前 0 条，升级后 1 条，本次没造出，未验", lines)
        self.assertEqual(set(upgrade.KINDS), {line.split(":")[0] for line in lines})
        self.assertEqual(set(upgrade.KINDS), {name.split(" ")[0] for name in self.KINDS.values()})

    def test_the_check_prints_the_counts_before_its_verdict(self):
        check = UpgradeKeepsTheDefaultKeyboard("check")

        out = check.check(UpgradedDevice())[1]

        self.assertIn("词: 升级前 2 条，升级后 2 条", out)
        self.assertLess(out.index("本次没造出，未验"), out.index("PASS"))

    def test_losing_any_one_record_of_any_kind_is_listed(self):
        records = list(self.KINDS)
        self.assertEqual([], self.gone(records, records))
        for record, name in self.KINDS.items():
            self.assertEqual([name], self.gone(records, [r for r in records if r != record]), record)

    def test_a_changed_value_is_listed_and_a_larger_count_is_not(self):
        for old, new in (("slot\ta\tb\t1", "slot\ta\tb\t2"), ("recent\tpinyin\t1\tni\t你", "recent\tpinyin\t1\tni\t尼"),
                         ("personal\tni\t你好\t3", "personal\tni\t你好\t2")):
            self.assertEqual(1, len(self.gone([old], [new])), new)
        self.assertEqual([], self.gone(["personal\tni\t你好\t3"], ["personal\tni\t你好\t4"]))

    def test_what_a_deletion_or_a_new_pin_takes_away_is_not_expected_back(self):
        used = ["count\tpinyin\tni\tni\t泥\t2", "fix\tpinyin\tni\tni\t泥\t1", "personal\tni\t泥巴\t1",
                "personal\tni\t泥\t1"]
        deleted = "delete\tpinyin\tni\t泥\t5"
        self.assertEqual([], self.gone([*used, deleted], [used[2], deleted]))
        pins = ["fix\tpinyin\tni\tni\t你\t1", "fix\tpinyin\tni\tni\t尼\t1"]
        self.assertEqual([], self.gone(pins, pins[1:]))

    def test_a_value_carried_to_its_new_key_is_not_lost(self):
        renamed = upgrade.renamed_keys()
        self.assertEqual("general.emoji_mixed_input", renamed["opt_mixed_emoji"])
        before = {"files": [], "databases": {}, "prefs": {"s.xml": {"opt_mixed_emoji": "true"}}}
        kept = {"files": [], "databases": {}, "prefs": {"s.xml": {"general.emoji_mixed_input": "true"}}}
        self.assertEqual([], upgrade.lost(before, kept, renamed))
        changed = {"files": [], "databases": {}, "prefs": {"s.xml": {"general.emoji_mixed_input": "false"}}}
        self.assertEqual(["opt_mixed_emoji"], [i["item"] for i in upgrade.lost(before, changed, renamed)])
        left = {"files": [], "databases": {}, "prefs": {"s.xml": {"opt_mixed_emoji": "true"}}}
        self.assertEqual(["opt_mixed_emoji"], [i["item"] for i in upgrade.lost(before, left, renamed)])
        self.assertEqual("utility.clipboard_history", renamed["clipboard_enabled"])
        self.assertEqual("general.emoji_mixed_input", renamed["opt_mixed_emoji"])
        before = {"files": [], "databases": {}, "prefs": {"s.xml": {"clipboard_enabled": "true"}}}
        kept = {"files": [], "databases": {}, "prefs": {"s.xml": {"utility.clipboard_history": "true"}}}
        self.assertEqual([], upgrade.lost(before, kept, renamed))
        left = {"files": [], "databases": {}, "prefs": {"s.xml": {"clipboard_enabled": "true"}}}
        self.assertEqual(["clipboard_enabled"], [i["item"] for i in upgrade.lost(before, left, renamed)])
        changed = {"files": [], "databases": {}, "prefs": {"s.xml": {"utility.clipboard_history": "false"}}}
        self.assertEqual(["clipboard_enabled"], [i["item"] for i in upgrade.lost(before, changed, renamed)])


class Recorder:
    def __init__(self, listed_after=0):
        self.commands = []
        self.listed_after = listed_after

    def shell(self, command, **_):
        self.commands.append(command)
        if command == "ime list -a -s":
            self.listed_after -= 1
            others = "com.example.other/.Keyboard\n"
            return others if self.listed_after >= 0 else others + getattr(self, "ours", OURS) + "\n"
        if command.startswith("settings get secure default_input_method"):
            return getattr(self, "current", OURS) + "\n"
        return ""

    def run_as(self, command, **_):
        self.commands.append(command)
        return ""

    def adb(self, *args, **_):
        self.commands.append(" ".join(args))
        return b""


class KeepDataTest(unittest.TestCase):
    def reset(self, **options):
        device = Recorder()
        driver.Session(device, None, {"chinese_scheme": 2}).reset(**options)
        return " ; ".join(device.commands)

    def test_a_reset_clears_the_app_data_and_writes_the_settings(self):
        commands = self.reset()
        self.assertIn("rm -rf shared_prefs", commands)
        self.assertIn("msime_settings.xml", commands)

    def test_keeping_data_leaves_what_the_previous_version_stored(self):
        commands = self.reset(keep=True)
        self.assertNotIn("rm -rf", commands)
        self.assertNotIn("msime_settings.xml", commands)
        self.assertIn("ime set", commands)


if __name__ == "__main__":
    unittest.main()
