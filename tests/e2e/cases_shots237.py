from cases import NINE, case, expect

CASES = [
    case("light-pick", ("type", "64426"), ("shot", "light-pick-before"), ("tap_text", "mi"), expect("", "mi'hao"),
         ("shot", "light-pick-mi"), ("tap_text", "gao"), ("shot", "light-pick-second"), ("key", "delete"),
         ("shot", "light-pick-deleted"), prefs=NINE),
]
