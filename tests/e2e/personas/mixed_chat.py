"""中文状态下直接打英文词的混打。"""

PROFILE = {
    "material": "mixed_chat.txt",
    "field": "chat",
    "prefs": {},
    "pause_ms": (70, 320),
    "notice_ms": 250,
    "slip_rate": 0.01,
    "roll_rate": 0.1,
    "interrupt_rate": 0.08,
    "interruptions": ["switch_app", "rotate", "lock", "notification", "call", "app_clear", "kill"],
    "budget_ms": 1500,
    "limit_ms": 6000,
    "settle_ms": 300,
}
