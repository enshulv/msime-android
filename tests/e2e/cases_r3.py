import driver
from cases import NINE, case
from walk_common import WAIT, every, key, note, shot, t, toolbar

BIG = ("shell", "settings put system font_scale 1.3")
NORMAL = ("shell", "settings put system font_scale 1.0")


def reopen(session):
    session.open("text")


def settings_pages(session):
    session.open_settings("LANGUAGE")
    session.device.shell("input keyevent KEYCODE_BACK")
    session.device.shell(f"am start -W -f 0x10008000 -n {driver.SETTINGS}")
    session.device.shell("sleep 2")
    session.shot("home")
    for page in ("LANGUAGE", "CANDIDATES", "KEYBOARD", "APPEARANCE", "VOICE", "ONLINE", "DATA", "HARDWARE",
                 "ABOUT"):
        session.open_settings(page)
        session.device.shell("sleep 1")
        session.shot(page.lower())
        session.open_settings(page, advanced=True)
        session.device.shell("sleep 1")
        session.shot(page.lower() + "-adv")


def search(session):
    session.device.become_root()
    session.device.shell(f"am start -W -f 0x10008000 -n {driver.SETTINGS}")
    session.device.shell("sleep 2")
    field = session.find(driver.ID + "settings_search")
    session._tap_node(field)
    session.device.shell("sleep 1")
    session.type_keys(list("mohu"))
    session.device.shell("sleep 1")
    session.shot("typing")
    session.tap_key("space")
    session.device.shell("sleep 2")
    session.shot("results")
    rows = [n.get("text") for n in session.dump().iter("node") if n.get("text")]
    print(f"NOTE search rows: {rows[:16]}", flush=True)
    hit = next((n for n in session.dump().iter("node")
                if "模糊" in (n.get("text") or "") and n.get("resource-id") != driver.ID + "settings_search"), None)
    if hit is not None:
        session._tap_node(hit)
        session.device.shell("sleep 2")
        session.shot("opened")


CASES = [
    case("dark", ("night",), WAIT, shot("idle"), t("jintiantianqihenhao"), WAIT, shot("composing"),
         ("cand_button", "expand"), WAIT, shot("expanded"), ("expanded", "close"), key("space"),
         key("symbols"), WAIT, shot("numbers"), toolbar("emoji") if False else WAIT),
    case("dark-nine", ("night",), WAIT, shot("idle"), t("64426"), WAIT, shot("composing"), prefs=NINE),
    case("land", ("rotate", True), WAIT, shot("idle"), t("jintiantianqihenhao"), WAIT, shot("composing"),
         key("space"), key("symbols"), WAIT, shot("numbers")),
    case("land-nine", ("rotate", True), WAIT, shot("idle"), t("64426"), WAIT, shot("composing"), prefs=NINE),
    case("font", BIG, ("call", reopen), WAIT, shot("idle"), t("nihaoshijie"), WAIT, shot("composing"),
         key("space"), key("symbols"), WAIT, shot("numbers"), NORMAL),
    case("font-nine", BIG, ("call", reopen), t("64426"), WAIT, shot("composing"), NORMAL, prefs=NINE),
    case("settings", ("call", settings_pages)),
    case("settings-search", ("call", search)),
]
