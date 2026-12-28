from cases import NINE, case

CLIP = dict(NINE, **{"android.handwriting_enabled": True})


def back(s):
    s.tap_text("ABC")
    s.wait_view("panel_container", False)


def states(tag, night):
    lead = (("night",), ("field", "text")) if night else ()
    return [
        case(f"{tag}-nine", *lead, ("shot", f"{tag}-nine-idle"), ("type", "64"), ("shot", f"{tag}-nine-composing"),
             ("tap_text", "ni"), ("shot", f"{tag}-nine-picked"), ("key", "retype"), ("shot", f"{tag}-nine-retyped"),
             prefs=NINE),
        case(f"{tag}-multiline", *((("night",),) if night else ()), ("field", "multiline"),
             ("shot", f"{tag}-nine-multiline"), prefs=NINE),
        case(f"{tag}-emoji", *lead, ("shot", f"{tag}-panel-before"), ("toolbar", "emoji"), ("wait_text", "ABC"),
             ("shot", f"{tag}-panel-emoji"), ("call", back), ("shot", f"{tag}-panel-after"), prefs=NINE),
        case(f"{tag}-symbols", *lead, ("key", "symbols"), ("wait_text", "ABC"), ("shot", f"{tag}-panel-symbols"),
             ("call", back), prefs=NINE),
        case(f"{tag}-clipboard", *lead, ("toolbar", "clipboard"), ("wait_view", "panel_container"),
             ("shot", f"{tag}-panel-clipboard"), prefs=NINE),
        case(f"{tag}-menu", *lead, ("toolbar", "menu"), ("wait_text", "收起"), ("shot", f"{tag}-panel-menu"),
             prefs=NINE),
        case(f"{tag}-handwriting", *lead, ("call", lambda s: s.menu_item("手写")), ("shot", f"{tag}-panel-handwriting"),
             prefs=CLIP),
        case(f"{tag}-qwerty", *lead, ("type", "nihao"), ("shot", f"{tag}-qwerty-composing")),
    ]


CASES = states("light", False) + [
    case("landscape-nine", ("rotate", True), ("shot", "land-nine-idle"), ("type", "64426"),
         ("shot", "land-nine-composing"), prefs=NINE),
] + states("dark", True)
