import argparse
import hashlib
import os
import subprocess
import sys
import tempfile

import keys
import report

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))


def build(repo, jobs):
    engine = os.path.join(os.path.abspath(repo), "engine")
    out = os.path.join(HERE, "build", hashlib.sha256(engine.encode()).hexdigest()[:8])
    for command in (["cmake", "-S", HERE, "-B", out, "-DCMAKE_BUILD_TYPE=Release", f"-DMSIME_ENGINE={engine}"],
                    ["cmake", "--build", out, "--target", "typing_harness", "--parallel", str(jobs)]):
        done = subprocess.run(command, capture_output=True, text=True)
        if done.returncode:
            sys.exit(done.stdout + done.stderr)
    return os.path.join(out, "typing_harness")


def line(case, aspect, landing, board="qwerty"):
    letters, evidence = keys.read(case["strokes"], aspect, board)
    if not landing:
        return letters
    return letters + "\t" + ";".join(",".join(f"{key}{odds}" for key, odds in near) for near in evidence)


def run(harness, doc, pinyin, english, model, landing):
    aspect = doc["key_mm"][1] / doc["key_mm"][0]
    board = doc.get("board", "qwerty")
    typed = "".join(line(case, aspect, landing, board) + "\n" for case in doc["cases"])
    memory = "/dev/shm" if os.path.isdir("/dev/shm") else None
    with tempfile.TemporaryDirectory(dir=memory) as user:
        command = [harness, pinyin, english, user] + ([model] if model else [])
        settings = dict(os.environ)
        settings.pop("MSIME_SHUANGPIN", None)
        if "shuangpin" in doc:
            settings["MSIME_SHUANGPIN"] = str(doc["shuangpin"])
        done = subprocess.run(command, input=typed, capture_output=True, text=True, encoding="utf-8", env=settings)
    if done.returncode:
        sys.exit(f"引擎程序退出码 {done.returncode}\n{done.stderr}")
    results = []
    for answer in done.stdout.splitlines():
        first, second, third, times = answer.split("\t")
        results.append(dict(top=[c for c in (first, second, third) if c],
                            ms=[float(t) for t in times.split(",") if t]))
    return results


def main():
    parser = argparse.ArgumentParser(description="把落点喂给宿主编译的引擎，按档报首选与前三正确率")
    parser.add_argument("touches")
    parser.add_argument("--repo", default=REPO, help="用哪棵源码树的 engine/ 编译，默认本仓")
    parser.add_argument("--dict", default=os.path.join(REPO, "app", "src", "main", "assets", "dict"))
    parser.add_argument("--pinyin", help="拼音词库，默认 --dict 里的 pinyin.msd")
    parser.add_argument("--english", help="英文词库，默认 --dict 里的 english.msd")
    parser.add_argument("--model", help="整句模型文件")
    parser.add_argument("--no-landing", action="store_true", help="只送落到的字母，不送邻键证据")
    parser.add_argument("--out", help="把逐句结果写成 JSON")
    parser.add_argument("--against", help="和以前写出的逐句结果对照")
    parser.add_argument("--jobs", type=int, default=min(4, os.cpu_count() or 1))
    options = parser.parse_args()
    doc = report.load(options.touches)
    harness = build(options.repo, options.jobs)
    results = run(harness, doc, options.pinyin or os.path.join(options.dict, "pinyin.msd"),
                  options.english or os.path.join(options.dict, "english.msd"), options.model, not options.no_landing)
    report.finish(doc["cases"], report.outcomes(doc["cases"], results), options.out, options.against)
    outside = sum(case.get("device_only", False) for case in doc["cases"])
    if outside:
        print(f"\n其中 {outside} 句有触点在字母区外，评分按字母读，结果偏乐观")


if __name__ == "__main__":
    main()
