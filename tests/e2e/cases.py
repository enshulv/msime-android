import driver



def expect(committed=None, preedit=None, **more):
    wanted = dict(more)
    if committed is not None:
        wanted["committed"] = committed
    if preedit is not None:
        wanted["preedit"] = preedit
    return ("expect", wanted)


def candidates(present, absent=None):
    def check(session):
        def settled():
            strip = session.find(driver.ID + "candidate_view", tree=session.dump())
            if strip is None:
                return None
            words = {node.get("content-desc", "").split("，")[0] for node in strip.iter("node") if node is not strip}
            return present in words and absent not in words

        driver.wait_for(f"candidates with {present} and without {absent}", settled)

    return ("call", check)


def case(name, *steps, field="text", prefs=None, known_fail=None, soft_keyboard=True, keep_files=False):
    return {"name": name, "steps": list(steps), "field": field, "prefs": prefs or {}, "known_fail": known_fail,
            "soft_keyboard": soft_keyboard, "keep_files": keep_files}


def words(name, first, second, prefs=None):
    steps = []
    done = ""
    for keys, preedit, word in (first, second):
        steps += [("type", keys), expect(done, preedit), ("shot", f"candidates-{len(done)}"), ("key", "space")]
        done += word
        steps.append(expect(done, ""))
    return case(name, *steps, prefs=prefs)


SHUANGPIN = {"chinese_scheme": 1}
WUBI = {"chinese_scheme": 2}
ZHUYIN = {"chinese_scheme": 3}
NINE = {"keyboard_type": 1}
SPACE_TO_ENGLISH = {"input.smart_punctuation_space_to_english": True}

CLIPBOARD_HISTORY = ("DATA", "utility.clipboard_history", "utility.clipboard_history")
RECORDING = {"utility.clipboard_history": True}
SETTINGS_PAGES = ("LANGUAGE", "CANDIDATES", "KEYBOARD", "APPEARANCE", "VOICE", "ONLINE", "DATA", "HARDWARE",
                  "ABOUT")


def walk_settings(session):
    session.walk_screens("settings")
    for page in SETTINGS_PAGES:
        session.open_settings(page)
        session.walk_screens(f"settings-{page.lower()}")



RESTART_DUPLICATES = ("onStartInput 在引擎仍在组字时渲染，回到编辑框会把预编辑再插入一次"
                      "（MsimeInputService.onStartInput）")
BACKSPACE_LEAVES_LETTER = ("删掉最后一个组字字母时它被上屏：updateView 没有先清掉组字文字就调用了 "
                           "finishComposingText（MsimeInputService.updateView）")


def chinese_field(field):
    return case(f"field-{field.replace('_', '-')}-chinese",
                ("type", "nihao"), ("shot", "composing"), expect("", "ni'hao"),
                ("key", "space"), expect("你好", ""),
                field=field)


def password_english(field):
    return case(f"field-{field.replace('_', '-')}-english",
                ("type", "nihao"), ("shot", "typed"), expect(text="nihao"),
                field=field)


def password_direct(field):
    return case(f"field-{field.replace('_', '-')}-direct",
                ("type", "nihao"), ("shot", "typed"), expect("nihao", ""),
                ("key", "space"), expect("nihao ", ""),
                field=field)


PASSWORDS = ("password", "visible_password", "web_password")

CASES = [
    case("smoke-quanpin-space", ("type", "nihao"), expect("", "ni'hao"), ("shot", "composing"),
         ("key", "space"), expect("你好", "")),
    case("smoke-quanpin-tap-first", ("type", "nihao"), expect("", "ni'hao"), ("cand", 0), expect("你好", "")),
    case("candidate-first-left-edge", ("type", "nihao"), expect("", "ni'hao"), ("cand_edge",), expect("你好", ""),
         known_fail="第一页上隐藏的上一页箭头占掉首个候选左侧 24dp（CandidateView.onTouchEvent）"),
    case("smoke-backspace-to-empty", ("type", "nih"), expect("", "ni'h"),
         ("key", "delete"), ("key", "delete"), ("key", "delete"), expect("", "", text=""),
         ("wait_view", "toolbar"), ("shot", "idle"),
         ("key", "space"), expect(" ", ""), known_fail=BACKSPACE_LEAVES_LETTER),
    case("smoke-partial-select", ("type", "nihaoshijie"), expect("", "ni'hao'shi'jie"), ("shot", "sentence"),
         ("cand_button", "expand"), ("wait_view", "expanded_container"), ("expanded", 4),
         expect("", "你好 shi'jie"), ("shot", "rest"),
         ("expanded", "close"), ("wait_gone", "expanded_container"),
         ("key", "space"), expect("你好世界", "")),
    words("scheme-quanpin", ("nihao", "ni'hao", "你好"), ("zhongguo", "zhong'guo", "中国")),
    words("scheme-shuangpin", ("nihc", "nihc", "你好"), ("vsgo", "vsgo", "中国"), prefs=SHUANGPIN),
    words("scheme-wubi", ("wqvb", "wqvb", "你好"), ("khlg", "khlg", "中国"), prefs=WUBI),
    words("scheme-zhuyin", ("ㄋㄧˇㄏㄠˇ", "ㄋㄧˇㄏㄠˇ", "你好"), ("ㄓㄨㄥ ㄍㄨㄛˊ", "ㄓㄨㄥㄍㄨㄛˊ", "中國"),
          prefs=ZHUYIN),
    words("scheme-nine-key", ("64426", "ni'hao", "你好"), ("94664486", "zhong'guo", "中国"), prefs=NINE),
    case("smoke-panels",
         ("toolbar", "emoji"), ("wait_text", "ABC"), ("shot", "emoji"), ("picker", 0), expect("😀", ""), ("tap_text", "ABC"),
         ("wait_gone", "panel_container"),
         ("key", "numbers"), ("layout", "numgrid"), ("shot", "numbers"), ("key", "symbols"),
         ("wait_view", "panel_container"), ("shot", "symbols"), ("call", lambda s: s.tap_description("返回")),
         ("wait_gone", "panel_container"), ("key", "letters"), ("layout", "qwerty"),
         ("toolbar", "clipboard"), ("wait_view", "panel_container"), ("shot", "clipboard"),
         ("shell", "input keyevent KEYCODE_BACK"), ("wait_gone", "panel_container"),
         ("toolbar", "menu"), ("wait_text", "工具"), ("call", lambda s: s.scroll_to("词库与短语")), ("shot", "menu"),
         ("shell", "input keyevent KEYCODE_BACK"), ("wait_gone", "panel_container"),
         expect("😀", ""), prefs={"android.symbol_number_keys": "separate"}),
    case("smoke-number-page",
         ("key", "numpage"), ("layout", "numpage"), ("type", "12"), expect("12", ""), ("shot", "number-page"),
         ("key", "letters"), ("layout", "qwerty"), ("type", "ni"), expect("12", "ni")),
    case("smoke-password-hides-learned",
         ("type", "shi"), expect("", "shi"), ("cand", 2), expect("十", ""),
         ("type", "shi"), expect("十", "shi"), ("key", "space"), expect("十十", ""),
         ("field", "password"), ("shot", "password-idle"),
         ("type", "shi"), ("shot", "password-typed"), expect(text="shi"), prefs={"frequency_mode": 1}),
    case("smoke-switch-app-no-duplicate",
         ("type", "nihao"), expect("", "ni'hao"),
         ("shell", "am start -W -a android.settings.SETTINGS"), ("shot", "other-app"),
         ("shell", "input keyevent KEYCODE_BACK"), ("wait_view", "toolbar"), ("shot", "back"),
         expect("nihao", ""), known_fail=RESTART_DUPLICATES),
    case("smoke-switch-app-then-type",
         ("type", "nihao"), ("key", "space"), expect("你好", ""),
         ("shell", "am start -W -a android.settings.SETTINGS"),
         ("shell", "input keyevent KEYCODE_BACK"), ("wait_view", "toolbar"),
         ("type", "nihao"), expect("你好", "ni'hao"), ("key", "space"), expect("你好你好", "")),
    case("smoke-landscape", ("rotate", True), ("shot", "idle"), ("type", "nihao"), expect("", "ni'hao"),
         ("shot", "composing"), ("key", "space"), expect("你好", "")),
    case("smoke-dark", ("night",), ("field", "text"), ("shot", "idle"), ("type", "nihao"), expect("", "ni'hao"),
         ("shot", "composing"), ("key", "space"), expect("你好", "")),

    case("longpress-letter-default", ("hold_key", "a"), expect("@", "")),
    case("longpress-letter-slide", ("alternate", "a", 12, 2), expect("â", "")),
    case("longpress-comma-emoji", ("hold_key", ","), ("wait_view", "panel_container"), ("wait_text", "ABC"),
         ("shot", "emoji"), expect("", "")),
    case("longpress-period-marks", ("hold_key", "."), expect("？", "")),
    case("longpress-space-without-voice", ("hold_key", "space"), ("wait_view", "toolbar"), ("shot", "held"),
         expect("", "", text="")),
    case("longpress-delete-repeats", ("type", "nihao"), expect("", "ni'hao"),
         ("hold_key", "delete", 3), expect("", "", text="")),
    case("swipe-letter-symbol", ("swipe_key", "q", "down"), expect("1", "")),

    case("candidates-next-page", ("type", "shi"), expect("", "shi"), ("cand_button", "next"), ("shot", "page-2"),
         ("cand", 0), expect("市", "")),
    case("candidates-prev-page", ("type", "shi"), expect("", "shi"), ("cand_button", "next"),
         ("cand_button", "prev"), ("cand", 0), expect("是", "")),
    case("candidates-expanded", ("type", "shi"), expect("", "shi"), ("cand_button", "expand"),
         ("wait_view", "expanded_container"), ("shot", "page-1"), ("expanded", 7), expect("式", "")),
    case("candidates-expanded-pages", ("type", "shi"), expect("", "shi"), ("cand_button", "expand"),
         ("wait_view", "expanded_container"), ("expanded", "next"), ("shot", "page-2"), ("expanded", 0),
         expect("识", "")),
    case("candidates-expanded-delete-close", ("type", "shi"), expect("", "shi"), ("cand_button", "expand"),
         ("wait_view", "expanded_container"), ("expanded", "delete"), expect("", "sh"), ("expanded", "close"),
         ("wait_gone", "expanded_container"), expect("", "sh")),

    case("learned-survives-kill",
         ("type", "shi"), expect("", "shi"), ("cand", 2), expect("十", ""),
         ("type", "shi"), expect("十", "shi"), ("key", "space"), expect("十十", ""),
         ("kill_ime",), ("field", "text"), ("type", "shi"), expect("", "shi"), ("key", "space"), expect("十", "")),
    case("pin-survives-kill",
         ("type", "shi"), expect("", "shi"), ("cand_long", 2), ("shot", "menu"), ("tap_text", "固首"),
         ("key", "space"), expect("十", ""),
         ("kill_ime",), ("field", "text"), ("type", "shi"), expect("", "shi"), ("key", "space"), expect("十", "")),
    case("delete-survives-kill",
         ("type", "penggou"), expect("", "peng'gou"), ("cand", 2), expect("朋", "gou"), ("cand", 1), expect("朋购", ""),
         ("kill_ime",), ("field", "text"), ("type", "penggou"), expect("", "peng'gou"), candidates("朋购"),
         ("cand_long", 0), ("shot", "menu"), ("tap_text", "删除"), expect("", "peng'gou"), candidates("朋", "朋购"),
         ("kill_ime",), ("field", "text"), ("type", "penggou"), expect("", "peng'gou"), candidates("朋", "朋购")),

    case("traditional-toggle", ("toolbar", "trad"), ("type", "zhongguo"), expect("", "zhong'guo"),
         ("shot", "composing"), ("key", "space"), expect("中國", ""),
         ("toolbar", "trad"), ("type", "zhongguo"), ("key", "space"), expect("中國中国", "")),
    case("english-mode", ("key", "lang"), ("type", "hello"), expect("", "hello"), ("shot", "composing"),
         ("key", "space"), expect("hello ", ""), ("key", "space"), expect("hello  ", ""),
         ("key", "lang"), ("type", "nihao"), expect("hello  ", "ni'hao")),
    case("english-shift", ("key", "lang"), ("key", "shift"), ("type", "ok"), expect("", "Ok"),
         ("key", "space"), expect("Ok ", "")),
    case("punctuation-chinese", ("key", ","), expect("，", ""), ("key", "."), expect("，。", ""),
         ("shot", "typed")),
    case("punctuation-space-turns-ascii", ("key", ","), expect("，", ""), ("key", "space"), expect(", ", ""),
         prefs=SPACE_TO_ENGLISH),
    case("punctuation-english-setting", ("key", ","), ("key", "."), expect(",.", ""),
         prefs={"opt_chinese_punctuation": False}),
    case("enter-search-action", ("shot", "idle"), ("type", "nihao"), expect("", "ni'hao"), ("key", "enter"),
         expect("nihao", "", actions=""), ("key", "enter"), expect("nihao", "", actions="3"), field="search"),
    case("enter-multiline-newline", ("type", "nihao"), expect("", "ni'hao"), ("key", "enter"),
         expect("nihao", ""), ("key", "enter"), expect("nihao\n", ""), field="multiline"),
    case("no-learning-field",
         ("type", "shi"), expect("", "shi"), ("cand", 2), expect("十", ""),
         ("field", "text"), ("type", "shi"), expect("", "shi"), ("shot", "candidates"), ("key", "space"),
         expect("是", ""), field="nolearn"),
    case("logcat-has-no-input", ("type", "nihao"), expect("", "ni'hao"), ("key", "space"), expect("你好", ""),
         ("call", lambda s: s.check_log(["nihao", "ni hao", "ni'hao", "你好"]))),

    chinese_field("short_message"),
    chinese_field("email_subject"),
    chinese_field("web_multiline"),
    chinese_field("uri"),
    chinese_field("person_name"),
    *[password_english(field) for field in PASSWORDS],
    case("field-number-password-digits", ("swipe_key", "q", "down"), ("swipe_key", "w", "down"), expect("12", ""),
         field="number_password"),
    *[password_direct(field) for field in PASSWORDS],
    case("field-number-password-rejects-letters",
         ("shell", "true"), ("type", "nihao"), ("shot", "typed"), expect(text=""), field="number_password"),

    chinese_field("email"),
    chinese_field("long_message"),
    chinese_field("web_edit"),
    case("punctuation-then-word-then-space", ("key", ","), ("type", "nihao"), ("key", "space"), ("key", "space"),
         expect("，你好 ", "")),
    case("punctuation-cursor-moved-then-space", ("key", ","), expect("，", ""),
         ("shell", "input keyevent KEYCODE_DPAD_LEFT"), expect(cursor=0), ("key", "space"), expect(" ，", ""),
         prefs=SPACE_TO_ENGLISH),
    case("punctuation-after-composing-then-space", ("type", "nihao"), ("key", ","), expect("你好，", ""),
         ("key", "space"), expect("你好, ", ""),
         prefs=SPACE_TO_ENGLISH),
    case("clipboard-full-history-keeps-newest",
         ("copy", *[f"clip{i:02d}" for i in range(1, 53)]), ("clipboard", {"first": "clip52"}),
         prefs={**RECORDING, "clipboard_limit": 50}),
    case("clipboard-skips-sensitive-clip", ("copy_sensitive", "topsecret"), ("copy", "plainclip"),
         ("clipboard", {"present": ["plainclip"], "absent": ["topsecret"]}), prefs=RECORDING),
    case("clipboard-off-applies-at-once", ("toggle_setting", *CLIPBOARD_HISTORY, "false"), ("field", "text"),
         ("copy", "afteroff"), ("toolbar", "clipboard"), ("wait_text", "打开后会在本机记下复制的内容"), prefs=RECORDING),
    case("clipboard-on-applies-at-once", ("toggle_setting", *CLIPBOARD_HISTORY, "true"), ("field", "text"),
         ("copy", "afteron"), ("clipboard", {"present": ["afteron"]}), prefs={"utility.clipboard_history": False}),
    *[case(f"private-{field.replace('_', '-')}-records-nothing",
           ("copy", "hiddenclip"), ("toolbar", "emoji"), ("wait_text", "ABC"), ("picker", 0), ("tap_text", "ABC"),
           ("wait_gone", "panel_container"), ("type", keys), ("key", "space"), expect(typed, ""),
           ("field", "text"), ("clipboard", {"absent": ["hiddenclip"]}),
           ("pref", "stats_chars", lambda v: v in (None, "0"), "stays zero"),
           ("pref", "stats_keys", lambda v: v in (None, "0"), "stays zero"),
           ("pref", "emoji", lambda v: not v, "stays empty", "msime_recent"),
           ("type", "nihao"), ("key", "space"),
           ("pref", "stats_chars", lambda v: v not in (None, "0"), "counts again after leaving"),
           field=field, prefs=RECORDING)
      for field, keys, typed in (("password", "ab", "😀ab "), ("nolearn", "nihao", "😀你好"))],
    *[case(f"password-direct-with-{name}-settings", ("layout", "qwerty"),
           ("type", "ab"), ("swipe_key", "q", "down"), ("key", ","), ("key", "space"),
           expect("ab1, ", ""), ("shot", "typed"), field="password", prefs=prefs)
      for name, prefs in (("nine-key", NINE), ("zhuyin", ZHUYIN))],
    case("password-language-switch-stays-local",
         ("key", "lang"), ("type", "nihao"), expect("", "ni'hao"),
         ("field", "text"), ("type", "nihao"), expect("", "nihao"),
         ("field", "password"), ("type", "ab"), expect("ab", ""),
         field="password", prefs={"english_mode": True}),
    case("vibrate-with-duration",
         ("call", lambda s: s.note_vibrations()), ("type", "nihao"), expect("", "ni'hao"),
         ("call", lambda s: s.expect_vibration(50)), prefs={"haptic_mode": 1, "vibrate_ms": 50}),
    case("swipe-while-composing-types-letter", ("type", "ni"), expect("", "ni"), ("swipe_key", "a", "down"),
         expect("", "ni'a")),
    case("swipe-when-idle-types-symbol", ("swipe_key", "a", "down"), expect("@", "")),
    case("insert-while-composing-comma", ("type", "nihao"), expect("", "ni'hao"), ("key", ","),
         expect("你好，", "")),
    case("insert-while-composing-long-press", ("type", "nihao"), expect("", "ni'hao"), ("hold_key", "a"),
         expect("你好@", "")),
    case("insert-while-composing-nine-key-digit", ("type", "64426"), expect("", "ni'hao"),
         ("swipe_key", "2", "up"), expect("你好2", ""), prefs=NINE),
    case("insert-while-composing-emoji", ("type", "nihao"), expect("", "ni'hao"), ("hold_key", "enter"),
         ("wait_text", "ABC"), ("picker", 0), expect("你好😀", "")),
    case("quick-phrase-applies-at-once", ("add_phrase", "bvbq", "phrasehello"), ("field", "text"),
         ("type", "bvbq"), expect("", "bvbq"), ("shot", "candidates"), ("key", "space"),
         expect("phrasehello", "")),

    case("screens-settings", ("toolbar", "settings"), ("call", walk_settings)),
    case("screens-dictionary", ("call", lambda s: s.menu_item("词库与短语")),
         ("call", lambda s: s.walk_screens("dictionary"))),
    case("screens-home",
         ("shell", "am start -W -n app.msime.android.dev/app.msime.android.home.HomeActivity"),
         ("call", lambda s: s.walk_screens("home"))),
]
