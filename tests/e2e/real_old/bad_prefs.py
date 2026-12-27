"""旧版配置坏了时，升级后第一次打开应用、第一次弹出键盘要多久，数据和提示怎样。

用本仓的 release 包（与正式版同编号、不可调试），旧文件用 root 直接放进私有目录。一台只跑一种旧配置。
"""
import argparse
import hashlib
import json
import os
import re
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from probe import NAMESPACE, NEW_APP, NewSession, Probe, driver  # noqa: E402

LIMIT = 20          # 超过这么多秒算红
GIVE_UP = 150       # 再等下去也只记“没起来”
GBOARD = "com.google.android.inputmethod.latin"
HOME = f"{NEW_APP}/{NAMESPACE}.home.HomeActivity"
PREFERENCES = "files/bootstrap/state/preferences.json"
VALID = json.dumps({"format_version": 1, "preferences": {"theme": "dark", "clipboard_history": True,
                                                        "chinese_punctuation": False}}).encode()


def contents(case):
    if case == "none":
        return None
    if case == "normal":
        return VALID
    if case == "noversion":
        return b'{"ai_assistant":{"enabled":true}}'
    if case == "empty":
        return b""
    if case == "truncated":
        return VALID[:len(VALID) // 2]
    big = json.loads(VALID)
    big["preferences"]["padding"] = {f"k{n:06d}": "v" * 40 for n in range(100_000)}
    return json.dumps(big).encode()


class BadPrefs(Probe):
    def __init__(self, args):
        super().__init__(args)
        self.case = args.case
        self.data = contents(args.case)
        self.failed = []

    def check(self, name, passed, detail):
        print(f"CHECK {self.case} {name}: {'ok' if passed else 'FAIL'} {detail}", flush=True)
        if not passed:
            self.failed.append(name)

    def plant(self):
        """应用清空数据、没有进程时放好旧文件。"""
        self.sh(f"ime set {self.gboard}; am force-stop {NEW_APP}; pm clear {NEW_APP}; input keyevent KEYCODE_HOME")
        if self.data is not None:
            local = self.private / "preferences.json"
            local.write_bytes(self.data)
            self.adb("push", str(local), "/data/local/tmp/preferences.json", check=True)
            home = f"/data/data/{NEW_APP}"
            uid = self.sh(f"stat -c %u {home}", check=True)
            self.sh(f"mkdir -p {home}/files/bootstrap/state && cp /data/local/tmp/preferences.json {home}/{PREFERENCES}"
                    f" && chown -R {uid}:{uid} {home}/files && restorecon -R {home}/files", check=True)
        time.sleep(3)
        self.sh("logcat -b all -c")
        print(f"planted {self.case}: {None if self.data is None else len(self.data)} bytes, "
              f"pid before={self.sh(f'pidof {NEW_APP}')!r}", flush=True)

    def grab_stack(self, path):
        pid = self.sh(f"pidof {NEW_APP}").split()
        stack = self.sh(f"debuggerd -j {pid[0]}") if pid else "no process"
        (self.out / f"{path}-stack.txt").write_text(stack, encoding="utf-8")

    def wait_usable(self, path, started, ready):
        stacked = False
        while True:
            done = ready()
            elapsed = round(time.monotonic() - started, 1)
            if done:
                return elapsed
            if elapsed >= LIMIT and not stacked:
                self.shot(f"{path}-slow")
                self.grab_stack(path)
                stacked = True
            if elapsed >= GIVE_UP:
                return None
            time.sleep(0.5)

    def keep_evidence(self, path):
        for name, command in (("logcat", "logcat -d -b main,system,crash,events"),
                              ("anr", "cat /data/anr/* 2>/dev/null | head -c 400000")):
            (self.out / f"{path}-{name}.txt").write_text(self.sh(command), encoding="utf-8")
        log = (self.out / f"{path}-logcat.txt").read_text(encoding="utf-8")
        bad = [line for line in log.splitlines()
               if NEW_APP in line and re.search(r"ANR in|am_anr|am_crash|FATAL EXCEPTION", line)]
        self.check(f"{path}-no-crash-or-anr", not bad, bad[:3])
        for line in re.findall(rf"Displayed {re.escape(NEW_APP)}/\S+.*", log)[:3]:
            print(f"NOTE {line}", flush=True)

    def texts(self):
        return [label for label, _ in self.labels()]

    def open_app(self):
        self.plant()
        started = time.monotonic()
        self.sh(f"am start -f 0x10008000 -n {HOME}")
        seconds = self.wait_usable("app", started, lambda: any("启用输入法" in text for text in self.texts()))
        self.check("app-usable", seconds is not None and seconds <= LIMIT, f"{seconds}s")
        time.sleep(10)
        self.shot("app-home")
        self.dump("app-home")
        home = self.texts()
        self.after_data("app")
        if self.data is not None and self.case not in ("normal", "large"):
            self.check("home-tells-user", any("从旧版升级过来" in text for text in home), home[:8])
            self.sh(f"am start -W -f 0x10008000 -n {NEW_APP}/{NAMESPACE}.ime.ReleasedDataActivity")
            time.sleep(5)
            self.shot("app-upgrade-page")
            self.dump("app-upgrade-page")
            print(f"NOTE upgrade page: {json.dumps(self.texts(), ensure_ascii=False)}", flush=True)
        self.keep_evidence("app")

    def after_data(self, path):
        if self.data is None:
            return
        kept = self.sh(f"sha256sum /data/data/{NEW_APP}/{PREFERENCES}").split()[:1]
        self.check(f"{path}-old-file-unchanged", kept == [hashlib.sha256(self.data).hexdigest()], kept)
        records = self.read("shared_prefs/msime_upgrade.xml")
        settings = self.read("shared_prefs/msime_settings.xml")
        (self.out / f"{path}-msime_upgrade.xml").write_text(records, encoding="utf-8")
        (self.out / f"{path}-msime_settings.xml").write_text(settings, encoding="utf-8")
        if self.case in ("normal", "large"):
            self.check(f"{path}-settings-carried", 'name="appearance.theme_mode">dark<' in settings, settings[:300])
        else:
            self.check(f"{path}-failure-recorded", "failed_SETTINGS" in records, records[:600])

    def first_keyboard(self):
        self.plant()
        self.sh("am start -W -a android.settings.APP_SEARCH_SETTINGS")
        time.sleep(5)

        def field():
            return next((n for n in self.tree().iter("node") if n.get("class") == "android.widget.EditText"), None)
        found = driver.wait_for("a text field in system settings", field, 60)
        session = NewSession(self, NEW_APP)

        def keyboard():
            session._nodes = {}
            toolbar = session.find(driver.ID + "toolbar")
            return toolbar is not None and len(toolbar) > 0
        started = time.monotonic()
        self.sh(f"ime enable {session.ime}; ime set {session.ime}")
        tapped = []

        def ready():
            if keyboard():
                return True
            if time.monotonic() - started > 8 and not tapped:
                tapped.append(True)
                self.tap_bounds(driver._bounds(found))
                print("NOTE tapped the field to bring the keyboard up", flush=True)
            return False
        seconds = self.wait_usable("keyboard", started, ready)
        self.check("keyboard-usable", seconds is not None and seconds <= LIMIT, f"{seconds}s")
        typed = ""
        if seconds is not None:
            try:
                session._nodes = {}
                rects = driver.keyboard.key_rects("qwerty", session.bounds("keyboard_view"), 2.625)
                for key in "nihao":
                    session.tap_xy(driver.keyboard.center(rects[key]))
                    time.sleep(0.5)
                time.sleep(2)
                session._nodes = {}
                session.tap_xy(driver.keyboard.candidate_point(session.bounds("candidate_view"), 2.625, 0, 0))
                time.sleep(2)
                typed = field().get("text") or ""
            except Exception as error:
                print(f"typing: {error!r}", flush=True)
            print(f"NOTE typed after {round(time.monotonic() - started, 1)}s", flush=True)
        self.shot("keyboard-typed")
        self.dump("keyboard-typed")
        # 空的搜索框读到的是提示语，也是汉字，所以要认准打的那个词
        self.check("keyboard-types-chinese", "你好" in typed, repr(typed))
        self.after_data("keyboard")
        self.keep_evidence("keyboard")

    def run(self):
        if not self.device.become_root():
            raise RuntimeError("adb root not available")
        driver.use_chinese(self.device)
        self.device.become_root()
        self.sh("svc power stayon true; settings put global window_animation_scale 0; "
                "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; "
                "settings put secure show_ime_with_hard_keyboard 1")
        driver.settle(self.device)
        self.sh("logcat -G 16M")
        source = self.sign(Path(self.args.apk).resolve(), "new.apk")
        self.adb("install", "--no-incremental", "-r", str(source), check=True)
        self.gboard = driver.wait_for("gboard listed",
                                      lambda: driver.keyboard_of(" ".join(self.listed()), GBOARD), 120)
        for name, part in (("app", self.open_app), ("keyboard", self.first_keyboard)):
            try:
                part()
            except Exception as error:
                self.check(f"{name}-ran", False, repr(error)[:800])
                self.shot(f"{name}-failed")
                self.keep_evidence(name)
        print(f"SUMMARY {self.case} failed: {self.failed}", flush=True)
        return 1 if self.failed else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--case", required=True,
                        choices=("none", "normal", "noversion", "empty", "truncated", "large"))
    parser.add_argument("--apk", required=True, help="本仓的 release 包（未签名）")
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    args.label = args.case
    driver.require_owned(args.serial, os.environ)
    return BadPrefs(args).run()


if __name__ == "__main__":
    sys.exit(main())
