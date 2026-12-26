# 重度用户那一天之外、要单独核对的几样。用端到端用例的跑法：
#   python3 tests/e2e/run.py --cases tests/e2e/personas/heavy_user_features.py --apk app-debug.apk
#
# 固定位置（把词钉在第几位）应用里没有设置它的界面，只能从旧数据带过来，由升级核对覆盖。
# 读音选择栏的用例要等带九键读音栏的版本，在此之前报 XFAIL。
from cases_features import case, expect

SHUANGPIN_HELPCODE = {"chinese_scheme": 1, "shuangpin_scheme": 0, "helpcode.shuangpin_helpcode": True,
                      "helpcode.shuangpin_helpcode_schema": "xiaohe"}
NINE = {"keyboard_type": 1}

def no_longer_first(session):
    """置顶第三个候选之后，空格上屏的应是汉字且不再是原来的首选。"""
    import time
    from driver import Failure
    time.sleep(1)
    committed = session.result()["committed"]
    session.observed.append({"committed": committed})
    if not committed or committed == "是":
        raise Failure("置顶后首选", "不是「是」的候选", committed)


CASES = [
    case("heavy-helpcode-shuangpin", "helpcode.md §双拼", ("type", "uior"), ("shot", "candidates"),
         ("key", "space"), expect("是", ""), prefs=SHUANGPIN_HELPCODE),
    case("heavy-dark-theme-types", "toolbar-and-keyboard.md §主题", ("shot", "dark"), ("type", "nihao"),
         ("key", "space"), expect("你好", ""), prefs={"keyboard_theme": "pixel_dark"}),
    case("heavy-pinned-word-stays-first", "learning.md §置顶", ("type", "shi"), ("cand_long", 2),
         ("tap_text", "置顶该候选"), ("key", "delete"), ("key", "delete"), ("key", "delete"), ("type", "shi"), ("key", "space"), ("call", no_longer_first)),
    case("heavy-nine-reading-choice", "nine-key.md §选读音与锁定", ("type", "64"), ("tap_text", "mi"),
         ("key", "space"), expect("米", ""), prefs=NINE),
]
CASES[-1]["known_fail"] = "读音选择栏还没有进当前版本"
