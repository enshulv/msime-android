"""全拼 26 键聊天，画像里比重最大的一份。步骤与判定点见 quanpin_chat.md。"""

PROFILE = {
    "material": "quanpin_chat.txt",
    "field": "chat",
    "prefs": {},
    "pause_ms": (70, 320),
    "notice_ms": 250,
    "slip_rate": 0.02,
    "roll_rate": 0.15,
    "interrupt_rate": 0.08,
    "interruptions": ["switch_app", "rotate", "lock", "notification", "call", "app_clear", "kill"],
    "budget_ms": 1500,
    "limit_ms": 6000,
    "settle_ms": 300,
}
