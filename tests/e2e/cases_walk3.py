from cases import NINE, case
from cases_walk import WAIT, key, note, shot, t

CASES = [
    case("nine-sym", t("9"), key("delete"), WAIT, key("symbols"), ("shell", "sleep 3"), shot("after-123"),
         prefs=NINE),
    case("nine-ci", shot("before"), key("lang2"), ("shell", "sleep 2"), shot("after-ci"), t("64426"), WAIT,
         shot("typed"), note("nine-ci"), prefs=NINE),
    case("nine-switch", key("lang"), WAIT, shot("english"), prefs=NINE),
]
