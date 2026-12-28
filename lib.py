import subprocess, time, re, hashlib, os

def sh(cmd, quiet=False, timeout=120):
    r = subprocess.run(["adb", "shell", cmd], capture_output=True, timeout=timeout)
    out = (r.stdout + r.stderr).decode("utf-8", "replace").strip()
    if not quiet:
        print("$ %s\n%s" % (cmd, out[:3000]), flush=True)
    return out

def adb(*args, timeout=600):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    out = (r.stdout + r.stderr).decode("utf-8", "replace").strip()
    print("adb %s\n%s" % (" ".join(args), out[-1500:]), flush=True)
    return out

def shot(name):
    r = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60)
    open("out/%s.png" % name, "wb").write(r.stdout)
    print("shot", name, flush=True)

def dump(name=None):
    sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml", quiet=True)
    x = sh("cat /sdcard/u.xml", quiet=True)
    if name:
        open("out/%s.xml" % name, "w", encoding="utf-8").write(x)
    return x

def nodes(x):
    for m in re.finditer(r"<node [^>]*>", x):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(0)))
        b = list(map(int, re.findall(r"\d+", a.get("bounds", "[0,0][0,0]"))))
        yield a, ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)

def texts(x):
    return [(a.get("text") or a.get("content-desc"), c, a.get("class", "").split(".")[-1]) for a, c in nodes(x) if a.get("text") or a.get("content-desc")]

def click_text(pattern):
    for t, c, _ in texts(dump()):
        if re.search(pattern, t):
            print("click", t, c)
            tap(*c)
            return True
    return False

def tap(x, y, wait=0.6):
    sh("input tap %d %d" % (x, y), quiet=True)
    time.sleep(wait)

def swipe(x1, y1, x2, y2, ms=250, wait=0.8):
    sh("input swipe %d %d %d %d %d" % (x1, y1, x2, y2, ms), quiet=True)
    time.sleep(wait)

def hold(x, y, name, secs=1.2, to=None):
    sh("input motionevent DOWN %d %d" % (x, y), quiet=True)
    time.sleep(secs)
    shot(name + "-hold")
    if to:
        sh("input motionevent MOVE %d %d" % to, quiet=True)
        time.sleep(0.5)
        shot(name + "-moved")
    sh("input motionevent UP %d %d" % (to or (x, y)), quiet=True)
    time.sleep(0.8)
    shot(name + "-after")

def boot():
    adb("wait-for-device")
    for _ in range(200):
        if sh("getprop sys.boot_completed", quiet=True) == "1":
            break
        time.sleep(3)
    adb("root")
    time.sleep(5)
    adb("wait-for-device")
    sh("setprop persist.sys.locale zh-CN; settings put system system_locales zh-CN; stop; sleep 2; start")
    time.sleep(15)
    for _ in range(200):
        if sh("getprop sys.boot_completed; dumpsys window 2>/dev/null | grep -c mCurrentFocus", quiet=True).startswith("1"):
            break
        time.sleep(3)
    time.sleep(60)
    sh("settings put global hide_error_dialogs 1")
    sh("settings put secure show_ime_with_hard_keyboard 1")
    sh("input keyevent 82; wm dismiss-keyguard")
    sh("getprop ro.product.cpu.abilist; getprop ro.build.version.release; getprop persist.sys.locale; wm size; wm density")

FIELDS = ["am start -W -a android.settings.APP_SEARCH_SETTINGS"]

def field():
    sh("input keyevent HOME", quiet=True)
    time.sleep(1)
    sh("am force-stop com.google.android.settings.intelligence; am force-stop com.android.settings.intelligence", quiet=True)
    sh(FIELDS[0])
    time.sleep(3)

def entry():
    """text currently in the focused edit box"""
    return [a.get("text") for a, _ in nodes(dump()) if a.get("class", "").endswith("EditText")]

def ime_frame():
    sh("dumpsys window InputMethod | grep -E 'mFrame|frame=|touchableRegion|contentInsets|mGivenContent|mGivenVisible' | head -20")

def ime_id(pattern):
    for line in sh("ime list -a -s").splitlines():
        if re.search(pattern, line):
            return line.strip()

PKG = os.environ["REF_PKG"]
URL = os.environ.get("REF_URL", "")

def ref_package():
    for line in sh("pm list packages", quiet=True).splitlines():
        if PKG in line:
            return line.split(":", 1)[1].strip()

def install_ref():
    subprocess.run(["curl", "-sSL", "--retry", "3", "-o", "/tmp/a.apk", URL], check=True)
    data = open("/tmp/a.apk", "rb").read()
    print("apk size", len(data), "sha256", hashlib.sha256(data).hexdigest())
    subprocess.run("unzip -l /tmp/a.apk | grep -oE 'lib/[^/]+/' | sort | uniq -c", shell=True)
    adb("install", "/tmp/a.apk")

def use_ref():
    if URL:
        install_ref()
    i = ime_id(PKG)
    if not i:
        print("ime not listed yet")
        return
    sh("ime enable %s; ime set %s" % (i, i))
    sh("dumpsys package %s | grep -m2 -E 'versionName|versionCode'" % ref_package())


def grid(y, x0, x1, letters):
    n = len(letters)
    return {c: (round(x0 + (x1 - x0) * i / max(1, n - 1)), y) for i, c in enumerate(letters)}

KEYS_B = {}
KEYS_B.update(grid(1721, 58, 1019, "qwertyuiop"))
KEYS_B.update(grid(1868, 112, 965, "asdfghjkl"))
KEYS_B.update(grid(2023, 218, 860, "zxcvbnm"))
KEYS_B.update({"SHIFT": (83, 2023), "DEL": (992, 2023), "NUM": (83, 2178), "COMMA": (218, 2178),
               "GLOBE": (322, 2178), "SPACE": (592, 2178), "PERIOD": (860, 2178), "ENTER": (992, 2178)})

def note(tag):
    print("ENTRY", tag, entry(), flush=True)

def typ(keys, s, tag, every=True, marks=(), wait=0.25):
    """type s; DEL is written as <, SPACE as _"""
    for i, ch in enumerate(s, 1):
        k = {"<": "DEL", "_": "SPACE"}.get(ch, ch)
        tap(*keys[k], wait=wait)
        if every or i in marks:
            shot("%s-%03d" % (tag, i))
    time.sleep(0.8)
    shot(tag + "-end")
    note(tag)

KEYS_A9 = {"1": (305, 1689), "2": (537, 1689), "3": (770, 1689), "4": (305, 1847), "5": (537, 1847), "6": (770, 1847),
           "7": (305, 2005), "8": (537, 2005), "9": (770, 2005), "0": (986, 2005), "DEL": (986, 1689), "SPACE": (537, 2160),
           "ENTER": (986, 2160), "LANG": (805, 2160), "NUM": (272, 2160), "SYM": (97, 2160)}
