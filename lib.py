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

GBOARD = "com.google.android.inputmethod.latin"
SOGOU_URL = "https://shouji.sogou.com/apkdl/?gr=null&tp=null&id=&author=1"

def use_gboard():
    i = ime_id("inputmethod.latin")
    sh("ime enable %s; ime set %s" % (i, i))
    sh("dumpsys package %s | grep -m2 -E 'versionName|versionCode'" % GBOARD)

def install_sogou():
    subprocess.run(["curl", "-sSL", "--retry", "3", "-o", "/tmp/sg.apk", "-w", "%{url_effective} %{http_code}\n", SOGOU_URL], check=True)
    data = open("/tmp/sg.apk", "rb").read()
    print("sogou size", len(data), "sha256", hashlib.sha256(data).hexdigest())
    subprocess.run("unzip -l /tmp/sg.apk | grep -oE 'lib/[^/]+/' | sort | uniq -c", shell=True)
    adb("install", "/tmp/sg.apk")
    sh("dumpsys package com.sohu.inputmethod.sogou | grep -m2 -E 'versionName|versionCode'")
    i = ime_id("sogou")
    sh("ime enable %s; ime set %s" % (i, i))
    return i
