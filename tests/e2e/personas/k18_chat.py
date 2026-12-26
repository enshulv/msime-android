"""十八键聊天：素材取全拼聊天的前六十条。"""

PROFILE = {
    "material": "quanpin_chat.txt",
    "first": 60,
    "layout": "k18",
    "field": "chat",
    "prefs": {"keyboard_type": 3},
    "pause_ms": (70, 320),
    "notice_ms": 250,
    "slip_rate": 0.0,
    "roll_rate": 0.1,
    "interrupt_rate": 0.08,
    "interruptions": ["switch_app", "rotate", "lock", "notification", "call", "app_clear", "kill"],
    "budget_ms": 1500,
    "limit_ms": 6000,
    "settle_ms": 300,
}
