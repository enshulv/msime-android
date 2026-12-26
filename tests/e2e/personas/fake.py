"""只存在于内存里的键盘，可以打开各种故障，用来证明量具会红。

故障（FAULTS）：drop、extra、swap（某次上屏出错），late（两秒后才到），again（对了之后又变），
send（换行变成发送），jump（键盘高度变化），crash，shown（空格上屏的与显示的不一致）。
"""

PUNCTUATION = {",": "，", ".": "。"}
SWIPED = {"m": "？", "n": "！", "v": "：", **{key: digit for digit, key in zip("1234567890", "qwertyuiop")}}

FAULTS = ("drop", "extra", "swap", "late", "again", "send", "jump", "crash", "shown")


class FakeKeyboard:
    def __init__(self, plan, fault=None, nth=3, second=(), dumps=True, profile=None):
        profile = profile or {}
        self.dumps = dumps
        self.layout = profile.get("layout", "qwerty")
        self.marks = dict(PUNCTUATION)
        if profile.get("japanese"):
            self.marks[","] = "、"
        if self.layout == "nine":
            self.marks["1"] = "，"
        self.words, self.auto = {}, set()
        for step in (s for m in plan for s in m["steps"] if s["kind"] == "chinese"):
            if step["text"] not in self.words.setdefault(step["keys"], []):
                self.words[step["keys"]].append(step["text"])
            if step["actions"][-1].get("tap") not in ("space", "enter"):
                self.auto.add(step["keys"])
        self.second = set(second)
        self.fault, self.nth, self.commits, self.spaces = fault, nth, 0, 0
        self.now = 0.0
        self.field, self.composing, self.english = "", "", False
        self.pending, self.messages_sent = [], []
        self.heights = [770]
        self.latencies = []
        self.failed = ""

    def clock(self):
        return self.now

    def sleep(self, seconds):
        self.now += seconds
        for due, change in list(self.pending):
            if due <= self.now:
                self.pending.remove((due, change))
                self.field = change(self.field)

    def text(self):
        return self.field + self.composing

    def sent(self):
        return list(self.messages_sent)

    def clear(self):
        self.field, self.composing, self.pending = "", "", []

    def newline(self):
        if self.fault == "send":
            self.send()
        else:
            self._commit("\n")

    def _commit(self, text):
        self.commits += 1
        hit = self.commits == self.nth
        if hit and self.fault == "drop":
            text = text[:-1]
        elif hit and self.fault == "extra":
            text += text[-1]
        elif hit and self.fault == "swap":
            self.field += text
            self.field = self.field[:-2] + self.field[-1] + self.field[-2]
            return
        elif hit and self.fault == "late":
            self.pending.append((self.now + 2, lambda field, t=text: field + t))
            return
        elif hit and self.fault == "again":
            self.pending.append((self.now + 0.2, lambda field, t=text: field + t))
        elif hit and self.fault == "jump":
            self.heights.append(830)
        elif hit and self.fault == "crash":
            self.failed = "FATAL EXCEPTION in the fake keyboard"
        self.field += text

    def act(self, actions):
        for action in actions:
            self.now += action["pause"] / 1000
            key = action.get("tap")
            if "emoji" in action:
                self._commit(action["emoji"])
            elif "swipe" in action:
                self._commit(action["swipe"] if action.get("up") else SWIPED[action["swipe"]])
            elif key == "delete":
                self.delete(1)
            elif key == "space" and self.layout != "zhuyin":
                self.space()
            elif key == "enter":
                self.space() if self.composing else self.newline()
            elif key == "lang":
                self.language()
            elif key in self.marks:
                self._commit(self.marks[key])
            elif key in ("，", "。", "（", "）"):
                self._commit(key)
            else:
                self.composing += "␠" if key == "space" else key
                self.latencies.append(20)
                if self.composing in self.auto:
                    self.space()

    def _candidates(self, word):
        right = self.words.get(word, [word])
        wrong = "错" * len(right[0])
        return [wrong, *right] if word in self.second else [*right, wrong]

    def view(self):
        if not self.dumps or not self.composing:
            return None
        return {"preedit": self.composing, "candidates": self._candidates(self.composing), "highlight": 0, "page": 0}

    def next_page(self):
        pass

    def space(self):
        word, self.composing = self.composing, ""
        text = self._candidates(word)[0]
        self.spaces += 1
        if self.fault == "shown" and self.spaces == self.nth:
            text = "别" * len(text)
        self._commit(text)

    def pick(self, index):
        word, self.composing = self.composing, ""
        candidates = self._candidates(word)
        self._commit(candidates[min(index, len(candidates) - 1)])

    def language(self):
        word, self.composing = self.composing, ""
        if word:
            self._commit(word)
        self.english = not self.english

    def delete(self, count):
        for _ in range(count):
            if self.composing:
                self.composing = self.composing[:-1]
            else:
                self.field = self.field[:-1]

    def send(self):
        self.messages_sent.append(self.field)
        self.field = ""

    def interrupt(self, kind):
        self.composing = ""
        if kind == "app_clear":
            self.field = ""

    def crashed(self):
        return self.failed

    def shot(self, name):
        return f"{name}.png"
