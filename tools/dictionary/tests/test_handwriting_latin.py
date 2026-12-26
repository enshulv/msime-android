import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "handwriting_latin"))

import samples  # noqa: E402


class HandwritingLatinSamples(unittest.TestCase):
    def glyphs(self):
        return samples.load_glyphs()

    def test_every_class_has_strokes_from_the_hershey_font(self):
        glyphs = self.glyphs()
        self.assertEqual(len(samples.LABELS), len(set(samples.LABELS)))
        for label in "AZaz09?!:;-()@#%&":
            self.assertIn(label, samples.LABELS)
        for label in samples.LABELS:
            self.assertTrue(glyphs[label], label)
        self.assertEqual(3, len(glyphs["A"]))
        self.assertEqual(1, len(glyphs["o"]))

    def test_marks_that_differ_only_by_size_or_place_are_left_out(self):
        for label in ".,'_ ":
            self.assertNotIn(label, samples.LABELS)

    def test_ink_is_placed_the_way_the_keyboard_places_it(self):
        placed = samples.place([[(0.0, 0.0), (10.0, 20.0)]])
        self.assertEqual([[(300, 100), (700, 900)]], placed)
        self.assertEqual([[(500, 500), (500, 500)]], samples.place([[(3.0, 3.0), (3.0, 3.0)]]))

    def test_samples_repeat_for_the_same_seed_and_differ_between_splits(self):
        first = samples.lines("train", 2)
        self.assertEqual(first, samples.lines("train", 2))
        self.assertEqual(2 * len(samples.LABELS), len(first))
        self.assertFalse(set(first) & set(samples.lines("held-out", 2)))
        for line in first:
            label, strokes = line.split("\t")
            self.assertIn(label, samples.LABELS)
            for stroke in strokes.split(";"):
                values = [int(value) for value in stroke.split()]
                self.assertEqual(0, len(values) % 2)
                self.assertTrue(all(0 <= value <= 1000 for value in values))


if __name__ == "__main__":
    unittest.main()
