"""量具先要能红，绿才有意义。

    python3 -m unittest discover -s tests/e2e/personas
"""
import contextlib
import io
import json
import shutil
import sqlite3
import sys
import tempfile
import tomllib
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent), str(HERE)]

import actor  # noqa: E402
import fake  # noqa: E402
import judge  # noqa: E402
import material  # noqa: E402
import plan  # noqa: E402
import previous_release as previous  # noqa: E402
import previous_release_ui as previous_ui  # noqa: E402
import persona_run  # noqa: E402

PROFILE, MESSAGES = persona_run.load_persona("quanpin_chat")
SEED = 7


def play(fault=None, nth=5, profile=PROFILE, messages=MESSAGES, **keyboard):
    steps = plan.build(messages, profile, SEED)
    board = fake.FakeKeyboard(steps, fault, nth, profile=profile, **keyboard)
    player = actor.Actor(board, profile, "replay {mid}")
    return [player.message(step) for step in steps], board


def kinds(records):
    return {issue["kind"] for record in records for issue in record["issues"]}


class Comparison(unittest.TestCase):
    def kinds_of(self, expected, actual):
        return [i["kind"] for i in judge.differences(expected, actual)]

    def test_each_way_of_being_wrong(self):
        self.assertEqual(self.kinds_of("今天吃什么", "今天吃么"), ["missing"])
        self.assertEqual(self.kinds_of("今天吃什么", "今天吃什什么"), ["extra"])
        self.assertEqual(self.kinds_of("今天吃什么", "今天什吃么"), ["swapped"])
        self.assertEqual(self.kinds_of("今天吃什么", "今天喝什么"), ["wrong"])
        self.assertEqual(self.kinds_of("今天吃什么", "今天吃什么"), [])

    def test_text_that_arrives_late_or_changes_afterwards(self):
        for arrives, expected in ((0, []), (2.0, ["late"])):
            now = [0.0]
            read = lambda: "好" if now[0] >= arrives else ""
            sleep = lambda s: now.__setitem__(0, now[0] + s)
            _, issues = judge.watch(read, lambda: now[0], sleep, "好", 1500, 6000, 300)
            self.assertEqual([i["kind"] for i in issues], expected)
        now = [0.0]
        read = lambda: "好好" if now[0] > 0.1 else "好"
        sleep = lambda s: now.__setitem__(0, now[0] + s)
        _, issues = judge.watch(read, lambda: now[0], sleep, "好", 1500, 6000, 300)
        self.assertEqual([i["kind"] for i in issues], ["changed-later"])


class Harness(unittest.TestCase):
    def test_a_sound_keyboard_passes(self):
        records, board = play()
        self.assertEqual(kinds(records), set())
        self.assertTrue(judge.summarize(records, board.latencies, {}, board.heights)["passed"])

    def test_every_fault_is_caught(self):
        wanted = {"drop": {"missing", "wrong"}, "extra": {"extra", "wrong"}, "swap": {"swapped", "wrong"},
                  "late": {"late"}, "again": {"changed-later"}, "crash": {"crash"}, "shown": {"shown-differs"}}
        for fault, expected in wanted.items():
            with self.subTest(fault=fault):
                records, _ = play(fault, nth=3)
                self.assertTrue(kinds(records) & expected, kinds(records))

    def test_a_line_break_that_sends_is_a_missent_message(self):
        with_newline = [m for m in MESSAGES if "newline" in m.traits]
        records, _ = play("send", messages=with_newline)
        self.assertIn("missent", kinds(records))

    def test_a_keyboard_that_changes_height_fails(self):
        records, board = play("jump")
        self.assertFalse(judge.summarize(records, [], {}, board.heights)["passed"])

    def test_a_wrong_first_candidate_is_picked_and_counted_but_is_not_a_defect(self):
        word = next(t.keys for t in MESSAGES[0].tokens if t.kind == "chinese")
        for dumps in (True, False):
            with self.subTest(dumps=dumps):
                records, board = play(second=[word], dumps=dumps)
                summary = judge.summarize(records, [], {}, board.heights)
                self.assertEqual(kinds(records), set())
                self.assertLess(summary["first_candidate_hit_rate"], 1)
                self.assertGreater(summary["keys_per_char"], judge.summarize(play()[0], [], {}, [1])["keys_per_char"])

    def test_without_a_dump_the_shown_candidate_is_reported_unchecked(self):
        records, board = play(dumps=False)
        self.assertEqual(judge.summarize(records, [], {}, board.heights)["commits_checked_against_candidates"], 0)

    def test_the_dump_line_is_read_and_its_absence_is_none(self):
        line = '  MSIME-DUMP {"preedit": "ni", "candidates": ["你"], "highlight": 0, "page": 0}'
        self.assertEqual(judge.parse_dump("SERVICE x\n" + line)["candidates"], ["你"])
        self.assertIsNone(judge.parse_dump("SERVICE x\n  mActive=true"))


class Personas(unittest.TestCase):
    NAMES = ("quanpin_chat", "nine_one_hand", "heavy_user", "wubi_short", "zhuyin_short", "japanese_short",
             "main_flow")

    def test_each_day_passes_on_a_sound_keyboard_and_fails_on_a_dropped_character(self):
        for name in self.NAMES:
            profile, messages = persona_run.load_persona(name)
            for fault in (None, "drop"):
                with self.subTest(name=name, fault=fault):
                    records, _ = play(fault, nth=3, profile=profile, messages=messages)
                    self.assertEqual(bool(kinds(records)), bool(fault), [r for r in records if r["issues"]][:2])

    def test_encodings(self):
        ni = material.parse("s1 | 你好:nihao 装:zhuang 恩:en")[0].tokens
        self.assertEqual([plan.encode(t, "shuangpin") for t in ni], ["nihc", "vl", "en"])
        self.assertEqual(plan.encode(ni[0], "nine"), "64426")

    def test_the_heavy_day_uses_the_hardware_keyboard_for_some_messages(self):
        profile, messages = persona_run.load_persona("heavy_user")
        day = plan.build(messages, profile, SEED)
        hard = [m for m in day if m.get("input") == "hardware"]
        self.assertTrue(10 < len(hard) < len(day) // 2)
        self.assertTrue(any("（" in m["expect"] for m in hard))


class Replay(unittest.TestCase):
    def test_the_same_seed_types_the_same_thing_and_one_message_alone_too(self):
        day = plan.build(MESSAGES, PROFILE, SEED)
        self.assertEqual(day, plan.build(MESSAGES, PROFILE, SEED))
        self.assertNotEqual(day, plan.build(MESSAGES, PROFILE, SEED + 1))
        self.assertEqual(plan.build(MESSAGES, PROFILE, SEED, {"s050"}), [day[49]])

    def test_the_day_has_slips_rolls_and_interruptions(self):
        day = plan.build(MESSAGES, PROFILE, SEED)
        actions = [a for m in day for s in m["steps"] for a in s["actions"]]
        self.assertTrue(any(a.get("slip") for a in actions))
        self.assertTrue(any(a.get("roll") for a in actions))
        self.assertTrue(any(m["interruption"] for m in day))
        for message in day:
            for step in message["steps"]:
                typed = []
                for action in step["actions"] if "keys" in step else ():
                    key = action["tap"]
                    if key not in ("space", "lang"):
                        typed.pop() if key == "delete" else typed.append(key)
                self.assertEqual("".join(typed), step.get("keys", ""))

    def test_the_plan_file_is_one_header_and_one_line_per_message(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory, "plan.jsonl")
            plan.write(path, plan.build(MESSAGES, PROFILE, SEED), "quanpin_chat", PROFILE, SEED)
            lines = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
        self.assertEqual(lines[0]["format"], "msime-plan/1")
        self.assertEqual(len(lines) - 1, lines[0]["messages"])

    def test_the_shared_vectors_are_what_the_judge_says(self):
        for vector in json.loads((HERE / "judge_vectors.json").read_text(encoding="utf-8")):
            self.assertEqual(judge.differences(vector["expected"], vector["actual"]), vector["issues"])

    def test_material_is_checked(self):
        for bad in ("s1 | 你好:ni", "s1 | 你:xyz", "s1 | 你:ni\ns1 | 你:ni", "s1 |"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                material.parse(bad)


class PreviousRelease(unittest.TestCase):
    def snapshot(self, root, wanted, drop=0):
        state = Path(root, previous.STATE)
        (state / "user").mkdir(parents=True)
        Path(root, "files/MSIME").mkdir(parents=True)
        db = sqlite3.connect(state / "user/msime_user.db")
        db.execute("PRAGMA journal_mode=WAL")
        db.execute("CREATE TABLE user_dictionary_operations(dictionary, key, value, operation)")
        rows = [("pinyin", w["key"], w["word"], "upsert") for w in wanted["words"][drop:]]
        rows += [("pinyin", *p.split(":"), "upsert") for p in wanted["pinned"]]
        rows += [("pinyin", *p.split(":"), "delete") for p in wanted["deleted"]]
        rows += [("quick", k, v, "upsert") for k, v in wanted["quick_phrases"].items()]
        db.executemany("INSERT INTO user_dictionary_operations VALUES (?,?,?,?)", rows)
        db.commit()
        db.close()
        write = lambda path, value: path.write_text(json.dumps(value, ensure_ascii=False), encoding="utf-8")
        write(state / "preferences.json", {"format_version": 1, "preferences": wanted["settings"]})
        write(state / "CommonPhrases.json", {"phrases": [{"text": t} for t in wanted["common_phrases"]]})
        write(Path(root, "files/MSIME/clipboard_history.json"), [{"text": t} for t in wanted["clipboard"]])

    def upgraded(self, root, settings):
        kinds = {bool: "boolean", int: "int"}
        rows = "".join(f'<{kinds[type(v)]} name="{k}" value="{str(v).lower()}" />' for k, v in settings.items())
        Path(root, "shared_prefs").mkdir()
        Path(root, "shared_prefs/msime_settings.xml").write_text(f"<map>{rows}</map>", encoding="utf-8")

    def test_the_plans_have_the_promised_amount_of_data(self):
        heavy = previous.plan("heavy", SEED)
        self.assertEqual(len({w["word"] for w in heavy["words"]}), 2500)
        self.assertEqual((len(heavy["quick_phrases"]), len(heavy["common_phrases"])), (300, 200))

    def test_the_example_of_the_specification(self):
        got = previous.expected_settings({"scheme": "shuangpin", "shuangpin_profile": "ziranma"}, {})
        self.assertEqual([got[k] for k in ("chinese_scheme", "shuangpin_scheme",
                                           "utility.clipboard_history", "opt_learning")], [1, 1, False, True])
        fuzzy = {"fuzzy_pinyin": {"enabled": True, "rules": ["z-zh", "an-ang"]}}
        self.assertEqual(previous.expected_settings(fuzzy, {})["fuzzy_rules"], 65)
        private = previous.expected_settings({"clipboard_history": True}, {"platform.android.incognito": True})
        self.assertFalse(private["utility.clipboard_history"] or private["opt_learning"])

    def test_every_key_the_upgrade_check_looks_for_is_in_the_settings_contract(self):
        contracts = HERE.parents[2] / "contracts" / "settings"
        stored = {setting.get("storage") for path in contracts.glob("*.toml")
                  for setting in tomllib.loads(path.read_text(encoding="utf-8")).get("setting", [])}

        self.assertEqual(set(), set(previous.expected_settings(None, {})) - stored)

    def test_missing_data_changed_files_and_wrong_settings_are_reported(self):
        wanted = previous.plan("ordinary", SEED)
        wanted["settings"] = {"scheme": "shuangpin"}
        with tempfile.TemporaryDirectory() as directory:
            old, short, new = (Path(directory, n) for n in ("old", "short", "new"))
            self.snapshot(old, wanted)
            self.snapshot(short, wanted, drop=2)
            self.assertEqual(previous.not_seeded(wanted, old), [])
            self.assertEqual(len(previous.not_seeded(wanted, short)), 2)
            shutil.copytree(old, new)
            right = previous.expected_settings(wanted["settings"], {})
            self.upgraded(new, right)
            self.assertEqual(previous.problems(old, new), [])
            (new / previous.STATE / "CommonPhrases.json").unlink()
            shutil.rmtree(new / "shared_prefs")
            self.upgraded(new, {**right, "utility.clipboard_history": True})
            self.assertEqual(len(previous.problems(old, new)), 2)


class UpgradeAsTheUserSeesIt(unittest.TestCase):
    def test_sample_keys_follow_the_users_scheme(self):
        heavy = previous.plan("heavy", SEED)
        self.assertEqual(previous_ui.typed(heavy, "shuang'pin"), "udpn")
        self.assertEqual(previous_ui.typed(previous.plan("ordinary", SEED), "ni'hao"), "nihao")

    def test_every_visible_loss_is_listed(self):
        wanted = previous.plan("ordinary", SEED)
        ranks = [{"code": c, "word": w, "kind": k, "rank": None if k == "删过的词" else 2}
                 for c, w, k in previous_ui.samples(wanted)]
        old = {"ranks": ranks, "phrases": {}, "clipboard": ["剪贴内容 0"], "switches": {"记忆新词": "false"},
               "default_ime": "a/b"}
        new = dict(old, phrases={"d000": wanted["quick_phrases"]["d000"]})
        self.assertEqual(previous_ui.differences(wanted, old, new), [])
        worse = [dict(r, rank=3 if r["kind"] != "删过的词" else 1) for r in ranks]
        bad = {"ranks": worse, "phrases": {"d000": "d000"}, "clipboard": [], "switches": {"记忆新词": "true"},
               "default_ime": "c/d"}
        self.assertEqual(len(previous_ui.differences(wanted, old, bad)), len(ranks) + 4)


class CommandLine(unittest.TestCase):
    def test_a_fake_run_writes_results_that_can_be_compared(self):
        with tempfile.TemporaryDirectory() as directory, contextlib.redirect_stdout(io.StringIO()) as out:
            good, bad = Path(directory, "old"), Path(directory, "new")
            self.assertEqual(persona_run.main(["quanpin_chat", "--fake", "--out", str(good)]), 0)
            self.assertEqual(persona_run.main(["quanpin_chat", "--fake", "--fault", "drop", "--out", str(bad)]), 1)
            self.assertIn("replay:", (bad / "summary.md").read_text(encoding="utf-8"))
            persona_run.main(["--compare", str(good / "results.json"), str(bad / "results.json")])
            self.assertIn("only the new build fails", out.getvalue())
            self.assertEqual(json.loads((good / "results.json").read_text(encoding="utf-8"))["summary"]["issues"], {})


if __name__ == "__main__":
    unittest.main()
