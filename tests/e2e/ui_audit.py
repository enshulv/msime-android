#!/usr/bin/env python3
import argparse
import base64
import io
import json
import os
import struct
import sys
import time
import xml.etree.ElementTree as ET
import zipfile
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

import driver  # noqa: E402

ANDROID = "{http://schemas.android.com/apk/res/android}"
MANIFEST = HERE.parents[1] / "app" / "src" / "main" / "AndroidManifest.xml"
SETTING_PAGES = ("LANGUAGE", "CANDIDATES", "KEYBOARD", "APPEARANCE", "VOICE", "ONLINE", "DATA", "HARDWARE", "ABOUT")
NOT_PAGES = ("SettingsActivity", "MicPermissionActivity")
NAMESPACE = "app.msime.android"
TEST_FIELD = "android:id/edit"
ROTATION_CHECKS = 10
SOLID_INK = 20
ROTATION_STATE = ("settings get system user_rotation; settings get system accelerometer_rotation; "
                  "dumpsys window displays | grep -i -E 'rotation|orientation|mCurrentFocus'")
PAGE_EXTRAS = {"ShuangpinLayoutEditorActivity": ["--es", "name", "audit", "--ei", "template", "0"]}
VARIANTS = {
    "light": {},
    "dark": {"night": True},
    "large-font": {"font_scale": 1.3},
    "landscape": {"landscape": True},
}
SCROLLS = 3
MIN_TARGET_DP = 48
MIN_CONTRAST = 4.5
LOG_BEGIN, LOG_END = "UI-AUDIT-ZIP-BEGIN", "UI-AUDIT-ZIP-END"


def manifest_pages(text):
    names = []
    for node in ET.fromstring(text).iter("activity"):
        name = node.get(ANDROID + "name", "")
        if name.startswith(".") and name.rsplit(".", 1)[1] not in NOT_PAGES:
            names.append(name)
    return names


def page_screens(manifest):
    screens = [(f"settings-{page.lower()}", ".settings.SettingsActivity", ["--es", "page", page])
               for page in SETTING_PAGES]
    screens += [(name.rsplit(".", 1)[1].removesuffix("Activity").lower(), name,
                 PAGE_EXTRAS.get(name.rsplit(".", 1)[1], []))
                for name in manifest_pages(manifest)]
    return screens


def bounds_of(node):
    return driver._bounds(node)


def area_shared(a, b):
    width = min(a[2], b[2]) - max(a[0], b[0])
    height = min(a[3], b[3]) - max(a[1], b[1])
    return (width, height) if width > 0 and height > 0 else (0, 0)


def label_of(node):
    for child in node.iter("node"):
        value = child.get("text") or child.get("content-desc")
        if value:
            return value
    return ""


def app_nodes(tree, package):
    return [node for node in tree.iter("node") if node.get("package") == package]


def layout_findings(tree, package, density, size):
    nodes = app_nodes(tree, package)
    found = []
    content = [n for n in nodes if len(n) == 0 and (n.get("text") or n.get("clickable") == "true")]
    for node in content:
        x0, y0, x1, y1 = bounds_of(node)
        name = label_of(node) or node.get("resource-id") or node.get("class")
        if node.get("text") and (x1 <= x0 or y1 <= y0 or x0 < 0 or x1 > size[0]):
            found.append(("off-screen", name, [x0, y0, x1, y1]))
    for node in nodes:
        if node.get("clickable") != "true":
            continue
        x0, y0, x1, y1 = bounds_of(node)
        name = label_of(node) or node.get("resource-id") or node.get("class")
        width, height = (x1 - x0) / density, (y1 - y0) / density
        if width < MIN_TARGET_DP - 0.5 or height < MIN_TARGET_DP - 0.5:
            found.append(("small-target", name, [round(width), round(height)]))
        if not label_of(node):
            found.append(("unlabelled", name, [x0, y0, x1, y1]))
    for index, first in enumerate(content):
        for second in content[index + 1:]:
            width, height = area_shared(bounds_of(first), bounds_of(second))
            if width > density and height > density:
                found.append(("overlap", f"{label_of(first)} / {label_of(second)}", [round(width), round(height)]))
    return found


def luminance(colour):
    def linear(channel):
        value = channel / 255
        return value / 12.92 if value <= 0.04045 else ((value + 0.055) / 1.055) ** 2.4
    red, green, blue = (linear(c) for c in colour)
    return 0.2126 * red + 0.7152 * green + 0.0722 * blue


def contrast(first, second):
    high, low = sorted((luminance(first), luminance(second)), reverse=True)
    return (high + 0.05) / (low + 0.05)


def text_contrast(pixels, width, height, box):
    x0, y0, x1, y1 = max(box[0], 0), max(box[1], 0), min(box[2], width), min(box[3], height)
    counts = {}
    total = 0
    for y in range(y0, y1, 2):
        for x in range(x0, x1, 2):
            offset = (y * width + x) * 4
            colour = (pixels[offset], pixels[offset + 1], pixels[offset + 2])
            counts[colour] = counts.get(colour, 0) + 1
            total += 1
    if not total:
        return None
    background = max(counts, key=counts.get)
    inked = [contrast(background, c) for c, n in counts.items() if n >= max(2, min(total * 0.005, SOLID_INK))]
    return max(inked)


def contrast_findings(tree, package, pixels, width, height):
    found = []
    for node in app_nodes(tree, package):
        if not node.get("text") or node.get("enabled") == "false":
            continue
        ratio = text_contrast(pixels, width, height, bounds_of(node))
        if ratio is not None and ratio < MIN_CONTRAST:
            found.append(("contrast", node.get("text"), round(ratio, 2)))
    return found


def raw_screen(data):
    width, height = struct.unpack_from("<II", data)
    return data[len(data) - width * height * 4:], width, height


def half_png(pixels, width, height):
    rows = bytearray()
    for y in range(0, height - height % 2, 2):
        row = pixels[y * width * 4:(y + 1) * width * 4]
        rows.append(0)
        for x in range(0, (width - width % 2) * 4, 8):
            rows += row[x:x + 3]

    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))

    header = struct.pack(">IIBBBBB", width // 2, height // 2, 8, 2, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b""))


def component(activity):
    return NAMESPACE + activity


def without_test_page(tree):
    for parent in list(tree.iter()):
        for child in list(parent):
            if child.tag == "window" and any(n.get("resource-id") == TEST_FIELD for n in child.iter("node")):
                parent.remove(child)
    return tree


def coverage(variants, pages, keyboards, results):
    seen = {(r["variant"], r["screen"]) for r in results if "error" not in r}
    lines, complete = [], bool(variants and (pages or keyboards))
    for label, names in (("页面", pages), ("键盘面板", keyboards)):
        expected = [(variant, name) for variant in variants for name in names]
        missing = [f"{variant} {name}" for variant, name in expected if (variant, name) not in seen]
        lines.append(f"{label}：应看 {len(expected)} 个，看到 {len(expected) - len(missing)} 个"
                     + (f"，缺 {'、'.join(missing)}" if missing else ""))
        complete = complete and not missing
    return lines, complete


def require_landscape(settings, width, height):
    if settings.get("landscape") and width <= height:
        raise ValueError(f"the screen did not turn to landscape: {width}x{height}")


def apply_variant(device, settings):
    device.shell(f"cmd uimode night {'yes' if settings.get('night') else 'no'}")
    device.shell(f"settings put system font_scale {settings.get('font_scale', 1.0)}")
    turn(device, settings.get("landscape"))


def turn(device, landscape):
    device.shell("settings put system accelerometer_rotation 0; "
                 f"settings put system user_rotation {1 if landscape else 0}")
    lock = f"lock {1 if landscape else 0}"
    device.shell(f"wm set-user-rotation {lock}", check=False)
    device.shell(f"wm user-rotation {lock}", check=False)


def capture(device, out, name, density, settings, keyboard=False):
    for attempt in range(ROTATION_CHECKS):
        pixels, width, height = raw_screen(device.adb("exec-out", "screencap"))
        if not settings.get("landscape") or width > height:
            break
        turn(device, False)
        turn(device, True)
        time.sleep(1)
    if settings.get("landscape") and width <= height:
        (out / f"{name}-not-turned.png").write_bytes(half_png(pixels, width, height))
        print(f"not turned: {name}", device.shell(ROTATION_STATE, check=False), flush=True)
    require_landscape(settings, width, height)
    (out / f"{name}.png").write_bytes(half_png(pixels, width, height))
    session = driver.Session(device, out, {})
    tree = without_test_page(session.dump()) if keyboard else session.dump()
    if not app_nodes(tree, driver.PACKAGE):
        raise ValueError(f"nothing of {driver.PACKAGE} was read on the screen")
    findings = layout_findings(tree, driver.PACKAGE, density, (width, height))
    findings += contrast_findings(tree, driver.PACKAGE, pixels, width, height)
    seen = [(n.get("text"), n.get("bounds")) for n in app_nodes(tree, driver.PACKAGE)]
    return findings, seen, (width, height)


def audit_page(device, out, variant, settings, screen, density, results):
    name, activity, extras = screen
    device.shell(f"am force-stop {driver.PACKAGE}")
    target = f"{driver.PACKAGE}/{component(activity)}"
    started = device.shell(f"am start -W -n {target} {' '.join(extras)}", check=False)
    time.sleep(2)
    top = device.shell("dumpsys activity activities | grep topResumedActivity", check=False)
    if target not in top and f"{driver.PACKAGE}/{activity}" not in top:
        results.append({"screen": name, "variant": variant, "error": f"did not stay on screen: {started[-300:]}"})
        return
    previous = None
    for part in range(SCROLLS):
        findings, seen, (width, height) = capture(device, out, f"{variant}-{name}-{part}", density, settings)
        if seen == previous:
            (out / f"{variant}-{name}-{part}.png").unlink()
            return
        previous = seen
        results.append({"screen": name, "variant": variant, "part": part, "findings": findings})
        device.shell(f"input swipe {width // 2} {height * 3 // 4} {width // 2} {height // 4} 400")
        time.sleep(1)


def hold(device, session, key):
    x, y = (int(v) for v in driver.keyboard.center(session.key_rect(key)))
    device.shell(f"input motionevent DOWN {x} {y}; sleep {driver.LONG_PRESS_SECONDS}")


def expand(session):
    session.type_keys(["n", "i"])
    session.candidate_button("expand")


KEYBOARD_SCREENS = [
    ("letters", "text", {}, lambda d, s: None),
    ("composing", "text", {}, lambda d, s: s.type_keys(["n", "i", "h", "a", "o"])),
    ("expanded-candidates", "text", {}, lambda d, s: expand(s)),
    ("tool-menu", "text", {}, lambda d, s: s.toolbar("menu")),
    ("emoji", "text", {}, lambda d, s: s.toolbar("emoji")),
    ("clipboard", "text", {}, lambda d, s: s.toolbar("clipboard")),
    ("language-menu", "text", {}, lambda d, s: hold(d, s, "lang")),
    ("long-press", "text", {}, lambda d, s: hold(d, s, "q")),
    ("english", "text", {}, lambda d, s: s.tap_key("lang")),
    ("nine-key", "text", {"keyboard_type": 1}, lambda d, s: None),
    ("number-field", "number_decimal", {}, lambda d, s: None),
]


def audit_keyboard(device, out, variant, settings, screen, density, results):
    name, field, prefs, reach = screen
    session = driver.Session(device, out, prefs)
    try:
        session.reset()
        apply_variant(device, settings)
        session.open(field)
        reach(device, session)
        time.sleep(1)
        findings, _, _ = capture(device, out, f"{variant}-keyboard-{name}", density, settings, keyboard=True)
        results.append({"screen": f"keyboard-{name}", "variant": variant, "findings": findings})
    except (driver.Failure, RuntimeError, ValueError, KeyError) as error:
        results.append({"screen": f"keyboard-{name}", "variant": variant, "error": repr(error)})
    finally:
        device.shell("input keyevent KEYCODE_BACK", check=False)


def summary(results):
    lines = []
    for result in results:
        head = f"{result['variant']} {result['screen']}" + (f" #{result['part']}" if "part" in result else "")
        if "error" in result:
            lines.append(f"{head}: ERROR {result['error']}")
            continue
        lines += [f"{head}: {kind} {what!s} {detail}" for kind, what, detail in result["findings"]]
    return "\n".join(lines) + "\n"


def emit(out):
    packed = io.BytesIO()
    with zipfile.ZipFile(packed, "w") as archive:
        for path in sorted(out.iterdir()):
            archive.write(path, path.name)
    print(LOG_BEGIN)
    text = base64.b64encode(packed.getvalue()).decode()
    for start in range(0, len(text), 4000):
        print(text[start:start + 4000])
    print(LOG_END, flush=True)


def unpack(log, out):
    inside, parts = False, []
    for line in log.splitlines():
        field = line.rsplit("\t", 1)[-1].split(" ")[-1].strip()
        if field == LOG_END:
            break
        if inside:
            parts.append(field)
        inside = inside or field == LOG_BEGIN
    with zipfile.ZipFile(io.BytesIO(base64.b64decode("".join(parts)))) as archive:
        archive.extractall(out)
        return len(archive.namelist())


def main(argv=None):
    parser = argparse.ArgumentParser(description="每个页面与键盘面板在四种显示设置下截图并做机器检查")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    parser.add_argument("--apk")
    parser.add_argument("--out", required=True)
    parser.add_argument("--variants", default=",".join(VARIANTS))
    parser.add_argument("--only", default="", help="只跑名字含这段文字的画面")
    parser.add_argument("--pages-only", action="store_true", help="不跑键盘面板")
    parser.add_argument("--unpack", help="从 CI 日志里解出结果，不碰设备")
    parser.add_argument("--emit", action="store_true", help="把结果压缩后印进日志")
    args = parser.parse_args(argv)
    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    if args.unpack:
        print(unpack(Path(args.unpack).read_text(encoding="utf-8", errors="replace"), out), "->", out)
        return 0

    driver.require_owned(args.serial, os.environ)
    device = driver.Device(args.adb, args.serial)
    device.become_root()
    driver.use_chinese(device)
    if args.apk:
        device.adb("install", "-r", "-t", args.apk, timeout=600)
    density = int(device.shell("wm density").split()[-1]) / 160
    results = []
    pages = page_screens(MANIFEST.read_text(encoding="utf-8"))
    keyboards = [] if args.pages_only else [s for s in KEYBOARD_SCREENS if args.only in s[0]]
    try:
        for variant in args.variants.split(","):
            settings = VARIANTS[variant]
            apply_variant(device, settings)
            for screen in pages:
                if args.only in screen[0]:
                    try:
                        audit_page(device, out, variant, settings, screen, density, results)
                    except (RuntimeError, ValueError) as error:
                        results.append({"screen": screen[0], "variant": variant, "error": repr(error)})
            for screen in keyboards:
                audit_keyboard(device, out, variant, settings, screen, density, results)
            print(f"done: {variant}, {len(results)} captures", flush=True)
    finally:
        apply_variant(device, {})
        (out / "findings.json").write_text(json.dumps(results, ensure_ascii=False, indent=1), encoding="utf-8")
        (out / "findings.txt").write_text(summary(results), encoding="utf-8")
        if args.emit:
            emit(out)
    print(summary(results)[-6000:])
    lines, complete = coverage(args.variants.split(","), [s[0] for s in pages if args.only in s[0]],
                               [f"keyboard-{s[0]}" for s in keyboards], results)
    print("\n".join(lines))
    return 0 if complete else 1


if __name__ == "__main__":
    sys.exit(main())
