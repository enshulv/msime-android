import driver
from cases import WUBI, case, expect

TEXT_WITHOUT_LEARNING = "nolearn"


def hardware(command):
    return ("shell", f"input {command}")


def hardware_case(name, *steps, field="text"):
    return case(name, *steps, field=field, soft_keyboard=False)


def typed_shi(session):
    session.open(TEXT_WITHOUT_LEARNING)
    session.device.shell("input text shi")
    session.expect({"preedit": "shi"})


def digit_picks_what_the_bar_shows_second(session):
    typed_shi(session)
    session.device.shell("input keyevent KEYCODE_2")
    by_digit = session.committed_text()
    typed_shi(session)
    session.shot("candidates")
    session.candidate(1)
    second_on_screen = session.committed_text()
    typed_shi(session)
    session.device.shell("input keyevent KEYCODE_SPACE")
    first = session.committed_text()
    session.observed.append({"first": first, "second on screen": second_on_screen, "digit 2": by_digit})
    if by_digit != second_on_screen or by_digit == first:
        raise driver.Failure("digit 2", f"{second_on_screen}, which is not the first candidate {first}", by_digit)


def the_typed_letters_stay(session):
    def left_once():
        shown = session.result()
        return shown and shown["preedit"] == "" and shown["committed"].replace(" ", "") == "nihao"
    driver.wait_for("nihao left in the field once, spaced or not", left_once)


HALF_TYPED = (("type", "nihao"), expect(""))
OTHER_APP = ("shell", "am start -W -a android.settings.SETTINGS")
BACK_TO_PAGE = ("shell", f"am start -W -f 0x10200000 -n {driver.PAGE}")

CASES = [
    case("smoke-look", ("type", "pingguoyiqiqu"), ("shot", "spelling")),
    case("smoke-pinyin", ("type", "nihao"), expect("", "ni hao"), ("key", "space"), expect("你好", "")),
    case("smoke-leaving-for-another-field", *HALF_TYPED, ("tap_text", "second"), expect("ni hao", ""),
         field="two_fields"),
    case("smoke-leaving-mixed-letters-for-another-field", ("type", "mark"), expect(""), ("tap_text", "second"),
         expect("mark", ""), field="two_fields"),
    case("smoke-leaving-for-another-app", *HALF_TYPED, OTHER_APP, ("shot", "away"), BACK_TO_PAGE,
         ("call", the_typed_letters_stay)),
    case("smoke-wubi-one-character", ("type", "a"), expect("", "a"), ("key", "space"), expect("工", ""),
         prefs=WUBI),
    case("smoke-english-word", ("key", "lang"), ("type", "hello"), expect("", "hello"), ("key", "space"),
         expect("hello ", "")),
    case("smoke-number-field-keypad", ("layout", "number"), ("type", "12.5"), ("shot", "number-keypad"),
         expect("12.5", ""), field="number_decimal"),
    case("smoke-cold-back-and-volume",
         hardware("keyevent KEYCODE_VOLUME_UP"), hardware("keyevent KEYCODE_VOLUME_DOWN"),
         hardware("keyevent KEYCODE_BACK"), ("keyboard", False)),
    hardware_case("smoke-hardware-pinyin",
                  ("wait_gone", "keyboard_view"),
                  hardware("text ni"), expect("", "ni"), ("wait_view", "candidate_view"), ("shot", "half-typed"),
                  hardware("text hao"), expect("", "ni hao"), hardware("keyevent KEYCODE_SPACE"),
                  expect("你好", "")),
    hardware_case("smoke-hardware-brings-the-window-back",
                  ("keyboard", True), hardware("keyevent KEYCODE_BACK"), ("keyboard", False),
                  hardware("text nihao"), ("keyboard", True), expect("", "ni hao"),
                  hardware("keyevent KEYCODE_SPACE"), expect("你好", "")),
    hardware_case("smoke-hardware-digit-selects", ("call", digit_picks_what_the_bar_shows_second),
                  field=TEXT_WITHOUT_LEARNING),
    hardware_case("smoke-hardware-number-field", hardware("text 3.14"), expect("3.14", ""),
                  field="number_decimal"),
    hardware_case("smoke-hardware-without-a-field",
                  ("no_editor",), hardware("text abc"), ("shell", "sleep 2"), expect(text="abc"),
                  ("keyboard", False)),
    hardware_case("smoke-hardware-shifted-capital",
                  hardware("text Yes"), ("shell", "sleep 2"), hardware("keyevent KEYCODE_SPACE"),
                  expect("Yes", "")),
]
