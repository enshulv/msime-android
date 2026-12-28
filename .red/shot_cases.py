import driver


def held(name):
    def run(session):
        session.hold(driver.keyboard.center(session.key_rect(name)), shot="held")
    return ("call", run)


def bubble(name):
    def run(session):
        session.hold(driver.keyboard.center(session.key_rect(name)), shot=f"bubble-{ord(name)}", seconds=0.2)
    return ("call", run)


def nine_numbers(session):
    x0, y0, x1, y1 = session.bounds("keyboard_view", refresh=True)
    keys = (x0 + (x1 - x0) * 0.15, y0, x1, y1)
    session.tap_xy(driver.keyboard.center(driver.keyboard.key_rects("nine", keys, session.density())["symbols"]))


def case(name, *steps, prefs=None):
    return {"name": name, "steps": list(steps), "field": "text", "prefs": prefs or {}, "known_fail": None,
            "soft_keyboard": True, "keep_files": False}


SLOW = {"long_press_delay": 700}
FLOWS = [
    ("1-delete", [("type", "nihao"), ("key", "space"), ("type", "zhongguo"), ("shot", "before"),
                  ("hold_key", "delete", 3), ("shot", "held")], None),
    ("2-numbers", [("key", "symbols"), ("shot", "page")], None),
    ("2-numbers-nine", [("call", nine_numbers), ("shot", "page")], {"keyboard_type": 1}),
    ("3-hold-e", [("alternate", "e", 10, 0)], None),
    ("3-hold-p", [("alternate", "p", 2, 0)], None),
    ("3-hold-nine", [("alternate", "7", 5, 0)], {"keyboard_type": 1}),
    ("4-hold-comma", [("hold_key", ","), ("shot", "after")], None),
    ("4-hold-period", [held(".")], None),
    ("5-bubble-q", [bubble("q")], SLOW),
    ("5-bubble-g", [bubble("g")], SLOW),
    ("6-candidates", [("type", "shi"), ("shot", "single"), ("key", "space"), ("type", "nihaoshijie"),
                      ("shot", "sentence")], None),
    ("7-expanded", [("type", "shi"), ("shot", "closed"), ("cand_button", "expand"),
                    ("wait_view", "expanded_container"), ("shot", "open")], None),
]
CASES = [case(f"{name}-{theme}", *((("night",), ("field", "text")) if theme == "dark" else ()), *steps, prefs=prefs)
         for name, steps, prefs in FLOWS if name.startswith(("2-", "4-hold-period", "5-")) for theme in ("light", "dark")]
