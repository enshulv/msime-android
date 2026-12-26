#!/usr/bin/env python3
"""从已发布版（0.11.0 及更早，同一应用编号）升级的数据与核对，依据 docs/features/upgrade.md。

    python3 previous_release.py plan --user ordinary|heavy --out 目录      要在旧版里造出的数据清单
    python3 previous_release.py pull --out 目录 -s 设备号                  把应用私有目录拉成快照
    python3 previous_release.py seeded 目录/plan.json 快照目录             数据是否真的进了旧版
    python3 previous_release.py check 旧快照 新快照                        升级后核对：旧文件原样、设置按规格换算
    python3 previous_release.py fault corrupt|keep-wal|fill|kill -s 设备号  制造升级时的状况

在旧版界面里造数据的步骤还没有写：界面文字与导入文件格式要在装了旧版的设备上确认。
读私有目录需要 `adb root`。旧版安装包只有 arm64-v8a，先确认设备的 `ro.product.cpu.abilist` 里有它。
"""
import argparse
import hashlib
import io
import json
import random
import sqlite3
import subprocess
import sys
import tarfile
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "app.msime.android"
STATE = "files/bootstrap/state"
SURNAMES = "王:wang 李:li 张:zhang 刘:liu 陈:chen 杨:yang 黄:huang 赵:zhao 周:zhou 吴:wu 徐:xu 孙:sun 马:ma 朱:zhu 胡:hu 郭:guo 何:he 高:gao 林:lin 罗:luo".split()
GIVEN = "伟:wei 芳:fang 娜:na 敏:min 静:jing 磊:lei 洋:yang 艳:yan 勇:yong 军:jun 杰:jie 娟:juan 涛:tao 超:chao".split()


def names(count, rng):
    """编出来的人名，当作自造词：读音确定，内置词库里多半没有。"""
    parts = [[entry.split(":") for entry in pool] for pool in (SURNAMES, GIVEN, GIVEN)]
    out = {}
    while len(out) < count:
        picked = [rng.choice(pool) for pool in parts]
        out["".join(p[0] for p in picked)] = "'".join(p[1] for p in picked)
    return [{"word": word, "key": key} for word, key in out.items()]


def plan(user, seed):
    rng = random.Random(f"{seed}:{user}")
    heavy = user == "heavy"
    return {
        "user": user,
        "words": names(2500 if heavy else 40, rng),
        "pinned": ["gong'shi:工时", "shi'jian:事件"],
        "deleted": ["ni'hao:泥蒿"],
        "quick_phrases": {f"d{i:03}": f"示例地址第 {i} 条" for i in range(300 if heavy else 3)},
        "common_phrases": [f"收到，稍后回复（{i}）" for i in range(200 if heavy else 5)],
        "clipboard": [f"剪贴内容 {i}" for i in range(100 if heavy else 8)],
        "settings": ({"scheme": "shuangpin", "shuangpin_profile": "ziranma", "clipboard_history": True,
                      "learning": True, "traditional_chinese_output": False, "paired_punctuation": False,
                      "fuzzy_pinyin": {"enabled": True, "rules": ["z-zh", "an-ang"]}} if heavy else {}),
    }


# 旧键、旧默认、新存储键、换算。只列规格里能逐值换算的项。
CHOICES = {
    "scheme": ("quanpin", "chinese_scheme", ["quanpin", "shuangpin", "wubi", "zhuyin"]),
    "shuangpin_profile": ("xiaohe", "shuangpin_scheme", ["xiaohe", "ziranma", "shoudao", "microsoft", "sogou",
                                                         "ziguang", "smart_abc", "guobiao", "jiajia"]),
    "touch_keyboard_layout": ("twenty_six_key", "keyboard_type",
                              ["twenty_six_key", "nine_key", "fourteen_key", "eighteen_key"]),
    "wubi_profile": ("wubi86", "wubi_version", ["wubi86", "wubi98", "wubixsj"]),
}
COPIED = {"paired_punctuation": (True, "opt_paired_punctuation"),
          "chinese_punctuation": (True, "opt_chinese_punctuation"),
          "traditional_chinese_output": (False, "opt_traditional"),
          "wubi_code_hint": (True, "input.wubi_code_hint"),
          "smart_punctuation": (True, "input.smart_punctuation")}
FUZZY = ["z-zh", "c-ch", "s-sh", "n-l", "f-h", "r-l", "an-ang", "en-eng", "in-ing", "ian-iang", "uan-uang"]


def expected_settings(preferences, android):
    """按规格〈设置〉换算出新版应有的偏好值。`preferences` 为 None 表示旧文件不存在。"""
    old = preferences or {}
    out = {}
    for key, (default, stored, values) in CHOICES.items():
        value = old.get(key, default)
        out[stored] = values.index(value if value in values else default)
    for key, (default, stored) in COPIED.items():
        out[stored] = old.get(key, default)
    fuzzy = old.get("fuzzy_pinyin", {})
    out["fuzzy_rules"] = sum(1 << FUZZY.index(r) for r in fuzzy.get("rules", ()) if r in FUZZY) \
        if fuzzy.get("enabled") else 0
    incognito = bool(android.get("platform.android.incognito"))
    out["utility.clipboard_history"] = bool(old.get("clipboard_history", False)) and not incognito
    out["opt_learning"] = bool(old.get("learning", True)) and not incognito
    return out


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8")) if path.is_file() else None


def old_state(snapshot):
    state = Path(snapshot, STATE)
    preferences = read_json(state / "preferences.json")
    android = read_json(state / "android-settings.json") or {}
    phrases = read_json(state / "CommonPhrases.json") or {}
    return (preferences or {}).get("preferences"), android.get("settings", {}), phrases


def new_settings(snapshot):
    path = Path(snapshot, "shared_prefs/msime_settings.xml")
    if not path.is_file():
        return {}
    out = {}
    for node in ET.parse(path).getroot():
        value = node.get("value", node.text or "")
        out[node.get("name")] = {"true": True, "false": False}.get(value, value) if node.tag == "boolean" else \
            int(value) if node.tag in ("int", "long") else value
    return out


def journal(snapshot):
    """旧日志库里的行。连 `-wal` 一起复制后打开副本，原文件不动。"""
    source = Path(snapshot, STATE, "user/msime_user.db")
    if not source.is_file():
        return []
    memory = sqlite3.connect(":memory:")
    import shutil
    import tempfile
    with tempfile.TemporaryDirectory() as directory:
        for suffix in ("", "-wal"):
            if Path(f"{source}{suffix}").is_file():
                shutil.copy(f"{source}{suffix}", Path(directory, f"copy.db{suffix}"))
        copy = sqlite3.connect(Path(directory, "copy.db"))
        copy.backup(memory)
        copy.close()
    rows = memory.execute("SELECT dictionary, key, value, operation FROM user_dictionary_operations").fetchall()
    memory.close()
    return rows


def not_seeded(wanted, snapshot):
    """清单里哪些东西在旧版的文件里找不到。"""
    rows = journal(snapshot)
    upsert = {(r[0], r[1], r[2]) for r in rows if r[3] == "upsert"}
    delete = {(r[0], r[1], r[2]) for r in rows if r[3] == "delete"}
    preferences, _, phrases = old_state(snapshot)
    clipboard = read_json(Path(snapshot, "files/MSIME/clipboard_history.json")) or []
    have_clipboard = {e if isinstance(e, str) else e["text"] for e in clipboard}
    have_phrases = {p["text"] for p in phrases.get("phrases", ())}
    missing = [f"自造词 {w['word']}" for w in wanted["words"] if ("pinyin", w["key"], w["word"]) not in upsert]
    missing += [f"置顶 {p}" for p in wanted["pinned"] if ("pinyin", *p.split(":")) not in upsert]
    missing += [f"删词 {p}" for p in wanted["deleted"] if ("pinyin", *p.split(":")) not in delete]
    missing += [f"快捷短语 {k}" for k, v in wanted["quick_phrases"].items() if ("quick", k, v) not in upsert]
    missing += [f"常用语 {t}" for t in wanted["common_phrases"] if t not in have_phrases]
    missing += [f"剪贴板 {t}" for t in wanted["clipboard"] if t not in have_clipboard]
    missing += [f"设置 {k}" for k, v in wanted["settings"].items() if (preferences or {}).get(k) != v]
    return missing


def digests(snapshot):
    root = Path(snapshot)
    old = [p for p in root.rglob("*") if p.is_file() and p.relative_to(root).as_posix().startswith(
        ("files/bootstrap/state/", "files/MSIME/", "files/runtime-options.json"))]
    return {p.relative_to(root).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest() for p in old}


def problems(before, after):
    """旧文件是否原样、设置是否按规格换算过去。用户词和短语要在设备上打字核对，这里查不到。"""
    old, new = digests(before), digests(after)
    out = [f"旧文件没了或变了：{name}" for name, digest in old.items()
           if new.get(name) != digest and not name.endswith("-shm")]
    preferences, android, _ = old_state(before)
    have = new_settings(after)
    out += [f"设置 {key}：应为 {value!r}，实为 {have.get(key)!r}"
            for key, value in expected_settings(preferences, android).items() if have.get(key) != value]
    return out


def adb(args, *command, **options):
    base = [args.adb] + (["-s", args.serial] if args.serial else [])
    return subprocess.run(base + list(command), check=True, stdout=subprocess.PIPE, **options).stdout


def fault(args, kind):
    home = f"/data/data/{PACKAGE}"
    database = f"{home}/{STATE}/user/msime_user.db"
    adb(args, "root")
    if kind == "kill":
        adb(args, "shell", "am", "force-stop", PACKAGE)
    elif kind == "corrupt":
        adb(args, "shell", f"dd if=/dev/urandom of={database} bs=4096 count=1 conv=notrunc")
    elif kind == "fill":
        adb(args, "shell", "avail=$(df -k /data | tail -1 | awk '{print $4}'); "
                           "fallocate -l $((avail - 20000))K /data/local/tmp/fill")
    elif kind == "keep-wal":
        if not adb(args, "shell", f"ls {database}-wal").strip():
            sys.exit("没有 -wal 文件：在旧版里打过字后不要正常退出它")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", choices=("plan", "pull", "seeded", "check", "fault"))
    parser.add_argument("paths", nargs="*")
    parser.add_argument("--user", choices=("ordinary", "heavy"), default="ordinary")
    parser.add_argument("--seed", type=int, default=20261225)
    parser.add_argument("--out")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial")
    args = parser.parse_args(argv)
    if args.command == "plan":
        Path(args.out).mkdir(parents=True, exist_ok=True)
        Path(args.out, "plan.json").write_text(json.dumps(plan(args.user, args.seed), ensure_ascii=False, indent=1),
                                               encoding="utf-8")
        return 0
    if args.command == "pull":
        adb(args, "root")
        adb(args, "wait-for-device")
        data = adb(args, "exec-out", f"cd /data/data/{PACKAGE} && tar -c --exclude=./cache --exclude=./code_cache .")
        with tarfile.open(fileobj=io.BytesIO(data)) as archive:
            archive.extractall(args.out, filter="data")
        return 0
    if args.command == "fault":
        fault(args, args.paths[0])
        return 0
    if args.command == "seeded":
        found = not_seeded(json.loads(Path(args.paths[0]).read_text(encoding="utf-8")), args.paths[1])
    else:
        if not digests(args.paths[0]):
            sys.exit("FAIL: 旧快照里没有旧版数据，什么也没核对到")
        found = problems(*args.paths[:2])
    for line in found[:50]:
        print(line)
    print(f"{'PASS' if not found else 'FAIL'}: {len(found)} 项")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
