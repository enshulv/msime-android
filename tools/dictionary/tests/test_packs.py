import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import packed
import packs


def put(seed, relative, text):
    path = os.path.join(seed, *packs.ROOT.split("/"), *relative.split("/"))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as out:
        out.write(text)


class Selection(unittest.TestCase):
    def test_only_files_with_a_stated_license_belong_to_a_pack(self):
        chosen = {
            "计算机类/通用.txt": "disciplines",
            "高职专科/酿酒技术.txt": "disciplines",
            "交叉学科/通用.txt": "disciplines",
            "动漫/缘之空.txt": "works",
            "书籍/三体.txt": "works",
            "品牌/汽车品牌.txt": "places-brands",
            "地理/通用.txt": "places-brands",
            "地理/中国行政区划地名.txt": "places-brands",
            "人类/人名.txt": "names",
            "人类/通用.txt": None,
            "其他/通用.txt": None,
            "自媒体/百大UP主.txt": None,
            "学校/大学名称.txt": None,
        }
        for relative, expected in chosen.items():
            with self.subTest(relative):
                self.assertEqual([p.id for p in packs.PACKS if p.holds(relative)], [expected] if expected else [])


class Build(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.seed = self.directory.name
        put(self.seed, "动漫/甲.txt", "# c\n千寻\tqian'xun\t900\n白龙\tbai'long\t1\n")
        put(self.seed, "电影/乙.txt", "# c\n千寻\tqian'xun\t5\n")
        put(self.seed, "其他/通用.txt", "杂项\tza'xiang\t5\n")
        self.pack = next(p for p in packs.PACKS if p.id == "works")

    def test_words_are_listed_once_and_carry_no_weight_from_the_seed(self):
        target = os.path.join(self.seed, "works.msd")
        packed.write(target, packs.records(self.seed, self.pack))

        entries = packs.entries(target)

        self.assertEqual([("bai'long", "白龙", packs.WEIGHT), ("qian'xun", "千寻", packs.WEIGHT)], entries)

    def test_the_digest_follows_names_and_contents_of_the_selected_files_only(self):
        before = packs.digest(self.seed, self.pack)
        put(self.seed, "其他/通用.txt", "别的\tbie'de\t1\n")
        self.assertEqual(before, packs.digest(self.seed, self.pack))
        put(self.seed, "电影/乙.txt", "# c\n千寻\tqian'xun\t6\n")
        self.assertNotEqual(before, packs.digest(self.seed, self.pack))


if __name__ == "__main__":
    unittest.main()
