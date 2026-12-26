"""按计划在键盘上打字，像人一样改错，并记下出了什么问题。

键盘对象要有：clear()、text()、sent()、act(actions)、view()、pick(i)、next_page()、send()、interrupt(kind)、
crashed()、shot(name)、clock()、sleep(s)。`actions` 是计划里的 tap、swipe、emoji 基本动作（见 FORMAT.md）。
"""
import judge

PICKS = 5
PAGES = 5
DIFFERENT = {"wrong", "missing", "extra", "swapped"}


def taps(keys, pause):
    return [{"tap": "space" if key == "␠" else key, "pause": pause} for key in keys]


def keys_pressed(actions):
    return sum(3 if "emoji" in action else 1 for action in actions)


class Actor:
    def __init__(self, keyboard, profile, replay):
        self.keyboard = keyboard
        self.profile = profile
        self.replay = replay

    def watch(self, expected):
        k = self.keyboard
        return judge.watch(k.text, k.clock, k.sleep, expected, self.profile["budget_ms"],
                           self.profile["limit_ms"], self.profile["settle_ms"])

    def step(self, step, base, record):
        """在 `base` 之后打一个词；返回打完时编辑框里的文字。"""
        k, chinese = self.keyboard, step["kind"] == "chinese"
        expected = base + step["text"]
        record["keys"] += keys_pressed(step["actions"])
        if chinese:
            record["words"] += 1
        if chinese and step["actions"][-1].get("tap") in ("space", "enter"):
            k.act(step["actions"][:-1])
            shown = k.view()
            k.act(step["actions"][-1:])
        else:
            shown = None
            k.act(step["actions"])
        text, issues = self.watch(expected)
        if chinese:
            self.as_shown(shown, shown and shown["highlight"], base, text, record)
            if DIFFERENT & {i["kind"] for i in issues}:
                return self.choose(step, base, text, record)
            record["first_hits"] += 1
        record["issues"] += issues
        return text

    def as_shown(self, shown, index, base, text, record):
        """上屏的必须是高亮的或点的那个候选。"""
        if not shown or not 0 <= index < len(shown["candidates"]):
            return
        record["shown"] += 1
        promised = base + shown["candidates"][index].rstrip("*")
        if not text.startswith(promised):
            record["issues"].append({"kind": "shown-differs", "at": len(base),
                                     "expected": shown["candidates"][index], "got": text[len(base):]})

    def find(self, word, record):
        """按键盘报告的候选翻页找词。返回 (当前页, 下标) 或 (当前页, None)。"""
        for _ in range(PAGES):
            shown = self.keyboard.view()
            if not shown:
                return None, None
            plain = [candidate.rstrip("*") for candidate in shown["candidates"]]
            if word in plain:
                return shown, plain.index(word)
            self.keyboard.next_page()
            record["keys"] += 1
        return shown, None

    def choose(self, step, base, committed, record):
        """首选不是要的词：删掉，往后选。"""
        k = self.keyboard
        for index in range(1, PICKS + 1):
            added = len(committed) - len(base) if committed.startswith(base) else None
            if added is None or added < 0:
                record["issues"] += judge.differences(base + step["text"], committed)
                return committed
            wait = self.profile["pause_ms"][0]
            k.act(taps(["delete"] * added + list(step["keys"]), wait))
            picture = k.shot(f"{record['mid']}-pick{index}")
            shown, found = self.find(step["text"], record)
            if shown and found is None:
                k.act(taps(["delete"] * len(step["keys"]), wait))
                break
            slot = index if found is None else found
            k.pick(slot)
            record["keys"] += added + len(step["keys"]) + 1
            committed, issues = self.watch(base + step["text"])
            self.as_shown(shown, slot, base, committed, record)
            if committed == base + step["text"]:
                record["issues"] += [i for i in issues if i["kind"] != "late"]
                record["picked"].append({"word": step["text"], "index": slot, "candidates": picture})
                return committed
        record["issues"].append({"kind": "not-selectable", "at": len(base), "expected": step["text"],
                                 "got": committed[len(base):]})
        return committed

    def interrupt(self, interruption, step, base, record):
        """中途离开。半截拼音可以留一次或丢掉，不能出现两次。"""
        k = self.keyboard
        half = ""
        if interruption["mid_composition"] and step["kind"] == "chinese":
            half = step["keys"][:max(1, len(step["keys"]) // 2)]
            k.act(taps(half, self.profile["pause_ms"][0]))
        k.interrupt(interruption["type"])
        k.sleep(self.profile["settle_ms"] / 1000)
        text = k.text()
        if interruption["type"] == "app_clear":
            allowed = [""]
        else:
            allowed = [base] + ([base + half] if half else [])
        plain = text.replace(" ", "").replace("'", "")
        if plain not in [a.replace(" ", "").replace("'", "") for a in allowed]:
            record["issues"] += [dict(i, after=interruption["type"]) for i in judge.differences(allowed[0], text)]
        record["interrupted"] = interruption["type"]
        k.act(taps(["delete"] * max(0, len(text) - len(allowed[0])), self.profile["pause_ms"][0]))
        return allowed[0]

    def message(self, message):
        k = self.keyboard
        record = {"mid": message["mid"], "chars": len(message["expect"]), "keys": 0, "words": 0,
                  "first_hits": 0, "shown": 0, "issues": [], "picked": []}
        k.clear()
        sent_before = len(k.sent())
        base = ""
        for number, step in enumerate(message["steps"]):
            interruption = message["interruption"]
            if interruption and interruption["before"] == number:
                base = self.interrupt(interruption, step, base, record)
                if interruption["type"] == "app_clear" and number:
                    for earlier in message["steps"][:number]:
                        base = self.step(earlier, base, record)
            base = self.step(step, base, record)
        if len(k.sent()) != sent_before:
            record["issues"].append({"kind": "missent", "at": 0, "expected": "", "got": k.sent()[sent_before]})
        k.send()
        k.sleep(self.profile["settle_ms"] / 1000)
        sent = k.sent()[sent_before:]
        record["sent"] = sent[-1] if sent else None
        if sent != [message["expect"]]:
            got = sent[-1] if sent else ""
            record["issues"] += judge.differences(message["expect"], got) or \
                [{"kind": "missent", "at": 0, "expected": message["expect"], "got": repr(sent)}]
        if k.crashed():
            record["issues"].append({"kind": "crash", "at": 0, "expected": "", "got": k.crashed()[-500:]})
        if record["issues"]:
            record["screenshot"] = k.shot(f"{message['mid']}-end")
            record["replay"] = self.replay.format(mid=message["mid"])
        return record
