#!/usr/bin/env bash
set -euo pipefail
version=1.8.0
sha256=a3fd620207d5c40da6ca789b95e7f823c54e854b7fade7f613e91096a3706d75
target="$HOME/.cache/msime-tools/ktlint-$version"
mkdir -p "$(dirname "$target")"
curl -fsSL -o "$target.part" "https://github.com/ktlint/ktlint/releases/download/$version/ktlint"
if ! echo "$sha256  $target.part" | sha256sum -c - >/dev/null; then
    echo "ktlint $version 的 SHA256 对不上，已删除下载的文件" >&2
    rm -f "$target.part"
    exit 1
fi
chmod +x "$target.part"
mv "$target.part" "$target"
echo "已装到 $target"
