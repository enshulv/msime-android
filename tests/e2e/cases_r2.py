from cases import NINE, case
from walk_common import WAIT, hold, key, layout, note, pick, shot, swipe, t, toolbar

PICKING = [t("nihaoshijie"), WAIT, pick("你好"), WAIT, shot("picked"), note("picked")]

CASES = [
    case("part-space", *PICKING, key("delete"), WAIT, shot("undone"), note("undone"), pick("你好"), WAIT,
         shot("picked-again"), key("space"), WAIT, shot("spaced"), note("spaced")),
    case("part-send", *PICKING, key("enter"), WAIT, shot("enter1"), note("enter1"), key("enter"), WAIT,
         note("enter2"), field="send_multiline"),
    case("part-swipe", *PICKING, swipe("delete", "left", 80), WAIT, shot("swiped"), note("swiped")),
    case("enter-pinyin", t("nihao"), key("enter"), WAIT, note("first"), key("enter"), WAIT, note("second"),
         field="send_multiline"),
    case("enter-english", key("lang"), WAIT, shot("switched"), t("hello"), key("enter"), WAIT, note("once"),
         field="send_multiline"),
    case("enter-nine", t("64426"), key("enter"), WAIT, note("first"), key("enter"), WAIT, note("second"),
         field="send_multiline", prefs=NINE),
    case("hold-delete", t("nihaoshijie"), key("space"), t("womenmingtian"), hold("delete", "held", 1.5), WAIT,
         shot("after"), note("after")),
    case("hold-e", hold("e", "held"), WAIT, note("e")),
    case("hold-comma", hold(",", "held"), WAIT, shot("after"), note("comma")),
    case("hold-period", hold(".", "held"), WAIT, shot("after"), note("period")),
    case("comma-space", t("nihao"), key(","), key("space"), WAIT, note("comma-space"), shot("after")),
    case("panels", shot("idle"), key("symbols"), WAIT, shot("numbers"), layout("numpage"), t("123"),
         note("digits"), key("full"), WAIT, shot("symbols"), note("panel")),
    case("panels-emoji", toolbar("emoji"), WAIT, shot("emoji"), toolbar("menu"), WAIT, shot("menu")),
    case("panels-composing", t("nihao"), key("symbols"), WAIT, shot("numbers"), note("composing-123"),
         prefs={}),
    case("nine-panels", shot("idle"), key("numbers"), WAIT, shot("numbers"), prefs=NINE),
    case("nine-symbols", key("symbols"), WAIT, shot("symbols"), prefs=NINE),
    case("nine-emoji", toolbar("emoji"), WAIT, shot("emoji"), prefs=NINE),
    case("nine-retype", t("64426"), WAIT, shot("composing"), key("retype"), WAIT, shot("retyped"),
         note("retype"), prefs=NINE),
    case("nine-sep", t("94"), key("1"), t("26"), WAIT, shot("sep"), note("sep"), prefs=NINE),
    case("nine-hold", hold("4", "held"), WAIT, note("hold4"), shot("after"), prefs=NINE),
    case("nine-lang", key("lang"), ("shell", "sleep 1"), shot("english"), t("43556"), WAIT, shot("hello"),
         note("hello"), prefs=NINE),
]
