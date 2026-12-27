"""旧版覆盖升级后第一次弹键盘的循环。只在 emulator.sh 起的模拟器上跑。

每轮：装旧版发布包 → 放回灌好数据的私有目录 → 旧键盘弹一次 → 覆盖装本仓的包 → 像用户那样点输入框 →
记键盘多久出来、搬迁做到哪一步、第一个字打不打得出 → 等搬迁结束 → 再开一次作对照。
打断方式：wait 装完等 5 秒再点；during 装完立刻点；kill 点完后把应用进程杀掉；
switchback 装完先切到桌面再回来才点。系统在应用刚被换掉时可能接不回键盘服务，switchback 用来把这一层和
应用自己的快慢分开。
"""
import argparse
import itertools
import json
import os
import random
import re
import sqlite3
import subprocess
import sys
import tempfile
import time
import traceback
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import driver  # noqa: E402

APP = "app.msime.android"
PAGE_PACKAGE = driver.PACKAGE
PAGE = driver.PAGE
STATE = "files/bootstrap/state"
HOME = f"/data/data/{APP}"
CJK = re.compile(r"^[\u3400-\u9fff]+$")
NOT_CANDIDATES = {"展开", "编辑拼写", "收起"}
SLOW = 10
SYLLABLES = [("an", "安"), ("bo", "波"), ("cai", "才"), ("chen", "晨"), ("da", "达"), ("fei", "飞"), ("gao", "高"),
             ("han", "涵"), ("hui", "辉"), ("jia", "佳"), ("jun", "军"), ("kai", "凯"), ("lan", "兰"), ("lei", "磊"),
             ("lin", "林"), ("mei", "梅"), ("ming", "明"), ("na", "娜"), ("ning", "宁"), ("peng", "鹏"), ("qi", "琪"),
             ("qiang", "强"), ("rui", "瑞"), ("shan", "珊"), ("tao", "涛"), ("ting", "婷"), ("wei", "伟"),
             ("wen", "文"), ("xiang", "翔"), ("xin", "欣"), ("yan", "燕"), ("yang", "阳"), ("yi", "怡"),
             ("yu", "宇"), ("zhen", "振"), ("zhi", "志"), ("zhong", "忠"), ("zi", "梓")]
# 排在最前和最后的两个自造词，搬迁只做一半时看得出来
SENTINELS = (("an'bo'gao", "安波高"), ("zi'zhong'zhi", "梓忠志"))


class Failed(RuntimeError):
    pass


class Loop:
    def __init__(self, args):
        self.args = args
        self.out = Path(args.out).resolve()
        self.out.mkdir(parents=True, exist_ok=True)
        self.private = Path(tempfile.mkdtemp())
        self.d = driver.Device(args.adb, args.serial)
        self.records = []
        self.nonce = ""

    # 设备

    def adb(self, *args, **kw):
        return self.d.adb(*args, timeout=kw.pop("timeout", 600), **kw).decode(errors="replace")

    def sh(self, command, check=False):
        return self.adb("shell", command, check=check).strip()

    def shot(self, name):
        (self.out / f"{name}.png").write_bytes(self.d.adb("exec-out", "screencap", "-p", check=False))

    def tree(self):
        out = self.sh("uiautomator dump --windows /sdcard/e2e.xml >/dev/null 2>&1; cat /sdcard/e2e.xml; "
                      "rm /sdcard/e2e.xml")
        try:
            return ET.fromstring(out[out.index("<?xml"):])
        except (ValueError, ET.ParseError):
            return ET.Element("displays")

    def nodes(self, tree=None, package=APP):
        return [n for n in (self.tree() if tree is None else tree).iter("node") if n.get("package") == package]

    def labels(self):
        return [(n.get("text") or n.get("content-desc"), driver._bounds(n)) for n in self.nodes()
                if n.get("text") or n.get("content-desc")]

    def tap(self, box):
        x0, y0, x1, y1 = box
        self.sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}")

    def log(self, **record):
        line = json.dumps(record, ensure_ascii=False)
        print(line, flush=True)
        with open(self.out / "cycles.jsonl", "a", encoding="utf-8") as f:
            f.write(line + "\n")
        self.records.append(record)

    # 包

    def sign(self, source, name):
        tools = sorted((Path(os.environ["ANDROID_HOME"]) / "build-tools").iterdir(),
                       key=lambda p: [int(n) for n in re.findall(r"\d+", p.name)])[-1]
        keystore = self.private / "debug.keystore"
        if not keystore.exists():
            subprocess.run(["keytool", "-genkeypair", "-keystore", str(keystore), "-alias", "k", "-storepass",
                            "android", "-keypass", "android", "-keyalg", "RSA", "-keysize", "2048", "-validity", "30",
                            "-dname", "CN=Test"], check=True)
        signed = self.private / name
        subprocess.run([str(tools / "apksigner"), "sign", "--ks", str(keystore), "--ks-pass", "pass:android",
                        "--v4-signing-enabled", "false", "--out", str(signed), str(Path(source).resolve())],
                       check=True)
        return str(signed)

    def install(self, path, *flags):
        out = self.adb("install", "--no-incremental", *flags, path, check=False)
        if "Success" not in out:
            raise Failed(f"install failed: {out.strip()[-300:]}")

    def ime_of(self, package=APP):
        return driver.wait_for(f"keyboard of {package} listed",
                               lambda: driver.keyboard_of(self.sh("ime list -a -s"), package), 60)

    def select(self):
        ime = self.ime_of()
        self.sh(f"ime enable {ime}; ime set {ime}")
        return ime

    # 测试页

    def open_page(self, manual=False):
        self.sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
        self.nonce = uuid.uuid4().hex[:12]
        extra = " --ez manual true" if manual else ""
        self.sh(f"am start -W -f 0x10008000 -n {PAGE} --es field text --es nonce {self.nonce}{extra}")

    def state(self):
        raw = self.sh(f"cat /data/data/{PAGE_PACKAGE}/files/e2e_state.json 2>/dev/null")
        try:
            state = json.loads(raw)
        except ValueError:
            return None
        return state if state.get("nonce") == self.nonce else None

    def field_box(self):
        def find():
            found = [n for n in self.tree().iter("node") if n.get("package") == PAGE_PACKAGE
                     and "EditText" in (n.get("class") or "")]
            return driver._bounds(found[0]) if found else None
        return driver.wait_for("input field of the test page", find, 60)

    # 旧版：造一次数据，存成一份私有目录

    def old_keys(self, wanted):
        def find():
            table = {}
            for label, box in self.labels():
                table.setdefault(label.lower(), box)
            return table if all(k in table for k in wanted) else None
        return driver.wait_for(f"keys {wanted} on the old keyboard", find, 120)

    def make_journal(self):
        """日志库要到第一次对候选调频时旧版才建：打 shi 点第二个候选。"""
        journal = f"{HOME}/{STATE}/user/msime_user.db"
        for _ in range(3):
            self.open_page()
            table = self.old_keys(["s", "h", "i", "q", "p"])
            for key in "shi":
                self.tap(table[key])
            top = min(table["q"][1], table["p"][1])

            def second():
                found = [(b[1], b[0], label, b) for label, b in self.labels()
                         if b[3] <= top and CJK.match(label) and label not in NOT_CANDIDATES]
                lowest = max((c[0] for c in found), default=0)
                line = [c for c in sorted(found, key=lambda c: c[1]) if abs(c[0] - lowest) < 40]
                return line[1][3] if len(line) > 1 else None
            self.tap(driver.wait_for("two candidates for shi", second, 60))
            time.sleep(8)
            if self.sh(f"ls {journal} 2>/dev/null"):
                return
        raise Failed("the old app did not create msime_user.db")

    def put(self, path, data):
        local = self.private / "put.bin"
        local.write_bytes(data)
        self.adb("push", str(local), "/data/local/tmp/put.bin", check=True)
        uid = self.sh(f"stat -c %u {HOME}", check=True)
        self.sh(f"cp /data/local/tmp/put.bin {HOME}/{path} && chown {uid}:{uid} {HOME}/{path} && "
                f"restorecon {HOME}/{path} && rm /data/local/tmp/put.bin", check=True)

    def fill(self, size):
        words = {"small": 6, "large": self.args.large}[size]
        phrases = {"small": 5, "large": 500}[size]
        clips = {"small": 2, "large": 50}[size]
        self.sh(f"am force-stop {APP}")
        time.sleep(2)
        local = Path(tempfile.mkdtemp()) / "msime_user.db"
        for suffix in ("", "-wal"):
            self.d.adb("pull", f"{HOME}/{STATE}/user/msime_user.db{suffix}", str(local) + suffix, check=False)
        now = int(time.time())
        rows = [("pinyin", key, value, "upsert", 10000, "", 1, now) for key, value in SENTINELS]
        taken = {key for key, _ in SENTINELS}
        for combo in itertools.product(SYLLABLES, repeat=4 if words > 40000 else 3):
            if len(rows) >= words:
                break
            key = "'".join(s for s, _ in combo)
            if key not in taken:
                rows.append(("pinyin", key, "".join(c for _, c in combo), "upsert", 10000, "", 1, now))
        database = sqlite3.connect(local)
        with database:
            database.executemany("insert or replace into user_dictionary_operations(dictionary, key, value, operation, "
                                 "weight, display, user_inserted, updated_at) values (?,?,?,?,?,?,?,?)", rows)
        total = database.execute("select count(*) from user_dictionary_operations").fetchone()[0]
        database.execute("pragma wal_checkpoint(truncate)")
        database.close()
        self.sh(f"rm -f {HOME}/{STATE}/user/msime_user.db-wal {HOME}/{STATE}/user/msime_user.db-shm", check=True)
        self.put(f"{STATE}/user/msime_user.db", local.read_bytes())
        common = {"phrases": [{"id": str(uuid.uuid4()), "text": f"升级短语{n}号", "pack": None} for n in range(phrases)]}
        self.put(f"{STATE}/CommonPhrases.json", json.dumps(common, ensure_ascii=False).encode())
        history = [{"text": f"clip{n}", "timestampMs": (now - n) * 1000, "pinned": False} for n in range(clips)]
        self.sh(f"mkdir -p {HOME}/files/MSIME", check=True)
        uid = self.sh(f"stat -c %u {HOME}", check=True)
        self.sh(f"chown {uid}:{uid} {HOME}/files/MSIME", check=True)
        self.put("files/MSIME/clipboard_history.json", json.dumps(history).encode())
        return {"journal_rows": total, "phrases": phrases, "clips": clips, "journal_bytes": local.stat().st_size}

    def seed(self, size):
        started = time.monotonic()
        self.sh(f"pm uninstall {APP}")
        self.install(self.old)
        self.select()
        self.sh(f"am start -W -f 0x10008000 -n {APP}/{APP}.home.HomeActivity")
        time.sleep(3)
        for label in ("跳过", "知道了", "跳过", "知道了"):
            found = [box for text, box in self.labels() if text == label]
            if found:
                self.tap(found[0])
                time.sleep(2)
        self.make_journal()
        facts = self.fill(size)
        # 旧版自己读一遍，确认灌进去的数据它认
        self.select()
        self.open_page()
        driver.wait_for("old keyboard with the filled data", lambda: (self.state() or {}).get("imeVisible"), 120)
        self.sh("input keyevent KEYCODE_HOME")
        self.sh(f"am force-stop {APP}")
        self.sh(f"cd {HOME} && tar --exclude=./cache --exclude=./code_cache -cf /data/local/tmp/seed-{size}.tar .",
                check=True)
        facts.update(tar=self.sh(f"ls -l /data/local/tmp/seed-{size}.tar | awk '{{print $5}}'"),
                     seconds=round(time.monotonic() - started))
        self.log(kind="seed", size=size, **facts)

    def restore(self, size):
        self.sh(f"pm uninstall {APP}")
        self.install(self.old)
        uid = self.sh(f"stat -c %u {HOME}", check=True)
        self.sh(f"cd {HOME} && tar -xf /data/local/tmp/seed-{size}.tar && chown -R {uid}:{uid} . && "
                f"restorecon -R {HOME}", check=True)
        self.select()
        self.open_page()
        driver.wait_for("old keyboard before the update", lambda: (self.state() or {}).get("imeVisible"), 120)
        self.sh("input keyevent KEYCODE_HOME")

    # 设备上的取样器：时间用设备自己的钟

    def start_sampler(self):
        script = f"""rm -f /data/local/tmp/samples.txt
end=$(($(date +%s)+400))
while [ $(date +%s) -lt $end ]; do
  p=$(pidof {APP}); p=${{p%% *}}
  th=0; [ -n "$p" ] && th=$(ps -T -p $p -o CMD 2>/dev/null | grep -c msime-upgrade)
  vis=$(dumpsys window InputMethod | grep -c 'isOnScreen=true')
  shown=$(dumpsys input_method | grep -c 'mInputShown=true')
  marked=$(grep -o 'name="done_[A-Z_]*' {HOME}/shared_prefs/msime_upgrade.xml 2>/dev/null | wc -l)
  failed=$(grep -o 'name="failed_[A-Z_]*' {HOME}/shared_prefs/msime_upgrade.xml 2>/dev/null | wc -l)
  echo "$(date +%s.%N) ${{p:-0}} $th $vis $shown $marked $failed" >> /data/local/tmp/samples.txt
  sleep 0.2
done
"""
        self.adb("shell", "cat > /data/local/tmp/sampler.sh", data=script.encode())
        self.sh("nohup sh /data/local/tmp/sampler.sh >/dev/null 2>&1 &")

    def stop_sampler(self):
        self.sh("pkill -f /data/local/tmp/sampler.sh")

    def samples(self):
        """每条是 (时刻, 进程号, 搬迁线程数, 窗口可见, 系统说已显示, 完成标记数, 失败标记数)。"""
        found = []
        for line in self.sh("cat /data/local/tmp/samples.txt 2>/dev/null").splitlines():
            parts = line.split()
            if len(parts) == 7:
                found.append((float(parts[0]),) + tuple(int(float(p)) for p in parts[1:]))
        return found

    def clock(self):
        return float(self.sh("date +%s.%N"))

    def markers(self):
        raw = self.sh(f"cat {HOME}/shared_prefs/msime_upgrade.xml 2>/dev/null")
        return {"done": sorted(re.findall(r'name="done_([A-Z_]+)', raw)),
                "failed": re.findall(r'name="failed_([A-Z_]+)"[^>]*>([^<]*)', raw)}

    def server_has_method(self):
        """系统手上有没有键盘服务的接口；读不到时是 None。"""
        text = self.sh("dumpsys input_method")
        found = re.search(r"mBindingController:[\s\S]{0,3000}?\bmCurMethod=(\S+)", text)
        return None if found is None else found.group(1) != "null"

    def thread_running(self):
        pid = self.sh(f"pidof {APP}").split()
        return bool(pid) and "msime-upgrade" in self.sh(f"ps -T -p {pid[0]} -o CMD")

    # 点输入框、量键盘

    def tap_field(self, box):
        x, y = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2
        return float(self.sh(f"date +%s.%N; input tap {x} {y}").split()[0])

    def visible_since(self, tapped):
        for at, _, _, visible, shown, _, _ in self.samples():
            if at >= tapped and visible and shown:
                return round(at - tapped, 1)
        return None

    def ready(self):
        ids = {n.get("resource-id"): n for n in self.nodes()}
        toolbar = ids.get(f"{APP}:id/toolbar")
        return toolbar is not None and len(toolbar) > 0 and f"{APP}:id/keyboard_view" in ids

    def measure(self, tapped, timeout):
        """返回键盘露面与可用各用了几秒；没等到的是 None。"""
        visible = ready = None
        while ready is None and self.clock() - tapped < timeout:
            visible = visible or self.visible_since(tapped)
            if visible is not None and self.ready():
                ready = round(self.clock() - tapped, 1)
            else:
                time.sleep(0.3)
        return visible or self.visible_since(tapped), ready

    def type_first(self, keys):
        """打一个词，点首选，读回上屏的字。"""
        driver.PACKAGE, driver.ID = APP, APP + ":id/"
        try:
            session = driver.Session(self.d, self.out, {})
            session.state = self.state
            before = (self.state() or {}).get("text") or ""
            started = time.monotonic()
            session.type_keys(list(keys))
            session.candidate(0)
            text = driver.wait_for("committed text", lambda: self.committed_beyond(before), 10)
            return {"text": text, "seconds": round(time.monotonic() - started, 1)}
        except Exception as error:
            return {"error": repr(error)[:200], "field": (self.state() or {}).get("text")}
        finally:
            driver.PACKAGE, driver.ID = PAGE_PACKAGE, PAGE_PACKAGE + ":id/"

    def committed_beyond(self, before):
        state = self.state() or {}
        text = state.get("text") or ""
        if state.get("composingStart", -1) >= 0 or len(text) <= len(before):
            return None
        return text[len(before):]

    def evidence(self, name):
        self.shot(name)
        for suffix, command in (("logcat", "logcat -d -b all"), ("input_method", "dumpsys input_method"),
                                ("windows", "dumpsys window windows"),
                                ("markers", f"cat {HOME}/shared_prefs/msime_upgrade.xml"),
                                ("samples", "cat /data/local/tmp/samples.txt")):
            (self.out / f"{name}.{suffix}.txt").write_text(self.sh(command), encoding="utf-8", errors="replace")

    def recover(self, box, order):
        def tap():
            self.tap_field(box)

        def switch():
            self.sh("input keyevent KEYCODE_HOME")
            time.sleep(2)
            self.sh(f"am start -W -f 0x10000000 -n {PAGE}")

        def lock():
            self.sh("input keyevent KEYCODE_SLEEP")
            time.sleep(3)
            self.sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")

        actions = {"tap": tap, "switch": switch, "lock": lock}
        tried = []
        for name in order:
            steps = [(name, actions[name])] + ([] if name == "tap" else [(name + "+tap", tap)])
            for label, action in steps:
                action()
                tried.append(label)
                if self.measure(self.clock(), 8)[1] is not None:
                    return label, tried
        return None, tried

    # 一轮

    def cycle(self, number, size, mode, order):
        name = f"c{number:03}-{size}-{mode}"
        record = {"kind": "cycle", "n": number, "version": self.args.version, "size": size, "mode": mode}
        self.restore(size)
        self.sh("logcat -b all -c")
        self.open_page(manual=True)
        box = self.field_box()
        self.sh("input keyevent KEYCODE_HOME")
        self.start_sampler()
        installing = self.clock()
        self.install(self.new, "-r", "--abi", "x86_64")
        installed = self.clock()
        record["install_seconds"] = round(installed - installing, 1)
        record["default_ime_after"] = self.sh("settings get secure default_input_method")
        if mode == "wait":
            time.sleep(5)
        elif mode == "switchback":
            self.open_page(manual=True)
            time.sleep(5)
            self.sh("input keyevent KEYCODE_HOME")
            time.sleep(1)
        self.open_page(manual=True)
        record["server_has_method_at_tap"] = self.server_has_method()
        record["at_tap"] = self.markers()
        record["upgrading_at_tap"] = self.thread_running()
        tapped = self.tap_field(box)
        record["tap_after_install"] = round(tapped - installed, 1)
        if mode == "kill":
            delay = random.choice((0.0, 0.2, 0.5, 1.0, 2.0))
            time.sleep(delay)
            pid = self.sh(f"pidof {APP}").split()
            if pid:
                self.sh(f"kill -9 {pid[0]}")
            record["killed"] = {"delay": delay, "pid": pid[:1], "upgrading_at_tap": record["upgrading_at_tap"],
                                "markers_after_kill": self.markers()}
        visible, ready = self.measure(tapped, SLOW)
        slow = ready is None
        if slow:
            self.evidence(name)
            visible, ready = self.measure(tapped, 30)
        record.update(visible_seconds=visible, ready_seconds=ready, slow=slow,
                      server_has_method_after=self.server_has_method())
        record["imf_events"] = [line[6:200] for line in self.sh("logcat -b events -d").splitlines()
                                if "imf_" in line][-10:]
        if ready is None:
            self.shot(f"{name}-30s")
            record["recovered_by"], record["tried"] = self.recover(box, order)
        record["first"] = self.type_first("ni")
        # 等搬迁结束：线程没了、标记 5 秒不变
        last, stable, started = None, time.monotonic(), time.monotonic()
        while time.monotonic() - started < 240:
            now = self.markers()
            if now != last or self.thread_running():
                last, stable = now, time.monotonic()
            elif time.monotonic() - stable > 5:
                break
            time.sleep(1)
        upgrading = [at for at, _, thread, *_ in self.samples() if thread]
        record["upgrade"] = {"markers": self.markers(), "running_at_end": self.thread_running(),
                             "first_seen": round(upgrading[0] - installed, 1) if upgrading else None,
                             "last_seen": round(upgrading[-1] - installed, 1) if upgrading else None}
        self.stop_sampler()
        log = self.sh("logcat -d -b all")
        record["anr"] = len(re.findall(rf"ANR in {APP}", log))
        record["crash"] = len(re.findall(rf"Process: {re.escape(APP)},", log))
        # 对照：再开一次
        self.sh("input keyevent KEYCODE_HOME")
        self.start_sampler()
        self.open_page(manual=True)
        tapped = self.tap_field(box)
        visible, ready = self.measure(tapped, SLOW)
        record["second"] = {"visible_seconds": visible, "ready_seconds": ready,
                            "sentinels": [self.type_first(key.replace("'", "")) for key, _ in SENTINELS]}
        self.stop_sampler()
        kept = [r.get("text") for r in record["second"]["sentinels"]] == [value for _, value in SENTINELS]
        record["words_kept"] = kept
        record["ok"] = (not slow and ready is not None and "text" in record["first"] and kept
                        and not record["anr"] and not record["crash"])
        if not record["ok"]:
            self.shot(f"{name}-end")
            if not (self.out / f"{name}.logcat.txt").exists():
                (self.out / f"{name}.logcat.txt").write_text(log, encoding="utf-8", errors="replace")
        elif number < 6:
            self.shot(f"{name}-end")
        self.log(**record)

    def run(self):
        if not self.d.become_root():
            raise SystemExit("adb root not available")
        driver.use_chinese(self.d)
        driver.settle(self.d)
        self.sh("svc power stayon true; settings put secure show_ime_with_hard_keyboard 1; logcat -G 16M")
        self.log(kind="device", api=self.sh("getprop ro.build.version.sdk"),
                 abis=self.sh("getprop ro.product.cpu.abilist"), image=self.sh("getprop ro.build.fingerprint"))
        self.old = self.sign(self.args.old, "old.apk")
        self.new = self.sign(self.args.new, "new.apk")
        self.install(str(Path(self.args.page).resolve()), "-r", "-t")
        for size in ("small", "large"):
            self.seed(size)
        combos = list(itertools.product(("small", "large"), ("wait", "during", "kill", "switchback")))
        orders = list(itertools.permutations(("tap", "switch", "lock")))
        deadline = time.monotonic() + self.args.minutes * 60
        number = 0
        while time.monotonic() < deadline and (not self.args.cycles or number < self.args.cycles):
            size, mode = combos[number % len(combos)]
            started = time.monotonic()
            try:
                self.cycle(number, size, mode, orders[number % len(orders)])
            except Exception as error:
                traceback.print_exc()
                self.log(kind="script-error", n=number, size=size, mode=mode, error=repr(error)[:500])
                try:
                    self.evidence(f"error-{number:03}")
                    self.stop_sampler()
                except Exception:
                    traceback.print_exc()
                self.d.adb("wait-for-device", check=False, timeout=120)
            print(f"cycle {number} took {time.monotonic() - started:.0f}s", flush=True)
            number += 1
        cycles = [r for r in self.records if r["kind"] == "cycle"]
        errors = [r for r in self.records if r["kind"] == "script-error"]
        for size, mode in combos:
            group = [r for r in cycles if (r["size"], r["mode"]) == (size, mode)]
            bad = [r for r in group if not r["ok"]]
            times = sorted(r["ready_seconds"] for r in group if r["ready_seconds"] is not None)
            text = f"{self.args.version} {size} {mode}: {len(bad)}/{len(group)} bad, ready seconds {times}"
            print(("BAD " if bad or not group else "ok ") + text, flush=True)
        if errors or not cycles or any(not r["ok"] for r in cycles):
            raise SystemExit(f"BAD total: {sum(not r['ok'] for r in cycles)} bad cycles, {len(errors)} script errors")
        print("ok total", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--old", required=True, help="已核对过 sha256 的旧版发布包")
    parser.add_argument("--new", required=True, help="本仓的 release 包（未签名）")
    parser.add_argument("--page", required=True, help="本仓的调试包，只用它的测试页")
    parser.add_argument("--out", required=True)
    parser.add_argument("--large", type=int, required=True, help="大档的用户词条数")
    parser.add_argument("--minutes", type=float, default=60)
    parser.add_argument("--cycles", type=int, default=0, help="小跑用：最多几轮，0 不限")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    Loop(args).run()


if __name__ == "__main__":
    main()
