import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import prune_model

SOURCE = """\\data\\
ngram 1=6
ngram 2=4

\\1-grams:
-2\t<unk>
-1\t我\t-0.5
-1\t想\t-0.4
-1.5\t我们\t-0.3
-3\t他们\t-0.2
-1\t缺席\t-0.1

\\2-grams:
-0.1\t我 想
-0.2\t我们 想
-4\t想 我
-0.3\t缺席 我

\\end\\
"""


class PruneModelTest(unittest.TestCase):
    def pruned(self, unigrams, bigrams):
        with tempfile.TemporaryDirectory() as work:
            source, target = os.path.join(work, "a.arpa"), os.path.join(work, "b.arpa")
            with open(source, "w", encoding="utf-8") as handle:
                handle.write(SOURCE)
            prune_model.prune(source, target, {"我", "想", "我们", "他们"}, unigrams, bigrams)
            with open(target, encoding="utf-8") as handle:
                return handle.read()

    def test_keeps_every_character_and_the_likeliest_dictionary_words(self):
        text = self.pruned(3, 10)
        self.assertIn("ngram 1=4\n", text)
        self.assertIn("\t我们\t", text)
        self.assertNotIn("他们", text)
        self.assertNotIn("缺席", text)

    def test_a_kept_trigram_gives_its_history_a_backoff(self):
        with tempfile.TemporaryDirectory() as work:
            source, target = os.path.join(work, "a.arpa"), os.path.join(work, "b.arpa")
            with open(source, "w", encoding="utf-8") as handle:
                handle.write(SOURCE.replace("\\end\\", "\\3-grams:\n-0.05\t我们 想 我\n-0.05\t我 想 我\n\n\\end\\"))
            prune_model.prune(source, target, {"我", "想", "我们"}, 10, 10, 1)
            with open(target, encoding="utf-8") as handle:
                text = handle.read()
        self.assertIn("ngram 3=1\n", text)
        self.assertEqual(1, text.count(" 想 我\n"))

    def test_drops_the_bigrams_that_say_least_and_reweighs_the_backoff(self):
        text = self.pruned(4, 2)
        self.assertIn("ngram 2=2\n", text)
        self.assertIn("-0.1\t我 想\n", text)
        self.assertNotIn("想 我\n", text)
        self.assertIn("-1\t想\t0\n", text)


if __name__ == "__main__":
    unittest.main()
