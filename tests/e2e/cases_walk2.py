from cases import NINE, SHUANGPIN, case
from cases_walk import WAIT, key, note, press, shot, swipe, t


def hold(name, label, seconds=0.6):
    def run(session):
        session.hold(__import__("driver").keyboard.center(session.key_rect(name)), shot=label, seconds=seconds)
    return ("call", run)


def tap_gap(label):
    def run(session):
        a, b = session.key_rect("g"), session.key_rect("h")
        session.tap_xy(((a[2] + b[2]) / 2, (a[1] + a[3]) / 2))
        session.tap_xy(((a[0] + a[2]) / 2, a[3] + 6 * session.density()))
        state = session.result() or {}
        print(f"NOTE {label}: preedit={state.get('preedit')!r}", flush=True)
    return ("call", run)


def turn(name):
    return [("cand_button", name), WAIT, shot(name)]


CASES = [
    case("dark-keys", ("night",), WAIT, shot("idle"), press("g", "press-g"), key("delete"), t("nihao"), WAIT,
         shot("composing"), ("cand_button", "expand"), WAIT, shot("expanded")),
    case("hold-letter", hold("e", "held-e"), WAIT, note("hold-e")),
    case("hold-comma", hold(",", "held-comma"), WAIT, shot("after"), note("hold-comma")),
    case("hold-period", hold(".", "held-period"), WAIT, shot("after"), note("hold-period")),
    case("hold-enter", hold("enter", "held-enter"), WAIT, shot("after")),
    case("hold-lang", hold("lang", "held-lang"), WAIT, shot("after")),
    case("hold-delete", t("nihaoshijie"), key("space"), t("womenmingtian"), hold("delete", "held-delete", 1.2),
         WAIT, shot("after"), note("hold-delete")),
    case("paging", t("shi"), WAIT, shot("page1"), ("cand_button", "next"), WAIT, shot("page2"),
         swipe("space", "right", 120), WAIT, shot("space-swipe-back")),
    case("expanded-long", t("jintiantianqihenhao"), WAIT, ("cand_button", "expand"), WAIT, shot("expanded"),
         ("expanded", "next"), WAIT, shot("expanded-2"), ("expanded", "close"), WAIT, shot("closed")),
    case("after-commit-mark", t("nihao"), key("space"), key(","), key("."), WAIT, note("marks"), shot("marks")),
    case("numbers-panel", key("symbols"), WAIT, shot("symbol-panel"), ("tap_text", "123"), WAIT, shot("digits")),
    case("english", key("lang"), t("hello"), WAIT, shot("english"), note("english")),
    case("nine-idle-marks", press("1", "press-1"), WAIT, t("9"), WAIT, shot("nine-9"), prefs=NINE),
    case("nine-column", t("64426"), WAIT, shot("column"), ("tap_text", "mi"), WAIT, shot("picked-mi"),
         note("pick-mi"), key("1"), t("94"), WAIT, shot("separator"), note("separator"), key("delete"),
         key("delete"), key("delete"), WAIT, shot("deleted"), prefs=NINE),
    case("nine-hold-digit", hold("4", "held-4"), WAIT, shot("after"), note("hold-4"), hold("0", "held-0"),
         WAIT, note("hold-0"), prefs=NINE),
    case("nine-dark", ("night",), WAIT, t("64426"), WAIT, shot("composing"), prefs=NINE),
    case("sp-semicolon", t("nihc"), WAIT, shot("sp-even"), ("cand_button", "expand"), WAIT, shot("sp-expanded"),
         prefs=SHUANGPIN),
    case("land-dark", ("night",), ("rotate", True), WAIT, shot("idle"), t("jintiantianqihenhao"), WAIT,
         shot("composing"), ("cand_button", "expand"), WAIT, shot("expanded")),
]
