"""九宫格单手打字。步骤与判定点见 nine_one_hand.md。"""

PROFILE = {
    "material": "nine_one_hand.txt",
    "scheme": "nine",
    "layout": "nine",
    "field": "chat",
    "prefs": {"keyboard_type": 1, "android.one_handed": "right"},
    "pause_ms": (120, 450),
    "notice_ms": 250,
    "slip_rate": 0.03,
    "roll_rate": 0.0,
    "interrupt_rate": 0.08,
    "interruptions": ["switch_app", "rotate", "lock", "notification", "call", "app_clear", "kill"],
    "budget_ms": 1500,
    "limit_ms": 6000,
    "settle_ms": 300,
}
