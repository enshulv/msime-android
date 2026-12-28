from cases import NINE, case
from cases_walk import WAIT, key, note, shot, t


def show_rects(session):
    print("NOTE rects:", session.bounds("keyboard_view", refresh=True), session.key_rect("symbols"), flush=True)


CASES = [
    case("nine-sym-tap", ("call", show_rects), ("shell", "input tap 250 2196"), ("shell", "sleep 3"),
         shot("tap"), prefs=NINE),
    case("nine-sym-swipe", ("shell", "input swipe 250 2196 250 2196 80"), ("shell", "sleep 3"), shot("tap"),
         prefs=NINE),
    case("nine-english", key("lang2"), ("shell", "sleep 3"), t("43556"), WAIT, shot("hello"), note("t9"),
         prefs=NINE),
]
