import driver
from cases import NINE, SHUANGPIN, case


def note(label):
    def run(session):
        state = session.result() or {}
        print(f"NOTE {label}: committed={state.get('committed')!r} preedit={state.get('preedit')!r} "
              f"actions={state.get('actions')!r}", flush=True)
    return ("call", run)


def pick(word):
    def run(session):
        bar = session.find(driver.ID + "candidate_view")
        nodes = [n for n in (bar.iter("node") if bar is not None else [])]
        listed = [n.get("text") or n.get("content-desc") for n in nodes]
        print(f"BAR {word}: {listed}", flush=True)
        for node in nodes[1:]:
            label = node.get("text") or node.get("content-desc") or ""
            if label.split(" ")[-1] == word or label == word or label.startswith(word + " "):
                session._tap_node(node)
                return
        print(f"BAR {word}: not found", flush=True)
    return ("call", run)


def press(name, shot):
    def run(session):
        session.hold(driver.keyboard.center(session.key_rect(name)), shot=shot, seconds=0.15)
    return ("call", run)


def swipe(name, direction, distance):
    def run(session):
        session.swipe_key(name, direction, distance)
    return ("call", run)


def t(text):
    return ("type", text)


def shot(name):
    return ("shot", name)


def key(name):
    return ("key", name)


WAIT = ("shell", "sleep 1")

CASES = [
    case("qp-basic", shot("idle"), press("g", "press-g"), key("delete"), t("w"), shot("w"), t("omenmingtian"),
         WAIT, shot("sentence"), note("sentence"), ("cand_button", "expand"), WAIT, shot("expanded")),
    case("qp-ambiguous", t("xiexieni"), WAIT, shot("xiexieni"), note("xiexieni")),
    case("qp-typo", t("nihoa"), WAIT, shot("typo"), note("typo"), key("space"), WAIT, shot("after-space"),
         note("typo-space")),
    case("qp-partial", t("nihaoshijie"), WAIT, shot("before"), pick("你好"), WAIT, shot("after-pick"),
         note("after-pick"), key("delete"), WAIT, note("delete-1"), key("delete"), key("delete"), key("delete"),
         key("delete"), key("delete"), WAIT, shot("deleted"), note("delete-6")),
    case("qp-enter-send", t("nihao"), key("enter"), WAIT, shot("after-enter"), note("enter"),
         field="send_multiline"),
    case("qp-enter-english", t("github"), WAIT, shot("github"), key("enter"), WAIT, note("enter-english"),
         field="send_multiline"),
    case("qp-after-commit", t("nihao"), key("space"), WAIT, shot("committed"), note("committed")),
    case("qp-space-swipe", t("shi"), swipe("space", "left", 120), WAIT, shot("swiped"), note("swiped")),
    case("qp-lang-switch", t("nihao"), key("lang"), WAIT, shot("switched"), note("lang")),
    case("qp-punct", t("nihao"), key(","), WAIT, shot("comma"), note("comma")),
    case("qp-symbols", key("symbols"), WAIT, shot("symbols")),
    case("qp-symbols-composing", t("nihao"), key("symbols"), WAIT, shot("symbols-composing"), note("symbols")),
    case("qp-shift", key("shift"), shot("shift"), t("a"), WAIT, shot("shift-a"), note("shift")),
    case("qp-delete-swipe", t("nihaoshijie"), swipe("delete", "left", 80), WAIT, shot("swiped"), note("swiped")),
    case("qp-long", t("xianzaikaishiceshiyixiahenchangdeyijuhua"), WAIT, shot("long"), note("long")),
    case("qp-landscape", ("rotate", True), WAIT, shot("idle"), t("nihao"), WAIT, shot("composing")),
    case("sp-basic", t("womfm"), WAIT, shot("odd"), t("ktm"), WAIT, shot("even"), note("sp"), prefs=SHUANGPIN),
    case("nine-basic", shot("idle"), press("5", "press-5"), key("delete"), t("64426"), WAIT, shot("nihao"),
         note("nihao"), key("space"), note("space"), t("966366464842694747824432622"), WAIT, shot("long"),
         note("long"), prefs=NINE),
    case("nine-enter", t("64426"), key("enter"), WAIT, note("nine-enter"), field="send_multiline", prefs=NINE),
    case("nine-symbols", key("symbols"), WAIT, shot("symbols"), prefs=NINE),
    case("nine-zero-one", key("1"), WAIT, shot("one"), note("one"), key("0"), note("zero"), prefs=NINE),
    case("nine-landscape", ("rotate", True), WAIT, t("64426"), WAIT, shot("composing"), prefs=NINE),
]
