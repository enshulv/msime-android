"""同样的动作在模拟器上执行：沿用端到端驱动和原始触摸事件。"""
import json
import time

import driver
import judge
import keyboard
import touch

HARDWARE = {"space": "keyevent KEYCODE_SPACE", "delete": "keyevent KEYCODE_DEL",
            "，": "keyevent KEYCODE_COMMA", "。": "keyevent KEYCODE_PERIOD",
            "（": "keycombination KEYCODE_SHIFT_LEFT KEYCODE_9",
            "）": "keycombination KEYCODE_SHIFT_LEFT KEYCODE_0"}


class DeviceKeyboard:
    def __init__(self, device, shots, prefs, field="chat", record=False, layout="qwerty"):
        self.device = device
        self.session = driver.Session(device, shots, prefs)
        self.session.reset()
        self.field = field
        self.session.open(field)
        self.touch = touch.Touch(device)
        self.rects = keyboard.key_rects(layout, self.session.bounds("keyboard_view"), self.session.density())
        self.latencies, self.heights = [], []
        self.recording, self.record = None, record

    clock = staticmethod(time.monotonic)
    sleep = staticmethod(time.sleep)

    def _state(self):
        state = driver.wait_for("test page state", self.session.state)
        self.heights += state.get("imeHeights", [])
        return state

    def text(self):
        return self._state()["text"]

    def sent(self):
        return self._state().get("sent", [])

    def _center(self, key):
        return keyboard.center(self.rects[key])

    def _command(self, command):
        self.device.run_as("cat > files/e2e_command.tmp && mv files/e2e_command.tmp files/e2e_command.json",
                           data=json.dumps(command).encode(), package=driver.HOST)
        driver.wait_for("command done", lambda: (self.session.state() or {}).get("command") == command["id"], 30)

    def clear(self):
        self._command({"id": time.monotonic_ns(), "clear": True})

    def act(self, actions):
        """点按与滑动拼成一段脚本发到设备，节奏由设备掌握。"""
        rolled = False
        marked = False
        for number, action in enumerate(actions):
            if rolled:
                rolled = False
                continue
            if "emoji" in action:
                self._send(marked)
                marked = False
                self.sleep(action["pause"] / 1000)
                self.emoji(action["emoji"])
                continue
            if action.get("hw"):
                self.sleep(action["pause"] / 1000)
                key = action["tap"]
                self.device.shell("input " + HARDWARE.get(key, f"keyevent KEYCODE_{key.upper()}"))
                continue
            self.touch.wait(action["pause"])
            self.touch.mark()
            marked = True
            if "swipe" in action:
                self._swipe(action["swipe"], -1 if action.get("up") else 1)
            elif action.get("roll"):
                rolled = True
                self.touch.roll(self._center(action["tap"]), self._center(actions[number + 1]["tap"]))
            else:
                self.touch.tap(self._center(action["tap"]))
                if action["tap"] == "lang":
                    self.touch.wait(200)
        self._send(marked)

    def _send(self, marked):
        if not marked:
            return
        marks = self.touch.send()
        changes = self._state().get("changes", [])
        for mark in marks:
            after = [at for at in changes if at >= mark]
            if after:
                self.latencies.append(min(after) - mark)

    def _swipe(self, key, direction):
        x, y = self._center(key)
        self.touch.down(0, (x, y))
        self.touch.wait(20)
        self.touch.move(0, (x, y + direction * 40 * self.session.density()))
        self.touch.wait(20)
        self.touch.up(0)

    def emoji(self, emoji):
        self.session.toolbar("emoji")
        self.session.tap_text(emoji)
        self.session.tap_text("ABC")
        self.session.wait_view("panel_container", present=False)

    def view(self):
        out = self.device.shell(f"dumpsys activity service {self.session.ime}", check=False)
        return judge.parse_dump(out)

    def next_page(self):
        self.session.candidate_button("next")

    def pick(self, index):
        self.session.page = 0
        self.session.candidate(index)

    def send(self):
        self.session.tap_text("发送")

    def interrupt(self, kind):
        shell = self.device.shell
        if kind == "switch_app":
            shell("am start -a android.settings.SETTINGS")
            time.sleep(1.5)
            shell("input keyevent KEYCODE_BACK")
        elif kind == "rotate":
            self.session.rotate(True)
            self.session.rotate(False)
        elif kind == "lock":
            shell("input keyevent KEYCODE_SLEEP")
            time.sleep(1.5)
            shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
        elif kind == "notification":
            shell("cmd notification post -t 快递 e2e 包裹已到驿站")
        elif kind == "call":
            self.device.adb("emu", "gsm", "call", "10086", check=False)
            time.sleep(2)
            self.device.adb("emu", "gsm", "cancel", "10086", check=False)
        elif kind == "app_clear":
            self.clear()
        elif kind == "kill":
            self.session.kill_ime()
            shell(f"am start -f 0x00020000 -n {driver.PAGE}")
        else:
            raise ValueError(f"unknown interruption {kind}")
        time.sleep(1)
        if not (self.session.state() or {}).get("imeVisible"):
            state = self._state()
            self.session.tap_xy((state["width"] // 2, int(70 * state["density"])))
        self.session.wait_ready()

    def crashed(self):
        return self.session.crashes()

    def shot(self, name):
        return str(self.session.shot(name))

    def memory(self):
        for line in self.device.shell(f"dumpsys meminfo {driver.PACKAGE}").splitlines():
            if "TOTAL PSS" in line:
                return int(line.split()[2])
        return None

    def film(self, number):
        """screenrecord 三分钟即停，所以分段录、按号存。"""
        if not self.record:
            return None
        self.stop_film()
        path = f"/sdcard/persona-{number:03}.mp4"
        self.device.shell(f"screenrecord --time-limit 180 {path} >/dev/null 2>&1 &")
        self.recording = path
        return path.rsplit("/", 1)[1]

    def stop_film(self):
        if self.recording:
            self.device.shell("pkill -INT screenrecord", check=False)
            time.sleep(1)
            self.device.adb("pull", self.recording, str(self.session.shot_dir), check=False)
            self.device.shell(f"rm -f {self.recording}", check=False)
            self.recording = None
