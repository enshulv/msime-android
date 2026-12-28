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

if mode in ("b-more", "b-9", "b-sp-x", "b-sp-z", "b-9k"):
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

def switch(x, y):
    tap(390, 1520, wait=3)
    tap(x, y, wait=4)


KA = {}
KA.update(grid(1689, 54, 1026, "qwertyuiop"))
KA.update(grid(1847, 108, 972, "asdfghjkl"))
KA.update(grid(2005, 216, 864, "zxcvbnm"))
KA.update({"DEL": (1025, 2005), "SPACE": (540, 2160), "ENTER": (990, 2160), "SHIFT": (60, 2005)})
NINE = "966366464842694747824432622"


def clear():
    field()
    time.sleep(2)


if mode == "a-nine":
    basic()
    K = KEYS_A9
    typ(K, NINE, "n", every=True)
    tap(997, 1544, wait=2)
    show("n-panel")
    swipe(540, 2000, 540, 1700)
    shot("n-panel-scrolled")
    clear()
    typ(K, "96636646484" + "26", "sel", every=False)
    tap(330, 1544, wait=2)
    show("sel-picked2")
    for i in (1, 2, 3, 4):
        tap(*K["DEL"], wait=1.2)
        shot("sel-del%d" % i)
        note("sel-del%d" % i)
    clear()
    typ(K, "96636646484" + "26", "left", every=False)
    tap(95, 1689, wait=2)
    shot("left-picked")
    tap(95, 1689, wait=2)
    shot("left-picked2")
    typ(K, "<<<", "left-del", every=True)
    clear()
    typ(K, "942", "sep-pre", every=False)
    tap(*K["1"], wait=1)
    shot("sep-1")
    typ(K, "6", "sep-post", every=False)
    tap(986, 1847, wait=1.5)
    shot("retype")
    typ(K, "96636", "sp-pre", every=False)
    tap(*K["SPACE"], wait=2)
    show("assoc-space")
    tap(*K["DEL"], wait=1.5)
    shot("assoc-del1")
    note("assoc-del1")
    typ(K, "96636", "ent-pre", every=False)
    tap(*K["ENTER"], wait=2)
    shot("ent")
    note("ent")
    clear()
    typ(K, "96636", "tap-pinyin-pre", every=False)
    tap(60, 1460, wait=1.5)
    shot("tap-pinyin")
    clear()
    for k in ("DEL", "SPACE", "2", "1", "0", "LANG", "SYM", "NUM"):
        clear()
        if k == "DEL":
            typ(K, "96636646484", "lpdel-pre", every=False)
        hold(*K[k], "lp-" + k, secs=1.0)
        note("lp-" + k)
    clear()
    hold(95, 1689, "lp-left", secs=1.0)
    typ(K, "96", "swipeup-pre", every=False)
    swipe(*K["2"], K["2"][0], K["2"][1] - 130)
    shot("swipeup")
elif mode == "a-26":
    basic()
    switch(340, 1690)
    show("kb26")
    typ(KA, LONG, "long", every=False, marks=(1, 2, 14, 27, 38, 66, 80, 100, 120))
    tap(997, 1544, wait=2)
    show("long-panel")
    clear()
    typ(KA, "womenmingtianyiqiquchifanba", "full", every=True)
    clear()
    typ(KA, "womenmingtian", "sel", every=False)
    tap(380, 1544, wait=2)
    show("sel-picked2")
    for i in (1, 2, 3, 4):
        tap(*KA["DEL"], wait=1.2)
        shot("sel-del%d" % i)
        note("sel-del%d" % i)
    clear()
    typ(KA, "zhongguo_", "as", every=False)
    show("assoc")
    tap(*KA["DEL"], wait=1.5)
    shot("assoc-del1")
    note("assoc-del1")
    for w in ("xian", "fangan", "xianguo", "tiane", "womenmigntian", "zhegn", "nihoa", "wmmtyqqcf", "zgr", "womenmtyiqi", "nhao", "zhg", "sj", "womenming<<<gmingtian"):
        clear()
        typ(KA, w, w.replace("<", "_del"), every=False)
    for k, pre in (("SPACE", ""), ("DEL", "womenmingtian"), ("q", ""), ("a", ""), ("g", ""), ("ENTER", ""), ("SHIFT", "")):
        clear()
        if pre:
            typ(KA, pre, "lp-pre", every=False)
        hold(*KA[k], "lp-" + k, secs=1.0)
        note("lp-" + k)
    clear()
    hold(*KA["g"], "press-g", secs=0.05)
    for name, p in (("gap-qw", (108, 1689)), ("gap-row12", (162, 1768)), ("gap-row23", (324, 1926)), ("left-of-a", (15, 1847)), ("right-of-l", (1065, 1847)), ("edge-q", (2, 1689))):
        clear()
        tap(*p, wait=1.0)
        shot(name)


def vib(tag):
    sh("dumpsys vibrator_manager | grep -iE 'uid|pkg|duration|effect|prebaked|oneshot' | tail -8")


def timing(K, keyx, delkey):
    """long press threshold and repeat rate, using exact-duration swipes"""
    for ms in (150, 250, 350, 450, 600):
        clear()
        swipe(*K[keyx], *K[keyx], ms=ms, wait=1.5)
        shot("hold%d" % ms)
        note("hold%d" % ms)
    for ms in (600, 1000, 2000):
        clear()
        sh("input text abcdefghijklmnopqrstuvwxyzabcdefghijklmnop")
        time.sleep(1.5)
        before = entry()
        swipe(*K[delkey], *K[delkey], ms=ms, wait=1.5)
        after = entry()
        print("REPEAT", ms, [len(t) for t in before], [len(t) for t in after], flush=True)


def fnkeys(K, pos, pre="womenmingtian"):
    for name, p in pos:
        clear()
        typ(K, pre, "fn-" + name + "-pre", every=False)
        if callable(p):
            p()
        else:
            tap(*p, wait=1.5)
        shot("fn-" + name)
        note("fn-" + name)


if mode == "a-fn":
    basic()
    switch(340, 1690)
    y = 2160
    fnkeys(KA, [("space", (540, y)), ("enter", (990, y)), ("comma", (330, y)), ("period", (750, y)), ("lang", (870, y)),
                ("num", (235, y)), ("sym", (90, y)), ("back", lambda: sh("input keyevent BACK")),
                ("swipe-space-l", lambda: swipe(540, y, 250, y)), ("swipe-del-l", lambda: swipe(*KA["DEL"], 500, 2005)),
                ("swipe-up-q", lambda: swipe(*KA["q"], 54, 1530)), ("cands-swipe", lambda: swipe(900, 1544, 150, 1544))])
    clear()
    sh("input text helloworld")
    time.sleep(1.5)
    shot("cursor-pre")
    swipe(700, y, 300, y, ms=400, wait=1.5)
    shot("cursor-space")
    typ(KA, "a_", "cursor-type", every=False)
    clear()
    sh("dumpsys vibrator_manager | tail -20")
    tap(*KA["g"], wait=1)
    vib("tap")
    sh("settings get system haptic_feedback_enabled; settings get system sound_effects_enabled")
    timing(KA, "g", "DEL")
elif mode == "a-sp":
    basic()
    switch(140, 1934)
    show("sp-kb")
    typ(KA, "womfmktmyiqiquiifjba", "sp", every=True)
    for w in ("an", "ee", "ou", "womfm", "aj"):
        clear()
        typ(KA, w, "sp-" + w, every=False)
    clear()
    typ(KA, "womfmktm", "sp-part", every=False)
    tap(380, 1544, wait=2)
    shot("sp-part-picked")
    typ(KA, "yiqi", "sp-part-more", every=False)
    typ(KA, "<<<<<", "sp-part-del", every=True)
elif mode == "b-nine":
    to_settings()
    click_text("^9 键$")
    time.sleep(2)
    done()
    reset()
    for i in (1, 2):
        tap(*KEYS_B["GLOBE"], wait=2)
    K = {"1": (291, 1720), "2": (537, 1720), "3": (789, 1720), "4": (291, 1875), "5": (537, 1875), "6": (789, 1875),
         "7": (291, 2033), "8": (537, 2033), "9": (789, 2033), "DEL": (994, 1720), "SPACE": (600, 2180)}
    typ(K, NINE, "n", every=True)
    tap(1015, 1573, wait=2)
    show("n-panel")
    reset()
    typ(K, "9663664648426", "left", every=False)
    tap(90, 1720, wait=2)
    shot("left-picked")
    tap(90, 1720, wait=2)
    shot("left-picked2")
    typ(K, "<<<", "left-del", every=True)
    clear()
    typ(K, "942", "sep-pre", every=False)
    tap(*K["1"], wait=1)
    typ(K, "6", "sep-post", every=False)
    clear()
    timing(KEYS_B, "g", "DEL") if False else None
elif mode == "b-fn":
    K = KEYS_B
    clear()
    tap(*K["g"], wait=1)
    vib("tap")
    sh("settings get system haptic_feedback_enabled; settings get system sound_effects_enabled")
    timing(K, "q", "DEL")
