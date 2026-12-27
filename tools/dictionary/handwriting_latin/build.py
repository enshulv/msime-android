import argparse
import base64
import hashlib
import lzma
import os
import struct
import subprocess
import sys
from pathlib import Path

import samples

HERE = Path(__file__).resolve().parent
ZINNIA = HERE.parents[2] / "engine" / "src" / "handwriting" / "zinnia"
TRAIN_PER_LABEL = 200
HELD_OUT_PER_LABEL = 50
SHA256 = "23f27ca9cf1eb767ec51315a81af8632c9859d7ff5ea28a7fc681c77b9532025"


def compile_trainer(target):
    sources = [HERE / "latin_train.cpp", HERE / "upstream" / "trainer.cpp", HERE / "upstream" / "svm.cpp"]
    sources += sorted(ZINNIA.glob("*.cpp"))
    command = [os.environ.get("CXX", "g++"), "-std=c++14", "-O2", "-w", "-I", str(ZINNIA), "-I", str(HERE / "upstream")]
    subprocess.run(command + [str(source) for source in sources] + ["-o", str(target)], check=True)


def labels_of(model):
    count = struct.unpack_from("<I", model, 8)[0]
    at, labels = 12, []
    for _ in range(count):
        labels.append(model[at : at + 16].rstrip(b"\0").decode("utf-8"))
        at += 20
        while struct.unpack_from("<i", model, at)[0] != -1:
            at += 8
        at += 8
    return labels


def write(path, split, per_label):
    path.write_text("".join(line + "\n" for line in samples.lines(split, per_label)), encoding="utf-8", newline="\n")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("output", type=Path)
    parser.add_argument("--print-packed", action="store_true")
    arguments = parser.parse_args()
    work = arguments.output
    work.mkdir(parents=True, exist_ok=True)
    trainer, model = work / "latin_train", work / "handwriting-latin.model"
    training, held_out = work / "train.tsv", work / "held-out.tsv"
    compile_trainer(trainer)
    write(training, "train", TRAIN_PER_LABEL)
    write(held_out, "held-out", HELD_OUT_PER_LABEL)
    subprocess.run([str(trainer), "train", str(training), str(model)], check=True, stdout=subprocess.DEVNULL)
    content = model.read_bytes()
    if sorted(labels_of(content)) != sorted(samples.LABELS):
        print("the model does not hold every class", file=sys.stderr)
        return 1
    subprocess.run([str(trainer), "eval", str(model), str(held_out)], check=True)
    digest = hashlib.sha256(content).hexdigest()
    print("classes %d\nbytes %d\nsha256 %s" % (len(samples.LABELS), len(content), digest), flush=True)
    if arguments.print_packed:
        print("packed " + base64.b64encode(lzma.compress(content, preset=9)).decode("ascii"))
    if SHA256 and digest != SHA256:
        print("the model differs from the published one", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
