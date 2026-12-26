import os
import re
import unittest

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def engine_suite():
    with open(os.path.join(ROOT, "tests", "CMakeLists.txt"), encoding="utf-8") as script:
        return script.read()


class DictionaryToolTests(unittest.TestCase):
    def test_the_ordinary_engine_suite_runs_them_and_the_sanitized_one_does_not(self):
        guarded = re.search(r"^if\(NOT MSIME_SANITIZE\)\n    add_test\(NAME resources\.dictionary_tools_test\n"
                            r".*?tools/dictionary/tests\)\nendif\(\)$", engine_suite(), re.MULTILINE | re.DOTALL)
        self.assertIsNotNone(guarded)
        self.assertRegex(engine_suite(), r'option\(MSIME_SANITIZE "[^"]*" OFF\)')


if __name__ == "__main__":
    unittest.main()
