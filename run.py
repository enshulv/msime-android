import sys, time, re
from lib import *

boot()
use_ref()
mode = sys.argv[1]
S8 = "womenmingtianyiqiquchifanba"
S12 = "jintiantianqihenhaowomenyiqichuquwanba"
LONG = S12 + "ranhouqukandianyingzaiqubianshangdecantingchiwanfanzuihouzuoditiehuijiaxiuxiyixiazhunbeimingtiandegongzuo"


def reset():
    field()
    time.sleep(1)


def show(tag):
    shot(tag)
    x = dump(tag)
    print(tag, texts(x), flush=True)


if mode == "b-long":
    K = KEYS_B
    reset()
    ime_frame()
    # 1 / 4 / 8 / 12 / 25 / 40 syllables
    typ(K, LONG, "long", every=False, marks=(2, 14, 27, 38, 66, 80, 100, 120))
    swipe(900, 1575, 150, 1575)
    shot("long-strip-swiped")
    reset()
    typ(K, "womenmingtian", "gap-pre", every=False)
    reset()
    typ(K, S8, "full1")
    reset()
    typ(K, "xian", "xian", every=False)
    for w in ("fangan", "xianguo", "tiane", "womenmigntian", "zhegn", "nihoa", "wmmtyqqcf", "zgr", "womenmtyiqi", "nhao", "zhg", "sj"):
        reset()
        typ(K, w, w, every=False)
    reset()
    typ(K, "womenming<<<gmingtian", "del3")
elif mode == "b-touch":
    K = KEYS_B
    reset()
    y1, y2, y3, y4 = 1721, 1868, 2023, 2178
    pts = {"gap-qw": (111, y1), "gap-row12": (164, 1794), "gap-row23": (322, 1945), "gap-row34": (592, 2100),
           "left-of-q": (3, y1), "right-of-p": (1077, y1), "left-of-a": (25, y2), "right-of-l": (1055, y2),
           "top-edge-q": (58, 1650), "above-q": (58, 1635), "below-space": (592, 2250), "below-space2": (592, 2290),
           "gap-shift-z": (150, y3), "gap-m-del": (922, y3), "gap-as": (165, y2)}
    for name, p in pts.items():
        reset()
        tap(*p, wait=1.0)
        shot(name)
        print(name, p, end=" ")
        note(name)
    for name in ("q", "a", "COMMA", "PERIOD", "SPACE", "DEL", "SHIFT", "GLOBE", "NUM", "ENTER"):
        reset()
        hold(*K[name], "lp-" + name, secs=1.2)
        note("lp-" + name)
    # press bubble and pressed colour
    reset()
    hold(*K["g"], "press-g", secs=0.05)
    reset()
    for name, a, b in (("up-q", K["q"], (58, 1520)), ("up-a", K["a"], (112, 1700)), ("sw-space-l", K["SPACE"], (250, 2178)),
                       ("sw-del-l", K["DEL"], (500, 2023))):
        reset()
        typ(K, "nihao", name + "-pre", every=False)
        swipe(a[0], a[1], b[0], b[1], ms=300)
        shot(name)
        note(name)
    # composing + function keys
    for name in ("SPACE", "ENTER", "COMMA", "PERIOD", "GLOBE", "NUM"):
        reset()
        typ(K, "womenmingtian", "c-" + name + "-pre", every=False)
        tap(*K[name], wait=1.5)
        shot("c-" + name)
        note("c-" + name)
    reset()
    typ(K, "womenmingtian", "c-leave", every=False)
    sh("input keyevent BACK")
    time.sleep(1)
    show("c-back")
    reset()
    show("c-return")
    reset()
    typ(K, "zhongguo_", "assoc", every=False)
    show("assoc")
elif mode == "b-settings":
    reset()
    tap(655, 1573, wait=4)
    show("set0")
    if click_text("^语言"):
        time.sleep(3)
        show("set1")
    for t in ("中文", "拼音"):
        if click_text(t):
            time.sleep(3)
            show("set-" + t)
            break
elif mode == "a-first":
    pkg = ref_package()
    sh("dumpsys package %s | grep -iE 'inputmethod|InputMethod|abi' | head -30" % pkg)
    sh("monkey -p %s -c android.intent.category.LAUNCHER 1" % pkg)
    time.sleep(12)
    show("app0")
    for i in range(1, 7):
        if not click_text("^(同意|同意并继续|同意并使用|我同意|同意并开始使用|知道了|我知道了|开始使用|跳过|以后再说|暂不|下次再说|取消|启用输入法|下一步|立即启用)$"):
            break
        time.sleep(5)
        show("app%d" % i)
    sh("ime list -a -s")
