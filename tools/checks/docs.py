import json
import os
import sys
from pathlib import Path

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "org_context"))

import context_baseline  # noqa: E402
from check_repo_context import find_violations, removable  # noqa: E402
from context_tree import CONFIG_PATH  # noqa: E402
from checks.repo import Comparison, GitError, git  # noqa: E402

RULES = {"link": "docs-link", "size": "docs-agents", "note-status": "docs-note", "skill-field": "docs-skill",
         "skill-name": "docs-skill", "skill-copy": "docs-skill", "skill-pointer": "docs-skill",
         "claude-import": "docs-claude", "fact": "docs-fact"}
ALWAYS = {"links": {"every_document": True}, "skills": {"pointers": "required"},
          "notes": {"states": ["implemented", "superseded", "rejected"]}}


def check(repo, files, report, base=None):
    if base:
        _check_ratchet(repo, base, report)
    relevant = any(f.endswith(".md") or f == CONFIG_PATH for f in files)
    if not relevant:
        return
    selected = set(files)
    whole = len(selected) == len(repo.files())
    registered = _registered(repo, report)
    found_keys = set()
    built = []
    known = 0
    for found in find_violations(repo.root, entry_required=False, defaults=ALWAYS, documents=None if whole else selected,
                                 built=built):
        if found.shadowed or not (whole or found.file in selected):
            continue
        if found.key in registered:
            found_keys.add(found.key)
            known += 1
            continue
        problem = found.message.partition("：")[2].partition("。改法：")
        report.add(RULES[found.kind], found.file, problem[0], problem[2], found.line)
    for line in removable(built) if whole else []:
        report.note(line.removeprefix("提示："))
    if known:
        report.note("文档存量 %d 处，登记在 %s" % (known, context_baseline.DEFAULT_PATH))
    gone = len(set(registered) - found_keys)
    if whole and gone:
        report.note("%s 里有 %d 条已经改好，单独开 PR 删掉" % (context_baseline.DEFAULT_PATH, gone))


def _registered(repo, report):
    if not repo.exists(context_baseline.DEFAULT_PATH):
        return {}
    entries, invalid = context_baseline.load(Path(repo.path(context_baseline.DEFAULT_PATH)))
    for problem in invalid:
        report.add("docs-fact", context_baseline.DEFAULT_PATH, problem, "照格式改这一条")
    return entries


def _check_ratchet(repo, base, report):
    if not repo.exists(context_baseline.DEFAULT_PATH):
        return
    start = Comparison(repo, base).commit
    try:
        git(repo.root, "cat-file", "-e", "%s:%s" % (start, CONFIG_PATH))
    except GitError:
        return
    target = {}
    try:
        written = json.loads(git(repo.root, "show", "%s:%s" % (start, context_baseline.DEFAULT_PATH)))
        target = {(e["kind"], e["file"], e["target"]): e for e in written["violations"]}
    except GitError:
        pass
    entries, _ = context_baseline.load(Path(repo.path(context_baseline.DEFAULT_PATH)))
    for key in sorted(set(entries) - set(target)):
        report.add("docs-fact", context_baseline.DEFAULT_PATH, "基线只准变少：相对 %s 多了一条 %s" % (base, " ".join(key)),
                   "删掉这一条，改文档；仓外或还没实现的名字在那份文档里写 <!-- 不在本仓：名字 -->")
