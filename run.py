import sys, time, re
from lib import *

boot()
mode = sys.argv[1]
if mode.startswith("a"):
    if URL:
        install_ref()
else:
    use_ref()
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


def basic():
    """reach the offline basic typing mode: collects nothing, no terms accepted"""
    pkg = ref_package()
    i = ime_id(PKG)
    if not i:
        sh("monkey -p %s -c android.intent.category.LAUNCHER 1" % pkg, quiet=True)
        time.sleep(10)
        i = ime_id(PKG)
    sh("ime enable %s; ime set %s" % (i, i))
    time.sleep(3)
    field()
    time.sleep(6)
    tap(346, 1775, wait=5)
    show("basic0")
    field()
    time.sleep(3)
    show("basic1")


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

if mode in ("b-more", "b-9", "b-sp-x", "b-sp-z"):
    K = KEYS_B
    CHEV = (1015, 1573)

    def to_settings():
        reset()
        tap(655, 1573, wait=4)
        click_text("^语言")
        time.sleep(3)
        click_text("^中文（简体）, ")
        time.sleep(3)
        show("cfg")

    def done():
        if not click_text("^(完成|DONE)$"):
            sh("input keyevent BACK")
        time.sleep(2)
        show("cfg-done")

if mode == "b-more":
    reset()
    typ(K, "zhongguo", "as-pre", every=False)
    tap(*K["SPACE"], wait=2)
    show("assoc1")
    tap(120, 1573, wait=2)
    show("assoc2")
    reset()
    typ(K, "womenmingtianyiqiquchifanba", "sel", every=False)
    shot("sel-0")
    tap(CHEV[0], CHEV[1], wait=2)
    show("panel")
    swipe(500, 2000, 500, 1650)
    shot("panel-scrolled")
    reset()
    typ(K, "womenmingtianyiqiquchifanba", "part", every=False)
    tap(CHEV[0], CHEV[1], wait=2)
    if not click_text("^我们$"):
        tap(400, 1573)
    time.sleep(1.5)
    shot("part-picked")
    note("part-picked")
    typ(K, "<", "part-del1", every=False)
    typ(K, "<<<<<<", "part-del7", every=False)
    reset()
    typ(K, "womenmingtian", "cur", every=False)
    tap(300, 212, wait=1.5)
    show("cur-tapped")
    typ(K, "a", "cur-typed", every=False)
    reset()
    typ(K, "womenmingtian", "leave", every=False)
    sh("input keyevent HOME")
    time.sleep(2)
    field()
    show("leave-return")
    reset()
    typ(K, "jintiantianqihenhaowomenyiqichuquwanba", "again", every=True)
    reset()
    typ(K, "wo", "pos", every=False)
    tap(*K["SHIFT"], wait=1)
    typ(K, "men", "pos-sep", every=False)
elif mode == "b-9":
    to_settings()
    click_text("^9 键$")
    time.sleep(2)
    show("cfg9")
    done()
    reset()
    show("kb9")
    sh("dumpsys window InputMethod | grep -E 'mGivenContentInsets'")
elif mode in ("b-sp-x", "b-sp-z"):
    to_settings()
    click_text("^全拼$")
    time.sleep(2)
    show("schemes")
    click_text("小鹤" if mode == "b-sp-x" else "自然码")
    time.sleep(2)
    show("cfg-sp")
    done()
    reset()
    show("kbsp")
    s = "womfmktmyiqiquiifjba" if mode == "b-sp-x" else "womfmytmyiqiquiifjba"
    typ(K, s, "sp", every=True)
    for w in ("an", "ee", "ou", "womfm"):
        reset()
        typ(K, w, "sp-" + w, every=False)
    reset()
    typ(K, "womfmktm", "sp-part", every=False)
    tap(1015, 1573, wait=2)
    click_text("^我们$")
    time.sleep(1.5)
    shot("sp-part-picked")
    typ(K, "<", "sp-part-del", every=False)
elif mode == "a-second":
    pkg = ref_package()
    sh("monkey -p %s -c android.intent.category.LAUNCHER 1" % pkg, quiet=True)
    time.sleep(10)
    tap(540, 1793, wait=4)
    show("app1")
    i = ime_id(PKG)
    sh("ime enable %s; ime set %s" % (i, i))
    time.sleep(3)
    show("app2")
    field()
    time.sleep(6)
    show("kb1")
    ime_frame()
    tap(*KEYS_B["n"], wait=2)
    show("kb2")
    tap(*KEYS_B["i"], wait=2)
    show("kb3")

if mode == "a-explore":
    basic()
    K = KEYS_A9
    typ(K, "96636646484269474782448322622", "n9", every=True)
    show("n9-final")
    for x in (235, 390, 540, 690, 845, 997, 83):
        reset()
        time.sleep(1)
        tap(x, 1520, wait=3)
        show("tool%d" % x)
elif mode == "b-9k":
    to_settings()
    click_text("^9 键$")
    time.sleep(2)
    done()
    reset()
    for i in (1, 2):
        tap(*KEYS_B["GLOBE"], wait=2)
        show("g%d" % i)
elif mode == "b-part":
    K = KEYS_B
    reset()
    typ(K, "womenmingtianyiqiquchifanba", "p2", every=False)
    tap(693, 1573, wait=2)
    shot("p2-picked")
    note("p2-picked")
    for i in (1, 2, 3):
        tap(*K["DEL"], wait=1.2)
        shot("p2-del%d" % i)
        note("p2-del%d" % i)
    reset()
    typ(K, "womenmingtianyiqiquchifanba", "p3", every=False)
    tap(693, 1573, wait=2)
    tap(*K["ENTER"], wait=2)
    shot("p3-enter")
    note("p3-enter")
    reset()
    typ(K, "womenmingtian", "c2", every=False)
    y = [c for a, c in nodes(dump()) if a.get("class", "").endswith("EditText")][0][1]
    for x in (230, 330):
        tap(x, y, wait=1.5)
        shot("c2-tap%d" % x)
    typ(K, "a", "c2-typed", every=False)
    reset()
    typ(K, "xianguo", "seg", every=False)
    tap(300, 1573, wait=2)
    shot("seg-picked")
    note("seg-picked")
