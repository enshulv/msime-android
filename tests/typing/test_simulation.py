import collections
import contextlib
import io
import json
import math
import os
import re
import tempfile
import unittest

import check
import events
import geometry
import longrun
import model
import scenarios
import score
import spelling
import touches

GEOMETRY = geometry.load()
KOTLIN = os.path.join(spelling.REPO, "app", "src", "main", "java", "app", "msime", "android", "keyboard",
                      "KeyboardLayouts.kt")
KEY_NAMES = {"symbolsKey": "sym", "KeyAction.NumberGrid": "123", "KeyAction.Punctuation(',')": "，",
             "KeyAction.Space": "space", "KeyAction.Punctuation('.')": "。", "KeyAction.Language": "lang",
             "KeyAction.Enter": "enter"}
WEIGHT = re.compile(r"\b[A-Z_]+_WEIGHT\b|\d+(?:\.\d+)?f(?: / \d+(?:\.\d+)?f)?")


def kotlin_source():
    with open(KOTLIN, encoding="utf-8") as source:
        return source.read()


def kotlin_constant(name):
    value = re.search(rf"const val {name} = ([^\n]+)", kotlin_source()).group(1)
    numbers = [float(part) for part in value.replace("f", "").split("/")]
    return numbers[0] / numbers[1] if len(numbers) > 1 else numbers[0]


def kotlin_keys(block):
    keys = []
    for line in block.splitlines():
        found = [name for marker, name in KEY_NAMES.items() if marker in line]
        if found:
            weight = WEIGHT.findall(line)[-1]
            if weight.endswith("_WEIGHT"):
                keys.append((found[0], kotlin_constant(weight)))
            else:
                numbers = [float(part) for part in weight.replace("f", "").split("/")]
                keys.append((found[0], numbers[0] / numbers[1] if len(numbers) > 1 else numbers[0]))
    return keys


def kotlin_bottom_rows():
    source = kotlin_source()
    letters = source.split("private fun bottomRow(): List<Key> = row(")[1].split("\n    )")[0]
    nine = source.split("fun nineKey()")[1].split("fun fourteenKey()")[0].rsplit("row(", 1)[1]
    return {"letters": kotlin_keys(letters), "nine": kotlin_keys(nine)}
RARE_CLASSES = ("neighbor", "omit", "extra", "swap", "slide", "overlap")
GHOSTS = ("ghost_pad", "ghost_palm", "ghost_thumb", "ghost_brush")


def suite(**options):
    options.setdefault("limit", 6)
    options.setdefault("seed", 3)
    return scenarios.generate(GEOMETRY, **options)


def text_of(doc):
    return scenarios.dump(doc)


def happened(doc):
    found = collections.Counter()
    for case in doc["cases"]:
        found.update(case["errors"])
        found.update(ghost["kind"] for ghost in case["ghosts"])
    return found


def alone(kind, strength, keyboard="pinyin26", limit=40, postures=("两拇指", "右手单拇指")):
    return scenarios.isolated(GEOMETRY, seed=5, kind=kind, strength=strength, keyboard=keyboard,
                              limit=limit, postures=postures)


def long(**options):
    options.setdefault("seed", 2)
    options.setdefault("keys", 1500)
    options.setdefault("every", 200)
    return longrun.generate(GEOMETRY, **options)


def strokes_of(doc):
    return [touch for case in doc["cases"] for touch in case["touches"]]


class Geometry(unittest.TestCase):
    def test_keys_are_placed_from_the_data_file_and_a_replacement_file_moves_them(self):
        keys = GEOMETRY.keys("qwerty")
        self.assertLess(keys["q"][0], keys["w"][0])
        self.assertLess(keys["q"][1], keys["a"][1])
        with open(geometry.DEFAULT, encoding="utf-8") as source:
            data = json.load(source)
        data["layouts"]["qwerty"]["side_dp"] = 40
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "other.json")
            with open(path, "w", encoding="utf-8") as target:
                json.dump(data, target)
            moved = geometry.load(path)
        self.assertGreater(moved.keys("qwerty")["q"][0], keys["q"][0])
        other = scenarios.generate(moved, seed=3, limit=2, groups=("basic",), keyboards=["pinyin26"])
        same = suite(limit=2, groups=("basic",), keyboards=["pinyin26"])
        self.assertNotEqual(text_of(other["pinyin26"]), text_of(same["pinyin26"]))

    def test_the_bottom_rows_match_the_app_source_in_names_and_weights(self):
        app = kotlin_bottom_rows()
        for name, layout in GEOMETRY.data["layouts"].items():
            if name not in ("zhuyin", "numberpage", "numbergrid"):
                self.assert_row(layout["rows"][-1], app["nine" if name == "nine" else "letters"], name)

    def test_the_combined_geometry_matches_the_app_when_the_two_keys_are_joined(self):
        joined = geometry.load(os.path.join(os.path.dirname(geometry.DEFAULT), "geometry-combined.json"))
        self.assertEqual(joined.digits_page, "numberpage")
        for name, kind in (("qwerty", "letters"), ("jis", "letters"), ("nine", "nine")):
            rows = dict(kotlin_bottom_rows()[kind])
            freed = rows.pop("sym") + rows["123"] - kotlin_constant("COMBINED_WEIGHT")
            rows["123"] = kotlin_constant("COMBINED_WEIGHT")
            rows["space"] += freed
            self.assert_row(joined.data["layouts"][name]["rows"][-1], list(rows.items()), name)
        used = {key for case in scenarios.generate(joined, groups=("ops",))["ops-pinyin26"]["cases"]
                for key in case["intent"]}
        self.assertIn("numberpage:3", used)

    def assert_row(self, row, expected, name):
        self.assertEqual([key for key, _ in row], [key for key, _ in expected], name)
        for (key, weight), (_, wanted) in zip(row, expected):
            self.assertAlmostEqual(weight, wanted, places=4, msg=f"{name} {key}")

    def test_the_side_column_shows_what_fits_and_scrolls_to_the_rest(self):
        top, scrolled = GEOMETRY.keys("numbergrid"), GEOMETRY.keys("numbergrid", scroll=7)
        self.assertIn("%", top)
        self.assertNotIn(":", top)
        self.assertEqual(scrolled[":"], top["/"])

    def test_a_bigger_phone_and_a_taller_keyboard_make_bigger_keys(self):
        def size(phone, height):
            box = GEOMETRY.keys("qwerty", phone, height)["g"]
            return box[2] - box[0], box[3] - box[1]

        self.assertLess(size("compact", 1.0)[0], size("large", 1.0)[0])
        self.assertLess(size("reference", 1.0)[1], size("reference", 1.2)[1])

    def test_broken_geometry_is_refused_with_the_reason(self):
        for broken, word in (({"phones": {}, "layouts": {}}, "candidate_bar"),
                             ({"candidate_bar": {}, "phones": {}, "layouts": {"qwerty": {"rows": []}}}, "qwerty")):
            with tempfile.TemporaryDirectory() as folder:
                path = os.path.join(folder, "broken.json")
                with open(path, "w", encoding="utf-8") as target:
                    json.dump(broken, target)
                with self.assertRaisesRegex(ValueError, word):
                    geometry.load(path)
        with self.assertRaisesRegex(ValueError, "watch"):
            GEOMETRY.keys("qwerty", "watch")


class Spelling(unittest.TestCase):
    def test_every_engine_shuangpin_scheme_and_wubi_version_is_a_keyboard(self):
        profiles = spelling.shuangpin_profiles()
        self.assertEqual(len(profiles), spelling.engine_scheme_count())
        for name in profiles:
            self.assertIn(f"shuangpin-{name}", spelling.KEYBOARDS)
        for name in ("wubi86", "wubi98", "wubixsj"):
            self.assertIn(name, spelling.KEYBOARDS)
            self.assertTrue(spelling.spell(name, "我们", "wo men"))

    def test_shuangpin_codes_follow_the_engine_table_of_each_scheme(self):
        self.assertEqual(spelling.spell("shuangpin-xiaohe", "中", "zhong"), ["v", "s"])
        self.assertEqual(spelling.spell("shuangpin-ziranma", "好", "hao"), ["h", "k"])
        for name in spelling.shuangpin_profiles():
            self.assertEqual(len(spelling.spell(f"shuangpin-{name}", "中月", "zhong yue")), 4, name)

    def test_the_semicolon_has_a_key_of_its_own_where_a_scheme_needs_it(self):
        needing = [f"shuangpin-{name}" for name, profile in spelling.shuangpin_profiles().items()
                   if ";" in profile["finals"].values()]
        self.assertEqual(len(needing), 3)
        for keyboard in needing:
            self.assertEqual(spelling.spell(keyboard, "听", "ting")[1], ";")
            self.assertIn(";", GEOMETRY.keys(spelling.layout_of(keyboard)))
        self.assertNotIn(";", GEOMETRY.keys(spelling.layout_of("shuangpin-xiaohe")))

    def test_every_phrase_can_be_typed_on_every_keyboard(self):
        for name in spelling.KEYBOARDS:
            keys = GEOMETRY.keys(spelling.layout_of(name))
            for text, reading in scenarios.phrases(name):
                pressed = spelling.spell(name, text, reading)
                self.assertTrue(pressed, (name, text))
                self.assertFalse(set(pressed) - set(keys), (name, text))

    def test_an_unknown_keyboard_is_refused(self):
        with self.assertRaisesRegex(ValueError, "dvorak"):
            spelling.spell("dvorak", "好", "hao")


class Suite(unittest.TestCase):
    def test_the_same_seed_writes_the_same_bytes(self):
        first = {name: text_of(doc) for name, doc in suite(limit=2).items()}
        self.assertEqual(first, {name: text_of(doc) for name, doc in suite(limit=2).items()})
        self.assertNotEqual(first["pinyin26"], text_of(suite(limit=2, seed=4)["pinyin26"]))

    def test_one_keyboard_alone_writes_what_it_writes_inside_the_whole_suite(self):
        whole = suite(limit=2, groups=("basic",))
        single = suite(limit=2, groups=("basic",), keyboards=["nine"])
        self.assertEqual(text_of(whole["nine"]), text_of(single["nine"]))

    def test_several_processes_write_the_same_bytes_as_one(self):
        alone, shared = (suite(limit=1, keyboards=["pinyin26", "nine"], jobs=jobs) for jobs in (1, 3))
        self.assertEqual({name: text_of(doc) for name, doc in alone.items()},
                         {name: text_of(doc) for name, doc in shared.items()})

    def test_basic_scenarios_cross_every_posture_and_pace_on_every_keyboard(self):
        documents = suite(limit=1, groups=("basic",))
        self.assertEqual(set(documents) - {"engine-pinyin26"}, set(spelling.KEYBOARDS))
        for name, doc in documents.items():
            profiles = {case["profile"] for case in doc["cases"]}
            self.assertEqual(len(profiles), len(model.POSTURES) * len(model.PACES), name)

    def test_operation_scenarios_use_the_candidate_bar_delete_and_the_number_page(self):
        documents = suite(groups=("ops",), limit=None)
        self.assertEqual(set(documents), {"ops-pinyin26", "ops-nine"})
        used = {key for case in documents["ops-pinyin26"]["cases"] for key in case["intent"]}
        for wanted in ("pinyin26:cand2", "pinyin26:del", "pinyin26:123", "numbergrid:3", "numbergrid:letters",
                       "numbergrid::", "pinyin26:。", "pinyin26:lang"):
            self.assertIn(wanted, used)
        nine = {key for case in documents["ops-nine"]["cases"] for key in case["intent"]}
        for wanted in ("nine:？", "nine:，", "numbergrid:(", "numbergrid:)"):
            self.assertIn(wanted, nine)

    def test_long_presses_downward_swipes_and_column_scrolls_show_in_the_touches(self):
        cases = suite(groups=("ops",), limit=None, items=["all=0"])["ops-pinyin26"]["cases"]
        gestures = collections.defaultdict(list)
        for case in cases:
            for stroke in case["strokes"]:
                if "gesture" in stroke:
                    gestures[stroke["gesture"]].append(stroke)
        self.assertEqual(set(gestures), {"long_press", "swipe_down", "scroll"})
        for stroke in gestures["long_press"]:
            self.assertEqual(stroke["key"], "。")
            self.assertGreater(stroke["hold"], 300)
        for stroke in gestures["swipe_down"]:
            self.assertIn(stroke["key"], ("k", "l"))
            self.assertGreaterEqual(stroke["up"][1] - stroke["mm"][1], 4.45)
        for stroke in gestures["scroll"]:
            self.assertLess(stroke["up"][1] - stroke["mm"][1], -10)
        self.assertTrue(events.lines(
            next(c for c in cases if c["operation"] == "时间"), "pinyin26", GEOMETRY))

    def test_the_engine_export_is_readable_by_the_scoring_tool(self):
        doc = suite(groups=("basic",), keyboards=["pinyin26"])["engine-pinyin26"]
        self.assertEqual(doc["format"], 1)
        for case in doc["cases"]:
            for stroke in case["strokes"]:
                self.assertEqual(set(stroke), {"key", "dx", "dy", "hold", "gap", "drift", "angle", "injected"})
                self.assertRegex(stroke["key"], "^[a-z]$")

    def test_every_injected_file_given_to_the_engine_types_something_different(self):
        documents = suite(groups=("injection",), limit=None)
        exported = {name: doc for name, doc in documents.items() if name.startswith("engine-injection-")}
        self.assertEqual({name.removeprefix("engine-injection-") for name in exported},
                         set(model.NOISE) - {"scatter", "overlap", "slide"} | {"extreme"})
        for name, doc in exported.items():
            aspect = doc["key_mm"][1] / doc["key_mm"][0]
            clean = [dict(strokes=[dict(key=c, dx=0.0, dy=0.0) for c in case["pinyin"]]) for case in doc["cases"]]
            self.assertTrue(any(score.line(case, aspect, True) != score.line(meant, aspect, True)
                                for case, meant in zip(doc["cases"], clean)), name)

    def test_bad_requests_are_refused(self):
        with self.assertRaisesRegex(ValueError, "dvorak"):
            suite(keyboards=["dvorak"])
        with self.assertRaisesRegex(ValueError, "typo"):
            model.noise(["typo=2"])
        with self.assertRaisesRegex(ValueError, "omit"):
            model.noise(["omit=-1"])
        with self.assertRaisesRegex(ValueError, "omit"):
            model.noise(["omit=lots"])
        with self.assertRaisesRegex(ValueError, "limit"):
            suite(limit=0)


class Injection(unittest.TestCase):
    def test_each_class_alone_injects_that_class_and_nothing_else(self):
        for kind in RARE_CLASSES + GHOSTS:
            found = happened(alone(kind, 8))
            self.assertGreater(found[kind], 0, kind)
            self.assertEqual(set(found), {kind}, kind)

    def test_each_class_turns_up_more_often_when_it_is_turned_up(self):
        for kind in RARE_CLASSES + GHOSTS:
            low = happened(alone(kind, 2, limit=80))[kind]
            high = happened(alone(kind, 10, limit=80))[kind]
            self.assertGreater(high, low, kind)

    def test_a_class_at_zero_strength_never_happens(self):
        for kind in RARE_CLASSES + GHOSTS:
            self.assertFalse(happened(alone(kind, 0)), kind)

    def test_neighbour_touches_come_from_all_eight_sides_and_land_on_another_key(self):
        doc = alone("neighbor", 20, limit=80)
        sides = set()
        for case in doc["cases"]:
            for stroke in case["strokes"]:
                if stroke["injected"]:
                    sides.add(stroke["injected"].split(":")[1])
                    self.assertNotEqual(stroke["hit"], stroke["key"])
                else:
                    self.assertEqual(stroke["hit"], stroke["key"])
        self.assertEqual(sides, {"N", "NE", "E", "SE", "S", "SW", "W", "NW"})

    def test_omitted_extra_swapped_sliding_and_overlapping_keys_show_in_the_touches(self):
        for case in alone("omit", 20)["cases"]:
            self.assertEqual(len(case["strokes"]), len(case["intent"]) - case["errors"].count("omit"))
        for case in alone("extra", 20)["cases"]:
            self.assertEqual(len(case["strokes"]), len(case["intent"]) + case["errors"].count("extra"))
        for case in alone("swap", 40, limit=80)["cases"]:
            typed = [stroke["key"] for stroke in case["strokes"]]
            self.assertEqual(sorted(typed), sorted(case["intent"]))
            self.assertEqual(typed != case["intent"], "swap" in case["errors"])
        slid = alone("slide", 20)["cases"]
        travel = [math.dist(s["mm"], s["up"]) for case in slid for s in case["strokes"]]
        self.assertGreater(sum(t >= 2 for t in travel), 0)
        overlapping = 0
        for case in alone("overlap", 8, postures=("两拇指",))["cases"]:
            strokes = case["strokes"]
            here = sum(b["at"] < a["at"] + a["hold"] for a, b in zip(strokes, strokes[1:]))
            self.assertEqual(here, case["errors"].count("overlap"))
            overlapping += here
        self.assertGreater(overlapping, 0)

    def test_isolated_documents_with_no_noise_hit_every_key_dead_centre(self):
        for case in alone("omit", 0)["cases"]:
            self.assertEqual([s["hit"] for s in case["strokes"]], case["intent"])
            self.assertEqual(case["ghosts"], [])


class LongScript(unittest.TestCase):
    def test_the_same_seed_writes_the_same_bytes_and_a_replayed_timeline_does_too(self):
        options = dict(changes=longrun.CHANGES, bad=longrun.BAD)
        first = long(**options)
        self.assertEqual(longrun.dump(first), longrun.dump(long(**options)))
        self.assertNotEqual(longrun.dump(first), longrun.dump(long(seed=3, **options)))
        replayed = long(timeline=first["events"], **options)
        self.assertEqual(longrun.dump(first), longrun.dump(replayed))

    def test_it_types_the_asked_number_of_keys(self):
        doc = long(keys=3000)
        meant = sum(len(case["intent"]) for case in doc["cases"])
        self.assertGreaterEqual(meant, 3000)
        self.assertLess(meant, 3100)

    def test_every_kind_of_change_really_happens_and_is_recorded_with_each_touch(self):
        doc = long(changes=longrun.CHANGES, keys=4000)
        for name in longrun.CHANGES:
            seen = {doc["contexts"][case["context"]][name] for case in doc["cases"]}
            self.assertGreater(len(seen), 1, name)
            self.assertTrue([event for event in doc["events"] if event["what"] == name], name)

    def test_only_the_asked_changes_happen(self):
        doc = long(changes=("posture",))
        self.assertEqual({event["what"] for event in doc["events"]}, {"posture"})
        self.assertEqual({context["phone"] for context in doc["contexts"]}, {"reference"})

    def test_changes_stack_without_disturbing_each_other(self):
        def timeline(doc, what):
            return [(e["at"], e["value"]) for e in doc["events"] if e["what"] == what]

        self.assertEqual(timeline(long(changes=("phone",)), "phone"),
                         timeline(long(changes=("phone", "posture")), "phone"))
        both = long(changes=("phone", "height"), keys=3000)
        self.assertTrue([c for c in both["contexts"] if c["phone"] != "reference" and c["height"] != 1.0])

    def test_each_bad_habit_happens_and_leaves_no_false_truth(self):
        doc = long(bad=longrun.BAD, keys=4000, every=150)
        kinds = collections.Counter(touch["kind"] for touch in strokes_of(doc))
        self.assertGreater(kinds["mash"], 0)
        self.assertGreater(kinds["storm"], 0)
        for touch in strokes_of(doc):
            if touch["kind"] in ("mash", "storm") or touch["kind"].startswith("ghost"):
                self.assertIsNone(touch["want"])
        kept = [case for case in doc["cases"] if case.get("kept_wrong")]
        self.assertTrue(kept)
        for case in kept:
            self.assertEqual([t["want"] for t in case["touches"] if t["kind"] == "typed"][-1], "cand2")

    def test_every_touch_carries_the_key_that_was_meant(self):
        doc = long(changes=longrun.CHANGES)
        for case in doc["cases"]:
            meant = [t for t in case["touches"] if t["kind"] == "typed"]
            self.assertTrue(all(t["want"] for t in meant))
            self.assertEqual(len(meant) + case["errors"].count("omit"), len(case["intent"]) + 1)

    def test_one_person_keeps_the_same_lean_and_a_second_person_has_another(self):
        doc = long(changes=("person",), keys=6000, every=1500)
        offsets = collections.defaultdict(list)
        for case in doc["cases"]:
            who = doc["contexts"][case["context"]]["person"]
            offsets[who] += [t["mm"][0] for t in case["touches"] if t["kind"] == "typed" and t["want"] == "e"]
        means = [sum(v) / len(v) for v in offsets.values()]
        self.assertEqual(len(means), 2)
        self.assertGreater(abs(means[0] - means[1]), 0.15)

    def test_a_timeline_that_makes_no_sense_is_refused(self):
        for event, word in (({"at": 0, "what": "weather", "value": "rain"}, "weather"),
                            ({"at": 0, "what": "phone", "value": "watch"}, "watch"),
                            ({"at": -1, "what": "height", "value": 1.0}, "at"),
                            ({"what": "height", "value": 1.0}, "at")):
            with self.assertRaisesRegex(ValueError, word):
                long(timeline=[event])
        with self.assertRaisesRegex(ValueError, "keys"):
            long(keys=0)
        with self.assertRaisesRegex(ValueError, "mood"):
            long(changes=("mood",))


class Calibration(unittest.TestCase):
    def test_the_generator_hits_its_own_targets_and_the_broken_one_does_not(self):
        self.assertEqual(check.failures(GEOMETRY, repeat=4), [])
        self.assertTrue(check.failures(GEOMETRY, repeat=1, broken=True))


class Commands(unittest.TestCase):
    def run_quietly(self, main, arguments):
        with contextlib.redirect_stdout(io.StringIO()):
            main(arguments)

    def test_the_suite_the_long_script_and_the_event_lines_run_from_the_command_line(self):
        with tempfile.TemporaryDirectory() as folder:
            self.run_quietly(scenarios.main, ["--out", folder, "--limit", "1", "--keyboard", "pinyin26"])
            path = os.path.join(folder, "pinyin26.json")
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                events.main([path, "0"])
            self.assertRegex(out.getvalue(), r"(?m)^0 D 0 [\d.]+ [\d.]+ \d+ \d+ [\d.-]+$")
            script = os.path.join(folder, "long.json")
            self.run_quietly(longrun.main, ["--out", script, "--keys", "300", "--changes", "all", "--bad", "all"])
            replay = os.path.join(folder, "replay.json")
            self.run_quietly(longrun.main, ["--out", replay, "--keys", "300", "--changes", "all", "--bad", "all",
                                            "--replay", script])
            with open(script, "rb") as first, open(replay, "rb") as second:
                self.assertEqual(first.read(), second.read())

    def test_a_measured_layout_replaces_the_key_positions_of_the_event_lines(self):
        case = suite(limit=1, groups=("basic",), keyboards=["pinyin26"])["pinyin26"]["cases"][0]
        keys = GEOMETRY.keys("qwerty")
        measured = {"pinyin26": {name: [10, 20] for name in keys}}
        lines = events.lines(case, "pinyin26", GEOMETRY, measured=measured, clean=True).splitlines()
        self.assertEqual({tuple(line.split()[3:5]) for line in lines}, {("10.0", "20.0")})
        with self.assertRaisesRegex(ValueError, "pinyin26"):
            events.lines(case, "pinyin26", GEOMETRY, measured={})


class SharedModel(unittest.TestCase):
    def test_the_small_touch_tool_can_turn_the_same_injections_on(self):
        sentences = touches.load_sentences()
        plain = touches.generate(sentences, 1)
        ghosted = touches.generate(sentences, 1, noise=model.noise(["ghost_brush=10"]))
        self.assertNotIn("ghost", {e for case in plain["cases"] for e in case["errors"]})
        self.assertIn("ghost", {e for case in ghosted["cases"] for e in case["errors"]})


if __name__ == "__main__":
    unittest.main()
