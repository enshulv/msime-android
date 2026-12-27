"""日文短流程。见 short_flows.md。"""

PROFILE = {
    "material": "japanese_short.txt",
    "scheme": "code",
    "japanese": True,
    "field": "chat",
    "prefs": {"japanese_mode": True, "keybindings.language_switch_target": "chinese_japanese"},
    "pause_ms": (70, 320),
    "notice_ms": 250,
    "slip_rate": 0.0,
    "roll_rate": 0.05,
    "interrupt_rate": 0.1,
    "interruptions": ["switch_app", "rotate", "lock"],
    "budget_ms": 1500,
    "limit_ms": 6000,
    "settle_ms": 300,
}
