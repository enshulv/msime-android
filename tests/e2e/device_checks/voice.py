"""录音实机检查：键盘显示、输入框属于别的应用时，输入法进程录音会不会被系统静音。

判据全取系统自己的说法：AudioManager 列出的录音里的 isClientSilenced（由与输入法同进程的调试接收器读）、
dumpsys audio 里这次录音的 silenced、appops 里 RECORD_AUDIO 的记录。产品的录音线程还在不在另外单列。
模拟器没有麦克风，采到的全是 0 不算任何证据。
"""
import argparse
import re
import time
import uuid

import common
from common import E2E, ME, OTHER, driver

MODEL = "x-asr-zh-en-streaming"
RESOURCES = ME + "/app.msime.android.home.OptionalResourcesActivity"
PREFS = {"voice_input.voice_input": True, "voice_input.start_sound": False, "voice_input.end_sound": False,
         "android.toolbar_items": "settings,hide"}


def probe(run, record=False):
    nonce = uuid.uuid4().hex[:10]
    flags = "--ez record true " if record else ""
    run.d.shell(f"am broadcast -f 0x20 -n {ME}/{E2E}MicProbeReceiver --es nonce {nonce} {flags}", check=False)
    marker = "active=" if not record else "own state="

    def lines():
        out = run.d.shell("logcat -d -s E2eMic:I", check=False)
        found = [line.split(nonce, 1)[1].strip() for line in out.splitlines() if nonce in line]
        if not record:
            return found if any(marker in line for line in found) else None
        if any(line.startswith("failed=") for line in found):
            return found
        return found if any(line.startswith("active=") for line in found) else None
    try:
        return driver.wait_for("probe answer", lines, 40)
    except driver.Failure:
        return ["no answer"]


def sample(run, scene, label, expect):
    """一次取样。先读不惊动应用进程的几样，最后才发广播。"""
    pid = run.d.shell(f"pidof {ME}", check=False).strip()
    appops = run.d.shell(f"appops get {ME} RECORD_AUDIO", check=False).strip()
    audio = run.d.shell("dumpsys audio", check=False)
    run.save(f"{scene}-{label}.audio.txt", audio)
    flinger = run.d.shell("dumpsys media.audio_policy", check=False)
    run.save(f"{scene}-{label}.policy.txt", flinger)
    threads = run.d.shell(f"ps -T -p {pid.split()[0]} | grep -c msime-voice", check=False).strip() if pid else "0"
    silenced = [line.strip() for line in audio.splitlines()
                if "silenced" in line.lower() and re.search(r"(rec|session|riid|uid|source)", line, re.I)]
    uid = run.d.shell(f"cmd package list packages -U {ME}", check=False)
    state = run.d.shell(f"dumpsys activity processes {ME} | grep -E 'curProcState|oom adj|capability|curCapability'",
                        check=False).strip()
    run.shot(f"{scene}-{label}")
    found = probe(run)
    tree = run.tree()
    panel = [t for t in run.texts(tree) if t in ("正在听", "识别中", "麦克风被占用") or "麦克风" in t or "正在" in t]
    text = " ".join(found)
    if expect == "recording":
        good = "active=1" in text and "source=6 silenced=false" in text
    else:
        good = "active=0" in text
    run.log(scene=scene, label=label, expect=expect, ok=good, appops=appops, probe=found, audio_silenced=silenced[-6:],
            voice_threads=threads, keyboard_shown=run.shown(), panel=panel, top=run.top()[:400],
            process=state[:400], uid=uid.strip())


def series(run, scene, moments=(1, 4, 10, 20), expect="recording"):
    started = time.monotonic()
    for moment in moments:
        time.sleep(max(0.0, moment - (time.monotonic() - started)))
        sample(run, scene, f"t{moment}", expect)


def fresh(run):
    run.d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; input keyevent KEYCODE_HOME")
    run.session.reset(keep=True)
    run.d.shell(f"pm grant {ME} android.permission.RECORD_AUDIO")


def keyboard_up(run, what):
    started = time.monotonic()
    tapped = [started]

    def up():
        if run.shown():
            return True
        if time.monotonic() - tapped[-1] > 12:
            # 键盘没自己出来时照用户的做法点一下输入框
            fields = [n for n in run.system_dump().iter("node") if "EditText" in (n.get("class") or "")]
            if fields:
                run.tap_node(fields[0])
            tapped.append(time.monotonic())
        return None
    driver.wait_for(f"keyboard over {what}", up, 120)
    if len(tapped) > 1:
        run.log(step="keyboard-needed-a-tap", over=what, taps=len(tapped) - 1,
                seconds=round(time.monotonic() - started))
    driver.wait_for("toolbar", lambda: next(iter(run.nodes("语音输入")), None), 120)


def other_page(run):
    run.d.shell(f"am start -W -f 0x10008000 -n {OTHER}/{E2E}E2eActivity --es field text "
                f"--es nonce {uuid.uuid4().hex[:8]}")
    keyboard_up(run, "the other app")


def system_search(run):
    run.d.shell("am start -W -f 0x10008000 -a android.settings.APP_SEARCH_SETTINGS")
    keyboard_up(run, "the settings search")


def start_recording(run, scene):
    run.tap("语音输入")
    driver.wait_for("listening panel",
                    lambda: next((t for t in run.texts() if t == "正在听"), None), 30)
    run.log(scene=scene, label="mic-tapped", top=run.top()[:300])


def control(run, scene, window):
    """不经产品代码的对照：同一个应用进程里直接起一段录音。"""
    system = [i for i in run.d.shell("ime list -a -s").split() if not i.startswith(ME) and "latin" in i.lower()]
    fresh(run)
    if window != "ime-hidden":
        run.d.shell(f"ime enable {system[0]}; ime set {system[0]}; am force-stop {ME}; input keyevent KEYCODE_HOME")
        time.sleep(3)
    if window == "foreground":
        run.d.shell(f"am start -W -f 0x10008000 -n {ME}/{E2E}E2eActivity --es field no_editor --es nonce c")
        time.sleep(3)
    else:
        run.d.shell("input keyevent KEYCODE_HOME")
        time.sleep(8)
    found = probe(run, record=True)
    wanted = {"none": "silenced=true", "foreground": "silenced=false"}.get(window)
    good = None if wanted is None else f"source=6 {wanted}" in " ".join(found)
    run.log(scene=scene, label="control", window=window, probe=found, ok=good,
            appops=run.d.shell(f"appops get {ME} RECORD_AUDIO", check=False).strip(), top=run.top()[:300])
    run.d.shell("input keyevent KEYCODE_HOME")


def prepare(run):
    run.session.reset()
    run.d.shell(f"pm grant {ME} android.permission.RECORD_AUDIO")
    run.d.shell(f"am start -W -f 0x10008000 -n {RESOURCES}")
    run.download("本地语音模型：中英流式", MODEL)
    run.session.keep_files = True
    run.d.shell("input keyevent KEYCODE_HOME")


def recorded(run, scene, field, after=None, moments=(1, 4, 10, 20)):
    def go():
        fresh(run)
        field(run)
        start_recording(run, scene)
        if after is None:
            series(run, scene, moments)
        else:
            series(run, scene, (1, 4))
            after(run, scene)
    run.step(scene, go)
    run.d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; input keyevent KEYCODE_HOME")


def switch(run, scene):
    run.d.shell("am start -W -f 0x10008000 -a android.settings.APP_SEARCH_SETTINGS")
    time.sleep(3)
    series(run, scene + "-after", (1, 6), "stopped")
    run.d.shell("input keyevent KEYCODE_BACK")
    time.sleep(2)
    system_search(run)
    start_recording(run, scene + "-again")
    series(run, scene + "-again", (1, 8))


def back(run, scene):
    run.d.shell("input keyevent KEYCODE_BACK")
    series(run, scene + "-after", (1, 6), "stopped")


def hide(run, scene):
    run.log(scene=scene, label="hide-button", found=bool(run.nodes("收起键盘")), texts=run.texts()[:30])
    run.tap("收起键盘", timeout=10)
    series(run, scene + "-after", (1, 6), "stopped")


def home(run, scene):
    run.d.shell("input keyevent KEYCODE_HOME")
    series(run, scene + "-after", (1, 6, 20), "stopped")


def screen_off(run, scene):
    run.d.shell("input keyevent KEYCODE_SLEEP")
    time.sleep(1)
    run.log(scene=scene, label="screen", state=run.d.shell("dumpsys power | grep mWakefulness=", check=False).strip())
    series(run, scene + "-after", (1, 6, 20), "stopped")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", required=True)
    parser.add_argument("--scenes", default="")
    args = parser.parse_args()
    run = common.Run(args.out, PREFS)
    run.log(api=run.api, image=run.d.shell("getprop ro.build.fingerprint").strip())
    for scene, window in (("control-background", "none"), ("control-foreground", "foreground"),
                          ("control-ime-hidden", "ime-hidden")):
        run.step(scene, lambda: control(run, scene, window))
    if run.step("prepare", lambda: prepare(run)):
        scenes = {"other-app": (other_page, None), "system-app": (system_search, None),
                  "switch": (other_page, switch), "back-key": (other_page, back),
                  "hide-button": (other_page, hide), "home": (other_page, home),
                  "screen-off": (other_page, screen_off)}
        for name in args.scenes.split(",") if args.scenes else scenes:
            recorded(run, name, *scenes[name])
    else:
        print("BAD recording scenes: not run", flush=True)
    run.save("logcat.txt", run.d.shell("logcat -d -t 8000", check=False))
    run.finish()


main()
