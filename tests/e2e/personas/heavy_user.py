"""重度用户：小鹤双拼、成对标点、调过键盘高度，部分消息用外接键盘。见 heavy_user.md。"""

PROFILE = {
    "material": ["quanpin_chat.txt", "heavy_user.txt"],
    "scheme": "shuangpin",
    "hardware_rate": 0.2,
    "field": "chat",
    "prefs": {"chinese_scheme": 1, "shuangpin_scheme": 0, "opt_paired_punctuation": True, "keyboard_height_percent": 115},
    "pause_ms": (50, 220),
    "notice_ms": 250,
    "slip_rate": 0.02,
    "roll_rate": 0.25,
    "interrupt_rate": 0.08,
    "interruptions": ["switch_app", "rotate", "lock", "notification", "call", "app_clear", "kill"],
    "budget_ms": 1500,
    "limit_ms": 6000,
    "settle_ms": 300,
}
