"""以英文为主的聊天。"""

PROFILE = {
    "material": "english_chat.txt",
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
