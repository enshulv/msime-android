#!/usr/bin/env bash
dir=$(cd "$(dirname "$0")" && pwd)
. "$dir/find-python.sh"
[ -n "$PYTHON" ] || { echo "缺少 Python 3.11 以上：sudo apt install python3，或到 python.org 安装" >&2; exit 1; }
exec "$PYTHON" -B "$dir/prove_red.py" "$@"
