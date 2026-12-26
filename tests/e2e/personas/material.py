"""聊天素材：一行一条消息，由带拼音的词组成。

    s001 | 今天:jintian 晚上:wanshang 吃:chi 什么:shenme ？

词的写法：`汉字:拼音` 作为一次组字打出、按空格选；`en:单词` 在英文状态打；`num:42` 数字；`nl` 消息内换行；
`say:see_you` 在英文状态连着打一句（下划线是空格）；`mix:review` 在中文状态直接打英文词、按空格选；
`emoji:😀`；标点 ，。？！：、（） 直接写。

`codes=True` 时（五笔、注音、日文）`文字:按键` 照抄按键，不按拼音校验；按键末尾的 `!` 表示打完自动上屏，
不按上屏键；注音的一声写作 `␠`。
"""
import re
from dataclasses import dataclass
from pathlib import Path

MARKS = "，。？！：、（）"
INITIALS = ["", "b", "p", "m", "f", "d", "t", "n", "l", "g", "k", "h", "j", "q", "x",
            "zh", "ch", "sh", "r", "z", "c", "s", "y", "w"]
FINALS = ["a", "o", "e", "i", "u", "v", "ai", "ei", "ui", "ao", "ou", "iu", "ie", "ve", "ue", "er",
          "an", "en", "in", "un", "vn", "ang", "eng", "ing", "ong", "ia", "iao", "ian", "iang",
          "iong", "ua", "uo", "uai", "uan", "uang"]
SYLLABLES = {i + f for i in INITIALS for f in FINALS}
HANZI = re.compile(r"^[一-鿿]+$")


@dataclass(frozen=True)
class Token:
    kind: str
    text: str
    keys: str = ""


@dataclass(frozen=True)
class Message:
    mid: str
    tokens: tuple

    @property
    def expected(self):
        return "".join(token.text for token in self.tokens)

    @property
    def traits(self):
        kinds = {token.kind for token in self.tokens}
        return sorted(kinds & {"english", "number", "mark", "emoji", "newline"})


def syllables(pinyin, count):
    """把连写的拼音切成 `count` 个音节，长音节优先；切不出返回 None。"""
    if not pinyin or not count:
        return [] if not pinyin and not count else None
    for length in range(min(6, len(pinyin)), 0, -1):
        if pinyin[:length] in SYLLABLES:
            rest = syllables(pinyin[length:], count - 1)
            if rest is not None:
                return [pinyin[:length], *rest]
    return None


def parse_token(raw, codes=False):
    if raw == "nl":
        return Token("newline", "\n")
    if raw in MARKS:
        return Token("mark", raw, raw)
    head, _, tail = raw.partition(":")
    if head == "en" and re.fullmatch(r"[a-z]+", tail):
        return Token("english", tail, tail)
    if head == "say" and re.fullmatch(r"[a-z]+(_[a-z]+)*", tail):
        return Token("english", tail.replace("_", " "), tail.replace("_", "␠"))
    if head == "mix" and re.fullmatch(r"[a-z]+", tail):
        return Token("chinese", tail, tail)
    if head == "num" and tail.isdigit():
        return Token("number", tail, tail)
    if head == "emoji" and tail:
        return Token("emoji", tail, tail)
    if codes and head and tail.rstrip("!"):
        return Token("chinese", head, tail)
    if not codes and HANZI.match(head) and syllables(tail, len(head)) is not None:
        return Token("chinese", head, tail)
    raise ValueError(f"bad token {raw!r}")


def parse(text, codes=False):
    messages, seen = [], set()
    for number, line in enumerate(text.splitlines(), 1):
        if not line.strip() or line.startswith("#"):
            continue
        mid, _, body = line.partition("|")
        mid = mid.strip()
        try:
            if not body.strip() or mid in seen:
                raise ValueError("empty message or repeated id")
            messages.append(Message(mid, tuple(parse_token(raw, codes) for raw in body.split())))
        except ValueError as error:
            raise ValueError(f"line {number}: {error}") from None
        seen.add(mid)
    return messages


def load(path, codes=False):
    return parse(Path(path).read_text(encoding="utf-8"), codes)
