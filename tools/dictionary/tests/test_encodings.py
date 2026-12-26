import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import common


class SourceEncodings(unittest.TestCase):
    def test_utf16_and_utf8_with_bom_and_crlf_read_alike(self):
        import tempfile

        for encoding in ("utf-16", "utf-8-sig", "utf-8"):
            with tempfile.TemporaryDirectory() as directory:
                path = os.path.join(directory, "t.txt")
                with open(path, "wb") as out:
                    out.write("工\ta\r\n戈\ta\r\n".encode(encoding))
                self.assertEqual(list(common.lines(path)), ["工\ta", "戈\ta"], encoding)


if __name__ == "__main__":
    unittest.main()
