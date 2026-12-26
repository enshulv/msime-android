import os
import sys
import unittest

from support import ROOT

sys.path.insert(0, os.path.join(ROOT, "tools", "dictionary"))

import packed  # noqa: E402

ASSETS = os.path.join(ROOT, "app", "src", "main", "assets", "dict")
COMMON_WORDS = 1000
SHIPPED_LIMIT = 6 << 20
FIRST_ENGLISH = {
    "的": "aux. (marks possession or description)", "好": "adj. good", "一个": "num. one", "东西": "n. thing",
    "回答": "v. to answer", "不要": "adv. don't", "你好": "int. hello", "谢谢": "v. to thank", "一点": "num. a little",
    "成为": "v. to become", "大": "adj. big", "数据": "n. data", "主要": "adj. main", "当然": "adv. of course",
    "所有": "adj. all", "直接": "adj. direct", "两个": "num. two", "很多": "adj. many", "姑娘": "n. girl",
    "书架": "bookshelf", "批评": "criticism", "工厂": "factory",
}
FIRST_CHINESE = {
    "can": "能", "the": "那", "turkey": "火鸡", "pm": "下午", "is": "是", "be": "是", "well": "好", "may": "可以",
    "will": "将", "open": "打开", "still": "仍然", "right": "对的", "just": "刚刚", "like": "相似的", "mean": "意思是",
}


def entries(name):
    return packed.read(os.path.join(ASSETS, name))


class CommonEnglishWordsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        ranked = sorted(entries("english.msd"), key=lambda entry: -entry.weight)
        cls.common = list(dict.fromkeys(entry.code for entry in ranked))[:COMMON_WORDS]

    def assertCovers(self, table, share):
        known = {entry.code for entry in entries(table)}
        missing = [word for word in self.common if word not in known]
        self.assertLessEqual(len(missing), round(COMMON_WORDS * (1 - share)), "%s lacks %s" % (table, missing[:40]))

    def test_the_gloss_table_has_the_common_words(self):
        self.assertCovers("english_gloss.msd", 0.98)

    def test_the_phonetics_table_has_the_common_words(self):
        self.assertCovers("english_phonetics.msd", 0.95)

    def test_the_two_tables_stay_small(self):
        total = sum(os.path.getsize(os.path.join(ASSETS, name))
                    for name in ("english_gloss.msd", "english_phonetics.msd"))
        self.assertLessEqual(total, SHIPPED_LIMIT)


class FirstSenseTest(unittest.TestCase):
    def assertLeadsWith(self, table, expected, first):
        senses = {}
        for entry in entries(table):
            senses.setdefault(entry.code, []).append((-entry.weight, entry.text))
        found = {word: first(sorted(senses[word])[0][1]) for word in expected if word in senses}
        self.assertEqual(found, expected)

    def test_common_chinese_words_lead_with_their_everyday_english(self):
        self.assertLeadsWith("chinese_gloss.msd", FIRST_ENGLISH, lambda text: text.split("; ")[0])

    def test_common_english_words_lead_with_their_everyday_chinese(self):
        self.assertLeadsWith("english_gloss.msd", FIRST_CHINESE, lambda text: text.split("；")[0])


class CommonChineseWordsTest(unittest.TestCase):
    def test_the_chinese_gloss_table_has_the_common_words(self):
        weights = {}
        for entry in entries("pinyin.msd"):
            weights[entry.text] = max(weights.get(entry.text, 0), entry.weight)
        common = sorted(weights, key=lambda word: (-weights[word], word))[:COMMON_WORDS]
        known = {entry.code for entry in entries("chinese_gloss.msd")}
        missing = [word for word in common if word not in known]
        self.assertLessEqual(len(missing), round(COMMON_WORDS * (1 - 0.97)), "chinese_gloss.msd lacks %s" % missing[:40])


if __name__ == "__main__":
    unittest.main()
