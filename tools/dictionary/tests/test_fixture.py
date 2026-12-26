import os
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))

import fixture
import packed


class CommittedFixture(unittest.TestCase):
    def test_reader_fixture_matches_what_the_writer_produces_now(self):
        committed = os.path.join(HERE, "..", "..", "..", "tests", "resources", "fixture.msd")
        with tempfile.TemporaryDirectory() as directory:
            fresh = os.path.join(directory, "fixture.msd")
            packed.write(fresh, fixture.records())
            with open(fresh, "rb") as a, open(committed, "rb") as b:
                self.assertEqual(a.read(), b.read())


if __name__ == "__main__":
    unittest.main()
