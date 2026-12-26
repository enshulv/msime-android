#!/usr/bin/env python3
"""打完一个画像的一天并判定。

    python3 tests/e2e/personas/persona_run.py quanpin_chat --out results/new --apk new.apk -s emulator-5580
    python3 tests/e2e/personas/persona_run.py quanpin_chat --out results/x --fake --fault drop
    python3 tests/e2e/personas/persona_run.py --compare results/old/results.json results/new/results.json
"""
import argparse
import importlib
import json
import sys
import time
from functools import partial
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent), str(HERE)]

import actor  # noqa: E402
import judge  # noqa: E402
import material  # noqa: E402
import plan  # noqa: E402

FILM_EVERY = 160


def load_persona(name):
    profile = importlib.import_module(name).PROFILE
    files = profile["material"] if isinstance(profile["material"], list) else [profile["material"]]
    codes = profile.get("scheme") == "code"
    messages = [message for name in files for message in material.load(HERE / name, codes)]
    if len({message.mid for message in messages}) != len(messages):
        raise ValueError(f"repeated message id in {files}")
    return profile, messages[:profile.get("first")]


def play(keyboard, profile, steps, replay, out, described=None):
    player = actor.Actor(keyboard, profile, replay)
    records, filmed, film, number = [], None, None, 0
    for message in steps:
        if hasattr(keyboard, "film") and (filmed is None or time.monotonic() - filmed > FILM_EVERY):
            number, filmed = number + 1, time.monotonic()
            film = keyboard.film(number)
        try:
            record = player.message(message)
        except Exception as error:  # an unanswered step is a finding, not a reason to stop the day
            record = {"mid": message["mid"], "chars": len(message["expect"]), "keys": 0, "words": 0,
                      "first_hits": 0, "shown": 0, "picked": [], "replay": replay.format(mid=message["mid"]),
                      "issues": [{"kind": "no-response", "at": 0, "expected": message["expect"],
                                  "got": repr(error)}]}
        record["film"] = film
        record["editor"] = profile["field"]
        if described:
            described(record)
        records.append(record)
        mark = "FAIL" if record["issues"] else "ok  "
        print(f"{mark} {record['mid']} {record.get('sent')!r}", flush=True)
        (out / "records.json").write_text(json.dumps(records, ensure_ascii=False, indent=1), encoding="utf-8")
    return records


def describe(args, record):
    record.update(driver="fake" if args.fake else "device", persona=args.persona, seed=args.seed)


def markdown(name, seed, summary, records):
    lines = [f"# {name} seed {seed}: {'PASS' if summary['passed'] else 'FAIL'}", "", "| measure | value |", "|---|---|"]
    lines += [f"| {key} | {value} |" for key, value in summary.items() if key != "passed"]
    lines += ["", "## Failures", ""]
    for record in records:
        if not record["issues"]:
            continue
        what = "; ".join(f"{i['kind']} at {i['at']}: {i['expected']!r} -> {i['got']!r}" for i in record["issues"][:4])
        lines.append(f"- {record['mid']}: {what}")
        lines.append(f"  - replay: `{record.get('replay')}`")
        lines.append(f"  - screenshot: {record.get('screenshot')}; recording: {record.get('film')}")
    return "\n".join(lines) + "\n"


def side_by_side(old, new):
    lines = ["| measure | old | new |", "|---|---|---|"]
    keys = [k for k in new["summary"] if k != "passed"]
    lines += [f"| {k} | {old['summary'].get(k)} | {new['summary'].get(k)} |" for k in keys]
    before = {r["mid"] for r in old["records"] if r["issues"]}
    after = {r["mid"] for r in new["records"] if r["issues"]}
    lines += ["", f"only the new build fails: {sorted(after - before)}",
              f"both fail: {sorted(after & before)}", f"only the old build fails: {sorted(before - after)}"]
    return "\n".join(lines)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("persona", nargs="?")
    parser.add_argument("--out", help="results directory")
    parser.add_argument("--seed", type=int, default=20261225)
    parser.add_argument("--only", action="append", help="message id, repeatable")
    parser.add_argument("--apk")
    parser.add_argument("-s", "--serial")
    parser.add_argument("--adb")
    parser.add_argument("--record", action="store_true", help="film the screen")
    parser.add_argument("--timing", action="store_true", help="the machine is idle: report latency")
    parser.add_argument("--plan", action="store_true", help="write the plan and stop")
    parser.add_argument("--fake", action="store_true", help="no device, to check the harness itself")
    parser.add_argument("--fault", help="with --fake: the fault to inject")
    parser.add_argument("--compare", nargs=2, metavar=("OLD", "NEW"))
    args = parser.parse_args(argv)
    if args.compare:
        old, new = (json.loads(Path(p).read_text(encoding="utf-8")) for p in args.compare)
        if (old["persona"], old["seed"], old["plan"]) != (new["persona"], new["seed"], new["plan"]):
            sys.exit("the two runs did not type the same plan")
        print(side_by_side(old, new))
        return 0
    if not args.persona or not args.out:
        parser.error("a persona and --out are needed")

    profile, messages = load_persona(args.persona)
    steps = plan.build(messages, profile, args.seed, set(args.only) if args.only else None)
    if not steps:
        sys.exit("no message matches")
    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    plan.write(out / "plan.jsonl", steps, args.persona, profile, args.seed)
    if args.plan:
        return 0
    replay = (f"python3 tests/e2e/personas/persona_run.py {args.persona} --seed {args.seed} --only {{mid}} "
              f"--out results/replay")

    memory = {}
    if args.fake:
        import fake
        keyboard = fake.FakeKeyboard(steps, args.fault, profile=profile)
        records = play(keyboard, profile, steps, replay, out, partial(describe, args))
    else:
        import device
        import driver
        target = driver.Device(args.adb or default_adb(), args.serial)
        driver.use_chinese(target)
        if args.apk:
            target.adb("install", "-r", "-t", args.apk, timeout=600)
        keyboard = device.DeviceKeyboard(target, out, profile["prefs"], profile["field"], args.record,
                                         profile.get("layout", "qwerty"))
        memory["start"] = keyboard.memory()
        try:
            records = play(keyboard, profile, steps, replay, out, partial(describe, args))
        finally:
            keyboard.stop_film()
        memory["end"] = keyboard.memory()

    latencies = keyboard.latencies if args.timing or args.fake else []
    summary = judge.summarize(records, latencies, memory, keyboard.heights)
    fingerprint = f"{len(steps)}:{sum(len(m['steps']) for m in steps)}"
    result = {"persona": args.persona, "seed": args.seed, "plan": fingerprint, "summary": summary, "records": records}
    (out / "results.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    (out / "summary.md").write_text(markdown(args.persona, args.seed, summary, records), encoding="utf-8")
    print("PASS" if summary["passed"] else "FAIL", "->", out / "summary.md")
    return 0 if summary["passed"] else 1


def default_adb():
    import os
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    return str(Path(sdk) / "platform-tools" / "adb") if sdk else "adb"


if __name__ == "__main__":
    sys.exit(main())
