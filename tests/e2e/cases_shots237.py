from cases import NINE, case

CASES = [
    case("light-pick", ("field", "text"), ("shot", "light-idle"), ("type", "64426"), ("shot", "light-pick-before"),
         ("tap_text", "mi"), ("shot", "light-pick-mi"), ("tap_text", "hao"), ("shot", "light-pick-second"),
         ("key", "delete"), ("shot", "light-pick-deleted"), prefs=NINE),
]
