#!/usr/bin/env python3
"""逗号、句号键面的拍图与核对。

    bash tests/e2e/emulator.sh python3 tests/e2e/mark_faces_shots.py --apk app.apk --out results

每个场景一张 <场景>.png；日志里每个场景一行 CHECK，键面、上屏的字与预期有一处对不上就记失败。
"""
import argparse
import json
import os
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402

TEXT, URI, PASSWORD = 0x1, 0x11, 0x81
NINE = {"keyboard_type": 1}
JAPANESE = {"japanese_mode": True}
HANDWRITING = {"android.handwriting_enabled": True}
ENGLISH_MARKS = {"opt_chinese_punctuation": False}
MARKS = ("，", "。", "？", "！", ",", ".", "?", "!")


def scene(name, faces, prefs=None, field="nolearn", english=False, input_type=TEXT, badge="中"):
    return {"name": name, "faces": faces, "prefs": prefs or {}, "field": field, "english": english,
            "input_type": input_type, "badge": "En" if english else badge}


KEYS = [
    scene("26-chinese", ("，", "。")),
    scene("26-english", (",", "."), english=True),
    scene("26-chinese-punctuation-off", (",", "."), prefs=ENGLISH_MARKS),
    scene("26-locked-english", (",", "."), prefs={"input.punctuation_lock": "english"}),
    scene("26-address-field", (",", "."), field="uri", input_type=URI),
    scene("26-password-field", (",", "."), field="password", input_type=PASSWORD, badge="En"),
    scene("26-full-width-english-marks", ("，", "．"), prefs={**ENGLISH_MARKS, "opt_full_width": True}),
    scene("9-chinese", ("", "。"), prefs=NINE),
    scene("9-english", ("", "."), prefs=NINE, english=True),
    scene("japanese", ("、", "。"), prefs=JAPANESE, badge="日"),
]

LAYOUT_KEYS = {"26": {"q", "p", "m"}, "9": {"2", "5", "9"}, "japanese": {"q", "ー", "m"}}


def check(name, face, typed, expected):
    verdict = "ok" if face == typed == expected else "MISMATCH"
    print(f"CHECK {name} face={face!r} typed={typed!r} expected={expected!r} {verdict}", flush=True)
    if verdict != "ok":
        raise driver.Failure(name, expected, {"face": face, "typed": typed})


class Run:
    def __init__(self, device, out):
        self.device, self.out = device, out

    def faces(self):
        dumped = self.device.shell(f"dumpsys activity service {self.session.ime}", check=False)
        for line in dumped.splitlines():
            head, found, body = line.strip().partition("MSIME-FACES ")
            if found:
                return json.loads(body)
        return None

    def open(self, wanted):
        self.session = driver.Session(self.device, self.out, wanted["prefs"])
        self.session.reset()
        self.session.open(wanted["field"])
        if wanted["english"]:
            self.session.tap_key("lang")

        def shown():
            faces = self.faces()
            if faces is None or faces["badge"] != wanted["badge"]:
                return None
            return faces

        driver.wait_for(f"{wanted['name']} keyboard", shown)
        time.sleep(2)

    def confirm(self, wanted):
        faces = self.faces()
        layout = "japanese" if wanted["prefs"] == JAPANESE else wanted["name"].split("-")[0]
        if layout in LAYOUT_KEYS and not LAYOUT_KEYS[layout] <= set(faces["keys"]):
            raise driver.Failure("keyboard", sorted(LAYOUT_KEYS[layout]), faces["keys"])
        if faces["inputType"] & 0xFFF != wanted["input_type"] or faces["badge"] != wanted["badge"]:
            raise driver.Failure("field and language", (wanted["input_type"], wanted["badge"]),
                                 (faces["inputType"], faces["badge"]))
        return faces

    def committed(self):
        actual = self.session.result()
        return "" if actual is None else actual["committed"]

    def typed_by(self, act):
        before = self.committed()
        act()
        driver.wait_for("a mark in the editor", lambda: self.committed() != before)
        time.sleep(0.5)
        return self.committed()[len(before):]

    def shoot(self, name):
        time.sleep(1)
        self.session.shot(name)
        print(f"SHOT {name}", flush=True)

    def keys(self, wanted):
        self.open(wanted)
        faces = self.confirm(wanted)
        self.shoot(wanted["name"])
        for key, part, expected in ((",", "comma", wanted["faces"][0]), (".", "period", wanted["faces"][1])):
            face = faces[part]
            if not expected:
                check(f"{wanted['name']} no {key!r} key", face, "", "")
                continue
            check(f"{wanted['name']} {key!r}", face, self.typed_by(lambda: self.session.tap_key(key)), expected)
        if wanted["prefs"] == NINE:
            typed = self.typed_by(lambda: self.session.tap_key("1"))
            expected = "," if wanted["english"] else "，"
            check(f"{wanted['name']} comma from key 1", expected, typed, expected)

    def bubble(self, name, mark, english):
        wanted = scene(name, None, english=english)
        self.open(wanted)
        self.confirm(wanted)
        rect = self.session.key_rect(".")
        self.session.hold(driver.keyboard.center(rect))
        item = driver.wait_for(f"bubble item {mark}", lambda: self.session.find(text=mark))
        self.shoot(name)
        check(name, item.get("text"), self.typed_by(lambda: self.session._tap_node(item)), mark)

    def handwriting(self, name, english):
        wanted = scene(name, None, prefs=HANDWRITING, english=english)
        self.open(wanted)
        self.confirm(wanted)
        self.session.toolbar("menu")
        self.session.tap_text("手写")

        def keys():
            tree = self.session.dump()
            found = [self.session.find(text=m, tree=tree) for m in MARKS]
            found = [node for node in found if node is not None]
            return found if len(found) == 4 else None

        nodes = driver.wait_for("handwriting mark keys", keys)
        self.shoot(name)
        expected = [",", ".", "?", "!"] if english else ["，", "。", "？", "！"]
        nodes.sort(key=lambda n: driver._bounds(n)[0])
        for node, mark in zip(nodes, expected):
            check(f"{name} {mark!r}", node.get("text"), self.typed_by(lambda: self.session._tap_node(node)), mark)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    device = driver.Device(args.adb, args.serial)
    device.become_root()
    driver.use_chinese(device)
    device.become_root()
    device.shell("svc power stayon true; settings put global window_animation_scale 0; "
                 "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
    driver.settle(device)
    device.adb("install", "--no-incremental", "-r", "-t", str(Path(args.apk).resolve()), timeout=600)
    run = Run(device, out)
    scenes = [(wanted["name"], lambda wanted=wanted: run.keys(wanted)) for wanted in KEYS]
    scenes += [("handwriting-chinese", lambda: run.handwriting("handwriting-chinese", False)),
               ("handwriting-english", lambda: run.handwriting("handwriting-english", True)),
               ("bubble-chinese", lambda: run.bubble("bubble-chinese", "！", False)),
               ("bubble-english", lambda: run.bubble("bubble-english", "!", True))]
    failed = []
    for name, walk in scenes:
        try:
            walk()
        except Exception:
            traceback.print_exc()
            failed.append(name)
            run.session.shot(f"failed-{name}")
    print(f"SUMMARY failed: {failed}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
