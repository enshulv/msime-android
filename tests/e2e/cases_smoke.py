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


def record_shifted_capital(session):
    session.device.shell("input text Yes")
    session.device.shell("sleep 2")
    before_space = session.result()
    session.device.shell("input keyevent KEYCODE_SPACE")
    session.device.shell("sleep 2")
    record = {"after Yes": before_space, "after space": session.result()}
    session.observed.append(record)
    print(f"      recorded, not checked: {record}", flush=True)


CASES = [
    case("smoke-pinyin", ("type", "nihao"), expect("", "ni hao"), ("key", "space"), expect("你好", "")),
    case("smoke-wubi-one-character", ("type", "a"), expect("", "a"), ("key", "space"), expect("工", ""),
         prefs=WUBI),
    case("smoke-english-word", ("key", "lang"), ("type", "hello"), expect("", "hello"), ("key", "space"),
         expect("hello", "")),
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
    hardware_case("smoke-hardware-shifted-capital-record-only", ("call", record_shifted_capital)),
]
