#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
git config core.hooksPath .githooks
chmod +x .githooks/*
echo "git hook 已启用：pre-commit 跑 tools/gate.sh --quick，pre-push 跑 tools/gate.sh，commit-msg 查提交信息"
