"""注音短流程。见 short_flows.md。"""

PROFILE = {
    "material": "zhuyin_short.txt",
    "scheme": "code",
    "layout": "zhuyin",
    "commit": "enter",
    "field": "chat",
    "prefs": {"chinese_scheme": 3},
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
