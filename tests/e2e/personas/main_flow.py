"""主流程：改动后快速重跑，取全拼聊天的前 20 句。"""

PROFILE = {
    "material": "quanpin_chat.txt",
    "first": 20,
    "field": "chat",
    "prefs": {},
    "pause_ms": (70, 320),
    "notice_ms": 250,
    "slip_rate": 0.02,
    "roll_rate": 0.15,
    "interrupt_rate": 0.2,
    "interruptions": ["switch_app", "rotate", "lock", "notification", "call", "app_clear", "kill"],
    "budget_ms": 1500,
    "limit_ms": 6000,
    "settle_ms": 300,
}
