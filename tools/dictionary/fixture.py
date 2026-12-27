import os
import sys

from english import phrases
import packed

FILLER = 1500


def records():
    named = [
        packed.Record("ni", "你", 900, aliases=("n",)),
        packed.Record("ni", "尼", 900, aliases=("n",)),
        packed.Record("ni'hao", "你好", 500, aliases=("nh",)),
        packed.Record("ni'hao", "拟好", 20, aliases=("nh",)),
        packed.Record("nan'hai", "男孩", 700, aliases=("nh",)),
        packed.Record("ma", "妈", 30, flags=1, note="ma1"),
        packed.Record("ma", "马", 40),
        packed.Record("the", "the", 23135851162),
        packed.Record("ㄋㄧˇ ㄏㄠˇ", "你好", 5),
        packed.Record("long" + "a" * 200, "long", 1),
    ]
    filler = [packed.Record("p%04d" % i, "w%d" % (i % 700), (i * 7919) % 1000) for i in range(FILLER)]
    return named + filler


WUBI86 = [
    ("k", "口", 90),
    ("k", "中", 100),
    ("ka", "呀", 80),
    ("kb", "啊", 70),
    ("kc", "吧", 60),
    ("ka", "呵", 75),
    ("kaa", "嘎", 999),
    ("wq", "你", 100),
    ("wqa", "低", 90),
    ("wqb", "爷", 80),
    ("wqvb", "你好", 100),
    ("wqvb", "您好", 90),
    ("wqvc", "爹妈", 80),
    ("wqvd", "依然如故", 70),
    ("vbg", "好", 100),
    ("vbga", "好弄", 90),
    ("vbv", "女", 40),
    ("hao", "虚", 100),
    ("wo", "伙", 100),
    ("wftc", "什么", 100),
    ("eedc", "朋友", 100),
    ("jney", "电脑", 100),
    ("jney", "日居月诸", 90),
    ("jney", "早已脱离", 80),
    ("khlg", "中国", 100),
    ("khlg", "跨国", 90),
    ("khlg", "跑车", 80),
    ("khlg", "贵国", 70),
    ("tt", "笔", 100),
    ("aq", "区", 100),
    ("bq", "隐", 100),
    ("cq", "允", 100),
    ("khk", "中", 100),
    ("trnt", "我", 100),
    ("haox", "测试", 100),
    ("bang", "邦城", 100),
    ("neng", "能干", 100),
    ("q", "我", 100),
]

WUBI98 = [
    ("tt", "秩", 100),
    ("trny", "我", 100),
    ("khk", "中", 100),
    ("wftc", "什么", 100),
    ("khlg", "中国", 100),
    ("khlg", "跑车", 80),
]


WUBI_MANY = [
    ("m" + a + b, "m" + a + b + tail, weight)
    for a in "abc"
    for b in "abcdefghijklmnopqrstuvwxy"
    for tail, weight in (("甲", 10), ("乙", 5))
]

PHRASES = [
    "according to\t根据；按照",
    "in spite of\t不管",
    "a lot\t许多",
    "a lot of\t很多",
    "ice cream\t冰淇淋",
    "ice cream cone\t蛋卷冰淇淋",
    "ice-cream\t冰激凌",
    "2-dimensional\t二维的",
    "3-dimensional\t三维的",
    "4-dimensional\t四维的",
    "as well as\t以及",
    "give up\t放弃",
    "hello there",
    "test tube\t试管",
]


def english(word, fillers):
    return [packed.Record("bb", "filler%d" % i, 1000) for i in range(fillers)] + [packed.Record("qqzzqq", word, 1000)]


if __name__ == "__main__":
    here = os.path.dirname(os.path.abspath(__file__))
    target = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "..", "..", "tests", "resources")
    packed.write(os.path.join(target, "fixture.msd"), records())
    packed.write(os.path.join(target, "english_before.msd"), english("Before", 0))
    packed.write(os.path.join(target, "english_after.msd"), english("After", 200))
    for name, rows in (("wubi86_fixture.msd", WUBI86), ("wubi98_fixture.msd", WUBI98), ("wubi_many_fixture.msd", WUBI_MANY)):
        packed.write(os.path.join(target, name), [packed.Record(*row) for row in rows])
    packed.write(os.path.join(target, "phrases_fixture.msd"), phrases(PHRASES))
