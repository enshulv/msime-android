#!/usr/bin/env python3
"""比对安装包大小与 contracts/package.toml 的上限。

    python3 tools/apk_size.py app/build/outputs/apk/debug/app-debug.apk
"""
import os
import sys
import tomllib
import zipfile

CONTRACT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "contracts", "package.toml")
LISTED = 8


def mebibytes(size):
    return f"{size / 1048576:.1f} MiB"


def largest(apk):
    with zipfile.ZipFile(apk) as archive:
        entries = sorted(archive.infolist(), key=lambda entry: (-entry.compress_size, entry.filename))
    return [(entry.compress_size, entry.filename) for entry in entries[:LISTED]]


def main(argv, contract=CONTRACT):
    if len(argv) != 1:
        print("usage: tools/apk_size.py <apk>", file=sys.stderr)
        return 2
    with open(contract, "rb") as handle:
        limit = tomllib.load(handle)["apk"]["max_bytes"]
    size = os.path.getsize(argv[0])
    print(f"安装包 {size} 字节（{mebibytes(size)}），上限 {limit} 字节（{mebibytes(limit)}）")
    if size <= limit:
        return 0
    print(f"超出上限 {size - limit} 字节。包里最大的 {LISTED} 项（压缩后大小）：")
    for compressed, name in largest(argv[0]):
        print(f"  {mebibytes(compressed):>10}  {name}")
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
