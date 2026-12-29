#!/usr/bin/env python3
import argparse
import collections
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request

import packed
import prune_model

SOURCE_NAME = "lm_sc.arpa-20260629.tar.zst"
SOURCE_URL = "https://download.fcitx-im.org/data/" + SOURCE_NAME
SOURCE_SHA256 = "06808333b9173e5374cf2cb5afc12d08f5625bf9abb536489cac376fc05f2e7f"
BUILD_ARGUMENTS = ("-s", "-a", "22", "-q", "4", "trie")
Tier = collections.namedtuple("Tier", "words bigrams trigrams bits")
PRUNED_TIERS = {"small": Tier(120000, 850000, 0, "5"), "medium": Tier(170000, 2600000, 1400000, "7")}
PINYIN_DICTIONARY = os.path.join("app", "src", "main", "assets", "dict", "pinyin.msd")


def sha256_of(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def fetch(cache):
    path = os.path.join(cache, SOURCE_NAME)
    if not os.path.isfile(path) or sha256_of(path) != SOURCE_SHA256:
        part = path + ".part"
        request = urllib.request.Request(SOURCE_URL, headers={"User-Agent": "msime-build"})
        with urllib.request.urlopen(request) as response, open(part, "wb") as handle:
            shutil.copyfileobj(response, handle)
        os.replace(part, path)
    actual = sha256_of(path)
    if actual != SOURCE_SHA256:
        sys.exit("源文件的 SHA256 对不上：%s，应为 %s" % (actual, SOURCE_SHA256))
    return path


def compile_converter(root, work):
    build = os.path.join(work, "engine")
    subprocess.run(["cmake", "-S", os.path.join(root, "engine"), "-B", build, "-DCMAKE_BUILD_TYPE=Release"],
                   check=True, stdout=subprocess.DEVNULL)
    subprocess.run(["cmake", "--build", build, "--target", "msime_build_binary", "--parallel"], check=True,
                   stdout=subprocess.DEVNULL)
    return os.path.join(build, "third_party", "kenlm", "msime_build_binary")


def main():
    parser = argparse.ArgumentParser(description="从固定版本的 libime 语料生成整句语言模型 sc.lm")
    parser.add_argument("output")
    parser.add_argument("--cache", help="保存下载文件的目录，默认用临时目录")
    parser.add_argument("--tier", choices=sorted(PRUNED_TIERS),
                        help="生成裁剪过的模型，只留随包拼音词库里有的词；不给时生成完整的")
    options = parser.parse_args()
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    for tool in ("cmake", "tar", "zstd"):
        if not shutil.which(tool):
            sys.exit("缺少 %s" % tool)
    with tempfile.TemporaryDirectory(prefix="msime-lm-") as work:
        cache = options.cache or work
        os.makedirs(cache, exist_ok=True)
        archive = fetch(cache)
        subprocess.run(["tar", "--zstd", "-xf", archive, "-C", work, "lm_sc.arpa"], check=True)
        converter = compile_converter(root, work)
        output = os.path.abspath(options.output)
        source = os.path.join(work, "lm_sc.arpa")
        arguments = BUILD_ARGUMENTS
        if options.tier:
            tier = PRUNED_TIERS[options.tier]
            vocabulary = {record.text for record in packed.read(os.path.join(root, PINYIN_DICTIONARY))}
            pruned = os.path.join(work, "pruned.arpa")
            prune_model.prune(source, pruned, vocabulary, tier.words, tier.bigrams, tier.trigrams)
            source, arguments = pruned, ("-s", "-a", "22", "-q", tier.bits, "-b", tier.bits, "trie")
        subprocess.run([converter, *arguments, source, output], check=True)
    print("%s\n大小 %d\nSHA256 %s" % (output, os.path.getsize(output), sha256_of(output)))


if __name__ == "__main__":
    main()
