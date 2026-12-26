"""把消息展开成可重放的步骤清单：打什么、多快、哪里按错。

结果只取决于素材、画像和随机种子，同一天能分别打进新旧两个版本，单条消息也能单独重放。
"""
import json
import random

import keyboard
import material

MARK_ACTIONS = {
    "qwerty": {"，": ("tap", ","), "。": ("tap", "."), "、": ("tap", ","), "？": ("swipe", "m"),
               "！": ("swipe", "n"), "：": ("swipe", "v")},
    "nine": {"，": ("tap", "1"), "。": ("tap", ".")},
    "zhuyin": {"，": ("tap", ","), "。": ("tap", ".")},
    "k14": {"，": ("tap", ","), "。": ("tap", ".")},
    "k18": {"，": ("tap", ","), "。": ("tap", ".")},
}
GROUPED = ("k14", "k18")
HARDWARE_MARKS = "，。（）"
DIGIT_KEYS = dict(zip("1234567890", "qwertyuiop"))
T9 = {letter: str(digit) for digit, letters in
      enumerate("abc def ghi jkl mno pqrs tuv wxyz".split(), 2) for letter in letters}

# 小鹤双拼，与引擎内置表一致。
XIAOHE_INITIALS = {"sh": "u", "ch": "i", "zh": "v"}
XIAOHE_FINALS = dict(pair.split("=") for pair in (
    "a=a ai=d an=j ang=h ao=c e=e ei=w en=f eng=g er=r o=o ou=z iu=q uan=r ue=t ve=t un=y u=u i=i uo=o "
    "ie=p ong=s iong=s uai=k ing=k uang=l iang=l ua=x ia=x ui=v v=v in=b iao=n ian=m").split())
XIAOHE_ZERO = {"a": "aa", "ai": "ai", "an": "an", "ao": "ao", "ang": "ah", "e": "ee", "ei": "ei", "en": "en",
               "eng": "eg", "er": "er", "o": "oo", "ou": "ou"}


def xiaohe(syllable):
    if syllable in XIAOHE_ZERO:
        return XIAOHE_ZERO[syllable]
    head = syllable[:2] if syllable[:2] in XIAOHE_INITIALS else syllable[:1]
    return XIAOHE_INITIALS.get(head, head) + XIAOHE_FINALS[syllable[len(head):]]


# 自然码双拼，与引擎内置表一致；声母与零声母同小鹤。
ZIRANMA_FINALS = dict(pair.split("=") for pair in (
    "iu=q ia=w ua=w e=e uan=r ue=t ve=t ing=y uai=y u=u i=i o=o uo=o un=p a=a iong=s ong=s iang=d uang=d en=f "
    "eng=g ang=h an=j ao=k ai=l ei=z ie=x iao=c ui=v v=v ou=b in=n ian=m er=r").split())


def ziranma(syllable):
    if syllable in XIAOHE_ZERO:
        return XIAOHE_ZERO[syllable]
    head = syllable[:2] if syllable[:2] in XIAOHE_INITIALS else syllable[:1]
    return XIAOHE_INITIALS.get(head, head) + ZIRANMA_FINALS[syllable[len(head):]]


def encode(token, scheme):
    """这个词在某方案下要按的键。"""
    if scheme == "nine":
        return "".join(T9[letter] for letter in token.keys)
    if scheme == "shuangpin":
        return "".join(xiaohe(s) for s in material.syllables(token.keys, len(token.text)))
    return token.keys.rstrip("!")


def neighbours(key, layout="qwerty"):
    """同一版面上与它相邻的字符键。"""
    rows = [[name for name, _ in row if len(name) == 1 and name not in ",."] for row in keyboard.LAYOUTS[layout]]
    out = []
    for r, row in enumerate(rows):
        if key in row:
            i = row.index(key)
            out += [row[j] for j in (i - 1, i + 1) if 0 <= j < len(row)]
            out += [rows[n][min(i, len(rows[n]) - 1)] for n in (r - 1, r + 1) if 0 <= n < len(rows) and rows[n]]
    # 九宫格的 1 是标点键，误按会把组字连标点一起上屏，一次删除收不回来
    return sorted(set(out) - {key, "1" if layout == "nine" else key})


def pause(rng, profile):
    low, high = profile["pause_ms"]
    return int(rng.triangular(low, high, low + (high - low) * 0.25))


def key_name(char):
    return "space" if char == "␠" else char


def keystrokes(word, rng, profile):
    """各字母及其前面的停顿；部分与下一个键重叠，部分按错后删掉。"""
    actions = []
    for letter in map(key_name, word):
        near = neighbours(letter, profile.get("layout", "qwerty"))
        wait = pause(rng, profile)
        if rng.random() < profile["slip_rate"] and near:
            actions.append({"tap": rng.choice(near), "pause": wait, "slip": True})
            actions.append({"tap": "delete", "pause": wait + profile["notice_ms"]})
        actions.append({"tap": letter, "pause": wait})
    rolled = False
    for first, second in zip(actions, actions[1:]):
        clean = "slip" not in first and "delete" not in (first["tap"], second["tap"])
        rolled = (not rolled and clean and first["tap"] != second["tap"] and rng.random() < profile["roll_rate"])
        if rolled:
            first["roll"] = True
    return actions


def lower(token, rng, profile):
    """把一个词展开成基本动作，驱动不用懂拼音，也不用掷随机数。"""
    tap = lambda key: {"tap": key, "pause": pause(rng, profile)}
    scheme, layout = profile.get("scheme", "quanpin"), profile.get("layout", "qwerty")
    if token.kind == "chinese":
        keys = keystrokes(encode(token, scheme), rng, profile)
        return keys if token.keys.endswith("!") else keys + [tap(profile.get("commit", "space"))]
    if token.kind == "english":
        return [tap("lang"), *keystrokes(token.keys, rng, profile), tap("lang")]
    if token.kind == "number":
        if layout in GROUPED:
            return [{"emoji": token.text, "pause": pause(rng, profile)}]
        if layout == "nine":
            return [{"swipe": d, "up": True, "pause": pause(rng, profile)} for d in token.text]
        return [{"swipe": DIGIT_KEYS[d], "pause": pause(rng, profile)} for d in token.text]
    if token.kind == "mark":
        if layout in GROUPED and token.text not in MARK_ACTIONS[layout]:
            return [{"emoji": token.text, "pause": pause(rng, profile)}]
        how, key = MARK_ACTIONS[layout][token.text]
        return [{how: key, "pause": pause(rng, profile)}]
    if token.kind == "emoji":
        return [{"emoji": token.text, "pause": pause(rng, profile)}]
    return [tap("enter")]


def hardware_actions(token, rng, profile):
    """外接键盘打同一个词：没有滑动、重叠和按错。"""
    keys = [token.text] if token.kind == "mark" else [*encode(token, profile.get("scheme", "quanpin")), "space"]
    return [{"tap": key, "pause": pause(rng, profile), "hw": True} for key in keys]


def typable_on_hardware(message):
    return all(t.kind == "chinese" or t.kind == "mark" and t.text in HARDWARE_MARKS for t in message.tokens)


def message_steps(message, rng, profile, hardware=False):
    steps, done = [], ""
    for token in message.tokens:
        done += token.text
        actions = (hardware_actions if hardware else lower)(token, rng, profile)
        step = {"kind": token.kind, "text": token.text, "expect": done, "actions": actions}
        if token.kind == "chinese":
            step["keys"] = encode(token, profile.get("scheme", "quanpin"))
        elif token.kind == "english":
            step["keys"] = token.keys
        steps.append(step)
    return steps


def build(messages, profile, seed, only=None):
    plan = []
    for message in messages:
        rng = random.Random(f"{seed}:{message.mid}")
        rate = profile.get("hardware_rate", 0)
        paired = any(t.text in ("（", "）") for t in message.tokens)
        hardware = typable_on_hardware(message) and (paired or bool(rate) and rng.random() < rate)
        steps = message_steps(message, rng, profile, hardware)
        interruption = None
        if rng.random() < profile["interrupt_rate"]:
            interruption = {"type": rng.choice(profile["interruptions"]),
                            "before": rng.randrange(len(steps)), "mid_composition": rng.random() < 0.4}
        if only is None or message.mid in only:
            entry = {"mid": message.mid, "expect": message.expected, "steps": steps, "interruption": interruption}
            if hardware:
                entry["input"] = "hardware"
            plan.append(entry)
    return plan


def write(path, plan, persona, profile, seed):
    header = {"format": "msime-plan/1", "persona": persona, "seed": seed, "messages": len(plan)}
    header["layout"] = profile.get("layout", "qwerty")
    header.update({key: profile[key] for key in ("prefs", "field", "budget_ms", "limit_ms", "settle_ms")})
    lines = [json.dumps(line, ensure_ascii=False, sort_keys=True) for line in [header, *plan]]
    path.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
