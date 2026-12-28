import driver
from cases import NINE, SHUANGPIN, case

BIG = ("shell", "settings put system font_scale 1.3")
NORMAL = ("shell", "settings put system font_scale 1.0")
WAIT = ("shell", "sleep 1")


def reopen(session):
    session.open("text")


def held(name):
    def run(session):
        session.hold(driver.keyboard.center(session.key_rect(name)), shot="held")
    return ("call", run)


def search(session):
    session.device.become_root()
    session.device.shell(f"am start -W -f 0x10008000 -n {driver.SETTINGS}")
    session.device.shell("sleep 2")
    session._tap_node(session.find(driver.ID + "settings_search"))
    session.device.shell("sleep 1")
    session.type_keys(list("mohu"))
    session.device.shell("sleep 1")
    session.shot("typing")
    session.tap_key("space")
    session.device.shell("sleep 2")
    session.shot("results")


def swipe_up(session):
    x0, y0, x1, y1 = session.bounds("expanded_container")
    x = int((x0 + x1) / 2)
    session.device.shell(f"input swipe {x} {int(y0 + (y1 - y0) * 0.8)} {x} {int(y0 + (y1 - y0) * 0.35)} 200")
    session.device.shell("sleep 1")
    session.shot("swiped")


def gaps(session):
    session.open_settings("APPEARANCE", advanced=True)
    session.device.shell("sleep 2")
    session.scroll_to("按键上下间距")
    session.device.shell("sleep 1")
    session.shot("gaps")


def about(session):
    session.open_settings("ABOUT", advanced=True)
    session.device.shell("sleep 2")
    session.shot("about-adv")
    session.open_settings("ABOUT")
    session.device.shell("sleep 2")
    session.shot("about")


CASES = [
    case("p1-period", held(".")),
    case("p2-e", held("e")),
    case("p2-a", held("a")),
    case("p2-p", held("p")),
    case("p5-emoji", ("key", "retype"), WAIT, ("shot", "pressed"), prefs=NINE),
    case("p3-font", BIG, ("call", reopen), WAIT, ("shot", "idle"), ("type", "womenmingtian"), WAIT, ("shot", "composing"),
         NORMAL),
    case("p4-nine", WAIT, ("shot", "chinese"), ("key", "lang"), WAIT, ("shot", "english"), prefs=NINE),
    case("p6-quanpin", ("type", "nihaoshijie"), WAIT, ("shot", "composing")),
    case("p6-shuangpin", ("type", "nihcuijx"), WAIT, ("shot", "composing"), prefs=SHUANGPIN),
    case("p6-nine", ("type", "64426"), WAIT, ("shot", "composing"), prefs=NINE),
    case("p7-single", ("type", "jintiantianqihenhao"), ("cand_button", "expand"), ("wait_view", "expanded_container"),
         WAIT, ("shot", "open")),
    case("p7-pages", ("type", "shi"), ("cand_button", "expand"), ("wait_view", "expanded_container"), WAIT,
         ("shot", "open"), ("call", swipe_up)),
    case("p8-search", ("call", search)),
    case("p9-gaps", ("call", gaps)),
    case("p10-about", ("call", about)),
]
