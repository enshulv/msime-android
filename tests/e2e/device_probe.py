"""设备验收共用的部分：读键盘窗口、转屏、等读数停稳、判定、逐步记录。"""
import json
import re
import shlex
import time
import traceback

import driver
import run

SETTLE_SECONDS = 20.0
SETTLE_READS = 3
SETTLE_INTERVAL = 0.5
TAP_SHARES = (1 / 3, 2 / 3)
TAP_ROOM_DP = 16
HIDE_SECONDS = 3
CHANGED_SETTINGS = (
    ("secure", "default_input_method"), ("secure", "enabled_input_methods"),
    ("secure", "selected_input_method_subtype"),
    ("system", "accelerometer_rotation"), ("system", "user_rotation"),
    ("global", "window_animation_scale"), ("global", "transition_animation_scale"),
    ("global", "animator_duration_scale"), ("global", "stay_on_while_plugged_in"),
    ("secure", "show_ime_with_hard_keyboard"),
)


class Skip(Exception):
    pass


def parse_ime_window(dump):
    block = re.search(r"Window #\d+ Window\{\w+ u\d+ InputMethod\}.*?(?=\n\s*Window #\d+ |\Z)", dump, re.S)
    if not block:
        return {}
    text = block.group(0)
    frame = re.search(r"(?:mFrame=|\bframe=)\[(-?\d+),(-?\d+)\]\[(\d+),(\d+)\]", text)
    given = re.search(r"mGivenContentInsets=\[(\d+),(\d+)\]", text)
    asked = re.search(r"Requested w=\d+ h=(\d+)", text)
    display = re.search(r"display=\[\d+,(\d+)\]\[\d+,(\d+)\]", text)
    found = {"visible": "mHasSurface=true" in text}
    if asked and display:
        found["short"] = int(asked.group(1)) != int(display.group(2)) - int(display.group(1))
    if frame:
        found["frame"] = [int(v) for v in frame.groups()]
    if frame and given:
        found["top"] = found["frame"][1] + int(given.group(2))
    region = re.search(r"touchable region=([^\n]+)", text)
    if region:
        found["region"] = region.group(1).strip()
    return found


def reading(state, window):
    return {"keyboard_top": window.get("top"), "app_keyboard_height": state.get("imeBottom"),
            "editor_bottom": state.get("editorBottom"), "text": state.get("text")}


def moved(before, now):
    problems = []
    if now["keyboard_top"] != before["keyboard_top"]:
        problems.append(f"keyboard starts at {now['keyboard_top']}, before at {before['keyboard_top']}")
    if now["app_keyboard_height"] != before["app_keyboard_height"]:
        problems.append(f"the app got a keyboard height of {now['app_keyboard_height']}, "
                        f"before {before['app_keyboard_height']}")
    if now["text"] == before["text"] and now["editor_bottom"] != before["editor_bottom"]:
        problems.append(f"editor ends at {now['editor_bottom']}, before with the same text {before['editor_bottom']}")
    return problems


def covered(seen):
    top, editor = seen["keyboard_top"], seen["editor_bottom"]
    if top is None:
        return ["no keyboard window to compare with"]
    return [f"editor ends at {editor}, keyboard starts at {top}"] if editor > top else []


def tap_points(state, window):
    above = min(state["editorTop"], window.get("top", state["editorTop"]))
    room = above - state["contentTop"]
    if room < TAP_ROOM_DP * state["density"]:
        return []
    return [(state["width"] / 2, state["contentTop"] + room * share) for share in TAP_SHARES]


def within(rect, outer):
    return rect[0] >= outer[0] and rect[1] >= outer[1] and rect[2] <= outer[2] and rect[3] <= outer[3]


def takes_touches_above_itself(window, chip=False):
    rects = [[int(v) for v in found]
             for found in re.findall(r"\((-?\d+),(-?\d+),(-?\d+),(-?\d+)\)", window.get("region", ""))]
    tops = [rect[1] for rect in rects if not (chip and within(rect, chip))]
    if not tops or "top" not in window or min(tops) >= window["top"]:
        return []
    return [f"the keyboard takes touches from {min(tops)}, it starts at {window['top']}"]


def require(problems):
    assert not problems, "; ".join(problems)


def bounds_of(node):
    return [int(v) for v in re.findall(r"-?\d+", node.get("bounds"))]


class Probe:
    def __init__(self, device, out, rounds, connected=False):
        self.device, self.out, self.rounds = device, out, rounds
        self.connected = connected
        self.notes = []
        self.component = driver.PAGE
        self.records = []
        self.problems = []
        self.session = None
        self.check = ""

    def use(self, prefs=None):
        self.require_alive()
        self.session = driver.Session(self.device, self.out, prefs or {})
        self.session.connected = self.connected
        self.session.component = self.component
        self.session.reset()
        return self.session

    def step(self, name, action):
        name = f"{self.check}-{name}"
        started = time.monotonic()
        print(f"STEP {name}", flush=True)
        record = {"name": name, "status": "PASS"}
        self.problems, self.notes, self.session = [], [], None
        try:
            record["result"] = action()
            self.require_sound()
        except Skip as skip:
            try:
                self.require_sound()
                record.update(status="SKIP", error=str(skip))
            except AssertionError as broken:
                self.failed(record, f"{broken}; then skipped: {skip}")
        except Exception as error:
            traceback.print_exc()
            self.failed(record, self.explain(error))
        if self.notes:
            record["notes"] = self.notes
        record["seconds"] = round(time.monotonic() - started, 1)
        print(f"{record['status']:4} {json.dumps(record, ensure_ascii=False)[:700]}", flush=True)
        self.records.append(record)
        (self.out / "records.json").write_text(json.dumps(self.records, ensure_ascii=False, indent=1), "utf-8")
        return record["status"] == "PASS"

    def require_sound(self):
        require(self.problems)
        self.require_alive()

    def failed(self, record, error):
        record.update(status="FAIL", error=error[:900])
        self.evidence(record["name"])

    def explain(self, error):
        if not isinstance(error, driver.Failure):
            return repr(error)
        try:
            seen = self.on_screen()
        except Exception as again:
            seen = f"the screen could not be read: {again!r}"
        return f"waited for {error.what}, {error.actual}; {seen}"

    def require_alive(self):
        if self.session is None:
            return
        crash = self.session.crashes()
        assert not crash, f"crash: {crash[-600:]}"
        stuck = [line for line in self.session.anrs() if driver.PACKAGE in line]
        assert not stuck, f"not responding: {stuck[-1]}"

    def evidence(self, name):
        try:
            self.session.shot(f"failed-{name}")
            folder = self.out / f"failed-{name}"
            folder.mkdir(exist_ok=True)
            run.keep_log(self.session, folder)
            for service in ("input_method", "window windows"):
                dumped = self.device.shell(f"dumpsys {service}", check=False)
                (folder / f"dumpsys-{service.split()[0]}.txt").write_text(dumped, encoding="utf-8")
        except Exception as error:
            print(f"no evidence: {error!r}", flush=True)

    def expect(self, label, problems):
        for problem in problems:
            self.problems.append(f"{label}: {problem}")
            print(f"BROKEN {label}: {problem}", flush=True)

    def measure(self, label, **values):
        print("M " + json.dumps({"at": label, **values}, ensure_ascii=False), flush=True)
        return values

    def window(self):
        return parse_ime_window(self.device.shell("dumpsys window windows", check=False))

    def state(self):
        return driver.wait_for("test page state", self.session.state)

    def read(self):
        return reading(self.state(), self.window())

    def settled(self, label):
        deadline = time.monotonic() + SETTLE_SECONDS
        seen, same = self.read(), 1
        while same < SETTLE_READS:
            assert time.monotonic() < deadline, f"{label}: the keyboard never came to rest, last {seen}"
            time.sleep(SETTLE_INTERVAL)
            again = self.read()
            same = same + 1 if again == seen else 1
            seen = again
        return self.measure(label, **seen)

    def node(self, name, tree=None):
        found = self.session.find(driver.ID + name, tree=tree)
        return found is not None and bounds_of(found)

    def box(self, name):
        found = self.node(name)
        assert found, f"no {name} on screen; {self.on_screen()}"
        return found

    def on_screen(self):
        seen = self.session.screen()
        return f"in front: {seen['top']}, texts: {seen['texts'][:12]}"

    def texts(self, text):
        return [bounds_of(n) for n in self.session.dump().iter("node")
                if n.get("package") == driver.PACKAGE and n.get("text") == text]

    def tap_box(self, box):
        self.session.tap_xy(((box[0] + box[2]) / 2, (box[1] + box[3]) / 2))
        time.sleep(1.2)

    def press(self, text):
        found = driver.wait_for(f"button {text}", lambda: self.texts(text) or None)
        self.tap_box(max(found, key=lambda b: b[0]))

    def rotate_screen(self, landscape):
        value = 1 if landscape else 0
        self.device.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {value}")
        self.device.shell(f"wm set-user-rotation lock {value}", check=False)
        self.device.shell(f"wm user-rotation lock {value}", check=False)

    def turn(self, landscape, keyboard=True):
        self.rotate_screen(landscape)

        def turned():
            state = self.session.state()
            return state and (state["width"] > state["height"]) == landscape and (state["imeVisible"] or not keyboard)
        driver.wait_for(f"screen turned {'sideways' if landscape else 'upright'} "
                        f"{'with' if keyboard else 'without'} the keyboard", turned, 30)
        if keyboard:
            self.session.wait_ready()
        self.session._nodes = {}

    def keyboard_up(self):
        def probe():
            window = self.window()
            return window.get("visible") and "top" in window and self.session.state() and window
        return driver.wait_for("keyboard window", probe, 120)

    def show(self, page):
        self.session.start_page(page)
        self.keyboard_up()
        self.session.wait_ready()
        time.sleep(2)

    def fresh(self, prefs=None, landscape=False, page="multiline_bar"):
        self.rotate_screen(False)
        self.use(prefs)
        self.show(page)
        if landscape:
            self.turn(True)
            time.sleep(2)
            self.keyboard_up()

    def tap_editor(self):
        state = self.state()
        self.session.tap_xy((state["width"] / 2, state["editorBottom"] - 10 * state["density"]))

    def focus_editor(self):
        if self.state()["editorFocused"]:
            return
        self.tap_editor()
        driver.wait_for("editor focus", lambda: self.state()["editorFocused"])
        time.sleep(1)

    def taps_pass(self):
        state, window = self.state(), self.window()
        points = tap_points(state, window)
        for point in points:
            self.session.tap_xy(point)
            time.sleep(0.8)
        reached = self.state()["taps"] - state["taps"]
        self.measure("taps", points=points, reached=reached, keyboard_top=window.get("top"),
                     touchable_region=window.get("region"))
        if not points:
            self.notes.append("no room above the field, nothing tapped")
        if not window.get("region"):
            self.notes.append("the touchable region could not be read")
        problems = takes_touches_above_itself(window)
        if problems:
            problems = takes_touches_above_itself(window, self.node("preedit_chip"))
        if reached != len(points):
            problems.append(f"{reached} of {len(points)} taps above the keyboard reached the app")
        return problems

    def hide_keyboard(self):
        self.device.shell("input keyevent KEYCODE_BACK")
        time.sleep(HIDE_SECONDS)
        driver.wait_for("keyboard gone from the app", lambda: self.state()["imeBottom"] == 0)

    def other_keyboard_shown(self, package):
        return any(node.get("package") == package for node in self.session.dump().iter("node"))

    def switch_to_other_keyboard(self):
        ours = driver.default_keyboard(self.device)
        listed = self.device.shell("ime list -s" if self.connected else "ime list -a -s").split()
        others = [name for name in listed if not name.startswith(driver.PACKAGE + "/")]
        if not others:
            raise Skip("no other keyboard enabled to switch to")
        other = next((name for name in others if "latin" in name.lower()), others[0])
        if not self.connected:
            self.device.shell(f"ime enable {other}")
        self.device.shell(f"ime set {other}")
        return ours, other

    def switch_back(self, ours, other):
        self.device.shell(f"ime set {ours}")
        if not self.connected:
            self.device.shell(f"ime disable {other}")

    def release_screen(self):
        self.rotate_screen(False)
        self.device.shell("wm set-user-rotation free", check=False)
        self.device.shell("wm user-rotation free", check=False)


def read_setting(device, space, key):
    return device.shell(f"settings get {space} {key}").strip()


def save_device(device):
    return [[space, key, read_setting(device, space, key)] for space, key in CHANGED_SETTINGS]


def restore_command(space, key, value):
    if value in ("", "null"):
        return f"settings delete {space} {key}"
    if key == "default_input_method":
        return f"ime set {shlex.quote(value)}"
    return f"settings put {space} {key} {shlex.quote(value)}"


def restore_device(device, saved):
    failed = []
    for space, key, value in saved:
        command = restore_command(space, key, value)
        try:
            current = read_setting(device, space, key)
            if current != value:
                device.shell(command)
                current = read_setting(device, space, key)
        except Exception as error:
            current = repr(error)
        if current != value and not (value in ("", "null") and current in ("", "null")):
            failed.append((key, value, command))
    return failed
