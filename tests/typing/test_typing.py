import statistics
import unittest

import device
import keys
import report
import touches

SENTENCES = touches.load_sentences()
MANY = SENTENCES * 20


def medium(finger, pace="平常", contact="medium"):
    return touches.Profile("probe", finger, contact, pace)


def document(profile, sentences=MANY, seed=7):
    return touches.generate(sentences, seed, [profile])


def outside_share(doc):
    strokes = [s for c in doc["cases"] for s in c["strokes"] if not s["injected"]]
    return sum(abs(s["dx"]) > 0.5 or abs(s["dy"]) > 0.5 for s in strokes) / len(strokes)


def injected_share(doc, kind):
    letters = sum(len(c["pinyin"]) for c in doc["cases"])
    return sum(c["errors"].count(kind) for c in doc["cases"]) / letters


class Generator(unittest.TestCase):
    def test_the_same_seed_writes_the_same_bytes(self):
        first = touches.dump(touches.generate(SENTENCES, 3))
        self.assertEqual(first, touches.dump(touches.generate(SENTENCES, 3)))
        self.assertNotEqual(first, touches.dump(touches.generate(SENTENCES, 4)))

    def test_misses_match_each_posture_in_the_study(self):
        for finger, share in (("index", 0.0792), ("thumb", 0.0659), ("thumbs", 0.1069)):
            self.assertAlmostEqual(outside_share(document(medium(finger))), share, delta=0.015, msg=finger)

    def test_pace_and_contact_size_move_the_misses(self):
        steady, normal, hurried = (outside_share(document(medium("thumb", p))) for p in ("稳", "平常", "赶"))
        self.assertLess(steady, normal - 0.02)
        self.assertGreater(hurried, normal + 0.04)
        self.assertGreater(outside_share(document(medium("thumb", contact="large"))), normal + 0.01)

    def test_two_thumbs_and_one_finger_lean_opposite_ways_on_the_left(self):
        def left_lean(finger):
            doc = document(medium(finger))
            return statistics.mean(s["dx"] for c in doc["cases"] for s in c["strokes"] if keys.hand(s["key"]) < 0)

        self.assertLess(left_lean("thumbs"), -0.02)
        self.assertGreater(left_lean("thumb"), 0.02)

    def test_injected_errors_come_at_the_published_shares(self):
        doc = document(medium("thumb"), SENTENCES * 100)
        for kind, share in (("extra", 0.0097), ("omit", 0.0094), ("swap", 0.0008)):
            self.assertAlmostEqual(injected_share(doc, kind), share, delta=share * 0.2, msg=kind)
        large = document(medium("thumb", contact="large"), SENTENCES * 100)
        self.assertGreater(injected_share(large, "extra"), 0.0097 * 1.4)

    def test_a_slower_typist_misses_adds_and_swaps_fewer_keys(self):
        for pace, factor in (("稳", 0.4), ("赶", 1.6)):
            doc = document(medium("thumb", pace), SENTENCES * 100)
            for kind, share in (("extra", 0.0097), ("omit", 0.0094), ("swap", 0.0008)):
                self.assertAlmostEqual(injected_share(doc, kind), share * factor, delta=share * factor * 0.3,
                                       msg=f"{pace} {kind}")

    def test_only_keeps_the_sentences_with_that_one_error_untouched(self):
        whole = document(medium("thumb"))
        for kind in ("extra", "omit", "swap"):
            kept = touches.only(whole, kind)["cases"]
            self.assertTrue(kept)
            self.assertEqual(kept, [c for c in whole["cases"] if set(c["errors"]) == {kind}])

    def test_every_injected_error_is_the_kind_it_says(self):
        for case in document(medium("thumbs"), SENTENCES * 100)["cases"]:
            strokes, meant = case["strokes"], case["pinyin"]
            self.assertEqual(len(strokes), len(meant) - case["errors"].count("omit") + case["errors"].count("extra"))
            for at, stroke in enumerate(strokes):
                if stroke["injected"] == "extra":
                    before = strokes[at - 1]["key"]
                    self.assertTrue(stroke["key"] == before or keys.adjacent(stroke["key"], before))
            swapped = [s["key"] for s in strokes if s["injected"] == "swap"]
            for first, second in zip(swapped[::2], swapped[1::2]):
                self.assertNotEqual(keys.hand(first), keys.hand(second))
                self.assertIn(second + first, meant)


def case(pinyin, text, errors=(), shift=None):
    strokes = [dict(key=c, dx=0.0, dy=0.0, hold=50, gap=80, drift=0.0, angle=0, injected=None) for c in pinyin]
    if shift:
        strokes[0].update(dx=shift)
    return dict(profile="p", pinyin=pinyin, text=text, strokes=strokes, errors=list(errors))


class Scoring(unittest.TestCase):
    def test_a_touch_is_read_as_the_key_it_lands_on_with_its_neighbours_weighed(self):
        letters, evidence = keys.read(case("s", "是", shift=0.0)["strokes"], 1.5)
        self.assertEqual(letters, "s")
        self.assertEqual([key for key, _ in evidence[0]][:2], ["a", "d"])
        letters, evidence = keys.read(case("s", "是", shift=0.62)["strokes"], 1.5)
        self.assertEqual(letters, "d")
        self.assertEqual(evidence[0][0][0], "s")
        self.assertEqual(evidence[0][0][1], 40)

    def test_figures_are_split_by_tier_and_by_kind_of_error(self):
        cases = [case("ni", "你"), case("hao", "好", ["omit"]), case("s", "是", shift=0.62)]
        results = [dict(top=["你"], ms=[1.0, 3.0]), dict(top=["和", "好"], ms=[2.0]), dict(top=[], ms=[2.0])]
        table = report.summarize(cases, report.outcomes(cases, results))
        self.assertEqual((table["p"]["n"], table["p"]["first"], table["p"]["top3"]), (3, 1, 2))
        self.assertEqual(table["p"]["ms_mean"], 2.0)
        self.assertEqual({kind: row["n"] for kind, row in table["p"]["by_error"].items()},
                         {"无错": 1, "omit": 1, "落到别的键": 1})

    def test_two_runs_over_one_set_of_touches_list_what_moved(self):
        cases = [case("ni", "你"), case("hao", "好")]
        old = report.outcomes(cases, [dict(top=["你"], ms=[1]), dict(top=["号"], ms=[1])])
        new = report.outcomes(cases, [dict(top=["尼"], ms=[1]), dict(top=["好"], ms=[1])])
        better, worse = report.compare(old, new)
        self.assertEqual([row["text"] for row in better], ["好"])
        self.assertEqual([row["got"] for row in worse], ["尼"])


LAYOUT = dict(corners=dict(top_left=[0, 1000], top_right=[1000, 1000], bottom_left=[0, 1450], bottom_right=[1000, 1450]),
              row_offsets=[0, 0.5, 1.5], space=[500, 1600], delete=[950, 1375])


class FakeDevice:
    def __init__(self, words):
        self.words, self.composing, self.text, self.holds = words, "", "", []

    def shell(self, script):
        if script.startswith("wm density"):
            return "Physical density: 320\n"
        if script.startswith("uiautomator"):
            return ('<hierarchy><node class="android.widget.EditText" focused="true" text="%s"/></hierarchy>'
                    % (self.text + self.composing or "提示"))
        for command in script.split(";"):
            word = command.split()
            if word[:2] == ["input", "keycombination"]:
                self.composing = self.text = ""
            elif word[:2] in (["input", "swipe"], ["input", "tap"]):
                self.touch(float(word[2]), float(word[3]))
                self.holds.append(int(word[6]) if word[1] == "swipe" else 0)
        return ""

    def touch(self, x, y):
        if y > 1500:
            self.text += self.words.get(self.composing, self.composing)
            self.composing = ""
        else:
            self.composing += next(c for c, (cx, cy) in keys.CENTERS.items()
                                   if abs(x / 100 - cx) <= 0.5 and abs((y - 1000) / 150 - cy) <= 0.5)


class Device(unittest.TestCase):
    def test_a_layout_maps_key_units_onto_the_screen(self):
        self.assertEqual(device.point(LAYOUT, keys.CENTERS["q"]), (50, 1075))
        self.assertEqual(device.point(LAYOUT, keys.CENTERS["z"]), (200, 1375))
        moved = dict(LAYOUT, row_offsets=[0, 0.25, 1.0])
        self.assertEqual(device.point(moved, keys.CENTERS["z"]), (150, 1375))

    def test_the_same_touches_are_played_and_the_field_read_back(self):
        fake = FakeDevice({"nihao": "你好"})
        results = device.play(fake, LAYOUT, [case("nihao", "你好"), case("wo", "我")], settle=0)
        self.assertEqual([r["top"] for r in results], [["你好"], ["wo"]])
        self.assertIn(50, fake.holds)


if __name__ == "__main__":
    unittest.main()
