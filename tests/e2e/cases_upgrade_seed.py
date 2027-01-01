from cases import NINE, WUBI, case, expect

CASES = [
    case("upgrade-seed-wubi", ("type", "wq"), ("cand", 1), expect("低", ""), prefs=WUBI),
    case("upgrade-seed-nine-key", ("type", "64426"), ("cand", 1), ("key", "space"), prefs=NINE, keep_files=True),
    case("upgrade-seed",
         ("add_phrase", "bvbq", "phrasehello"), ("field", "text"),
         ("type", "shijie"), ("cand", 1), expect("时节", ""),
         ("field", "text"), ("type", "shijie"), ("key", "space"), expect("时节", ""),
         ("choose_switch", "DATA", "utility.clipboard_history",
          ("utility.clipboard_history", "clipboard_enabled"), "true"),
         ("choose_option", "APPEARANCE", "appearance.tsf_preedit_style",
          ("appearance.field_preedit_style", "appearance.inline_preedit_style",
           "appearance.tsf_preedit_style"),
          ("输入框预编辑", "输入框里的拼音", "行内预编辑样式"),
          (("拼音分词", "拼音"), ("原始按键", "按键原文")), "raw"),
         ("choose_switch", "CANDIDATES", "general.emoji_mixed_input",
          ("mixed_emoji", "general.emoji_mixed_input", "opt_mixed_emoji"), "false"),
         ("choose_switch", "CANDIDATES", "general.kaomoji_mixed_input",
          ("general.kaomoji_mixed_input", "opt_mixed_kaomoji"), "true"),
         ("toggle_setting", "KEYBOARD", "android.popup_on_key_press", "popup_on_key_press", "false"),
         ("toggle_setting", "LANGUAGE", "input.japanese_edit_by_kana", "input.japanese_edit_by_kana", "false"),
         ("field", "text"), keep_files=True),
]
