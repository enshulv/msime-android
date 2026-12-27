"""两件实机检查共用的动作。只在 emulator.sh 起的模拟器上跑。"""
import json
import os
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import driver  # noqa: E402

ADB = os.environ["ANDROID_HOME"] + "/platform-tools/adb"
ME = driver.PACKAGE
OTHER = "app.msime.other.dev"
E2E = "app.msime.android.e2e."


def tap_point(node, screen):
    """节点中心。落在屏幕外说明界面树的坐标不对，当场报错，不点。"""
    x0, y0, x1, y1 = driver._bounds(node)
    x, y = (x0 + x1) // 2, (y0 + y1) // 2
    if x1 <= x0 or y1 <= y0 or not (0 <= x < screen[0] and 0 <= y < screen[1]):
        raise driver.Failure(f"tap {node.get('text') or node.get('content-desc')}", f"a point inside {screen}",
                             node.get("bounds"))
    return x, y


def find_switch(tree, title, package=ME):
    """同一行的开关带着行标题作 content-desc。整个露在外面才算。"""
    for node in tree.iter("node"):
        if (node.get("package") == package and node.get("content-desc") == title
                and node.get("class") in ("android.widget.Switch", "android.widget.CompoundButton")
                and node.get("bounds") == node.get("full", node.get("bounds"))):
            return node
    return None


class Run:
    def __init__(self, out, prefs):
        self.serial = os.environ.get("ANDROID_SERIAL", "")
        driver.require_owned(self.serial, os.environ)
        self.out = Path(out)
        self.out.mkdir(parents=True, exist_ok=True)
        self.d = driver.Device(ADB, self.serial)
        self.d.become_root()
        driver.use_chinese(self.d)
        driver.settle(self.d)
        self.api = int(self.d.shell("getprop ro.build.version.sdk").strip())
        self.session = driver.Session(self.d, self.out, prefs)
        # 只看得到本应用的窗口；别的应用的控件用 uiautomator 找
        self.system_dump = self.session.dump
        self.session.dump = self.view_dump
        self.session._tap_node = self.tap_node
        self.bad = []

    def log(self, **record):
        record.setdefault("at", round(time.time(), 1))
        if record.get("ok") is False:
            self.bad.append(record.get("step") or f"{record.get('scene')}/{record.get('label')}")
        line = json.dumps(record, ensure_ascii=False)
        print(line, flush=True)
        with open(self.out / "records.jsonl", "a", encoding="utf-8") as f:
            f.write(line + "\n")

    def save(self, name, text):
        (self.out / name).write_text(text, encoding="utf-8", errors="replace")

    def shot(self, name):
        (self.out / f"{name}.png").write_bytes(self.d.adb("exec-out", "screencap", "-p", check=False))

    def view_dump(self):
        self.d.run_as("rm -f files/e2e_tree.xml", check=False)
        self.d.shell(f"am broadcast -n {ME}/{E2E}ViewDumpReceiver", check=False)
        raw = self.d.run_as("cat files/e2e_tree.xml 2>/dev/null", check=False)
        try:
            return ET.fromstring(raw)
        except ET.ParseError:
            return ET.Element("hierarchy")

    def tree(self):
        return self.session.dump()

    def nodes(self, text=None, package=ME, tree=None):
        tree = self.tree() if tree is None else tree
        found = []
        for node in tree.iter("node"):
            if package and node.get("package") != package:
                continue
            if text is not None and text not in (node.get("text"), node.get("content-desc")):
                continue
            found.append(node)
        return found

    def texts(self, tree=None):
        return [n.get("text") or n.get("content-desc") for n in self.nodes(tree=tree)
                if n.get("text") or n.get("content-desc")]

    def screen(self):
        width, height = map(int, self.d.shell("wm size").split()[-1].split("x"))
        return (height, width) if self.landscape() else (width, height)

    def tap_node(self, node):
        x, y = tap_point(node, self.screen())
        self.d.shell(f"input tap {x} {y}")

    def tap(self, text, timeout=30, package=ME):
        node = driver.wait_for(f"node {text}", lambda: next(iter(self.nodes(text, package)), None), timeout)
        self.tap_node(node)

    def shown(self):
        return "mInputShown=true" in self.d.shell("dumpsys input_method | grep mInputShown", check=False)

    def top(self):
        return self.d.shell("dumpsys activity activities | grep -E 'ResumedActivity'", check=False).strip()

    def installed_resource(self, resource):
        path = f"no_backup/resources/{resource}/current"
        return self.d.run_as(f"cat {path} 2>/dev/null", check=False).strip()

    def failure(self, what, error):
        self.log(step=what, ok=False, error=repr(error), trace=traceback.format_exc()[-1500:])
        self.shot(f"failed-{what}")
        try:
            tree = self.tree()
            self.save(f"failed-{what}.xml", ET.tostring(tree, encoding="unicode"))
        except (RuntimeError, subprocess.SubprocessError) as again:
            self.log(step=what, note=f"no tree: {again!r}")
        self.save(f"failed-{what}.logcat", self.d.shell("logcat -d -t 3000", check=False))

    def step(self, name, action):
        """跑一个场景，末尾打一行 ok 或 BAD 开头的判定。"""
        before = len(self.bad)
        completed = True
        try:
            action()
        except Exception as error:  # 一步失败留下现场，后面的步照跑
            completed = False
            self.failure(name, error)
        failed = self.bad[before:]
        print(f"BAD {name}: {', '.join(sorted(set(failed)))}" if failed else f"ok {name}", flush=True)
        return completed

    def finish(self):
        if self.bad:
            raise SystemExit(f"BAD total: {len(self.bad)} failed records")
        print("ok total", flush=True)

    def download(self, title, resource, timeout=1500):
        """在词典与模型页上点某一张卡片的下载，等文件装好。页面已经打开。"""
        def button():
            tree = self.tree()
            header = next(iter(self.nodes(title, tree=tree)), None)
            if header is not None:
                top = driver._bounds(header)[3]
                below = [n for n in self.nodes("下载", tree=tree) if driver._bounds(n)[1] >= top]
                if below:
                    return min(below, key=lambda n: driver._bounds(n)[1])
            self.d.shell("input swipe 500 1400 500 900 600" if self.landscape() is False
                         else "input swipe 900 800 900 400 600")
            time.sleep(1)
            return None
        self.tap_node(driver.wait_for(f"download button of {title}", button, 120))
        time.sleep(2)
        self.shot(f"download-confirm-{resource}")
        self.log(step="download-dialog", texts=self.texts()[:20])
        self.tap("确定")
        started = time.monotonic()

        def closed():
            texts = self.texts()
            return "确定" not in texts or any("按流量计费" in t for t in texts) or None
        driver.wait_for("confirm dialog closed", closed, 10)
        time.sleep(2)
        self.shot(f"downloading-{resource}")
        seen, moved = None, time.monotonic()
        while not self.installed_resource(resource):
            texts = self.texts()
            if any("按流量计费" in t for t in texts):
                self.log(step="metered-dialog")
                self.tap("确定")
            progress = [t for t in texts if t.startswith(("正在接收", "正在解包"))]
            if progress and progress != seen:
                if seen is None:
                    self.log(step="download-progress", resource=resource, shows=progress)
                seen, moved = progress, time.monotonic()
            if time.monotonic() - moved > 30 and not self.installed_resource(resource):
                raise driver.Failure(f"download of {resource}", "progress within 30s", f"{seen} {texts[:12]}")
            if time.monotonic() - started > timeout:
                raise driver.Failure(f"download of {resource}", f"installed within {timeout}s", str(seen))
            time.sleep(2)
        self.log(step="downloaded", resource=resource, seconds=round(time.monotonic() - started),
                 record=self.installed_resource(resource))
        self.shot(f"installed-{resource}")

    def landscape(self):
        return self.d.shell("settings get system user_rotation", check=False).strip() == "1"
