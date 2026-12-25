#!/usr/bin/env python3
import argparse
import os
import re
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from checks import docs, gradle, scope  # noqa: E402
from checks.repo import Comparison, Repo  # noqa: E402
from context_coupling import coupling_problems  # noqa: E402
from context_tree import Tree, load_config  # noqa: E402

SECTIONS = ("改了什么", "归属", "验证", "独立审查", "已知限制")
TYPES = ("feat", "fix", "refactor", "perf", "test", "docs", "build", "ci", "chore", "style", "revert")
_TITLE = re.compile(r"^(%s)(\([\w./ -]+\))?!?: \S.*$" % "|".join(TYPES))
_AI = re.compile(
    r"(?im)^[\s>*-]*(?:co-authored-by\s*:|claude-session\s*:|(?:🤖\s*)?generated (?:with|by) "
    r"\[?(?:claude|codex|chatgpt|copilot|cursor|gemini|aider|opencode|windsurf|devin)\b|🤖\s*generated)"
    r"|https://claude\.ai/code\b|🤖 Generated")
_PASSTHROUGH = re.compile(r"^(Merge |Revert \"|fixup! |squash! |amend! )")
_COMMENT = re.compile(r"<!--.*?-->", re.S)
_TITLE_HELP = "写成 type(scope): 摘要，type 用 " + "、".join(TYPES)
_AI_HELP = "删掉 Co-Authored-By、Generated with、会话链接这类 AI 生成标记"


def _sections(body):
    parts = re.split(r"(?m)^#{1,6}[ \t]+(.+?)[ \t]*$", _COMMENT.sub("", body.replace("\r\n", "\n")))
    return {parts[i]: parts[i + 1] for i in range(1, len(parts) - 1, 2)}


def _filled(text):
    return any(line.strip() and not re.match(r"\s*[-*]\s*\[ \]", line) and line.strip() not in ("-", "*")
               for line in text.split("\n"))


def check_pr(title, body):
    problems = []
    if not _TITLE.match(title.strip()):
        problems.append("标题格式不对：%r。%s" % (title, _TITLE_HELP))
    sections = _sections(body)
    missing = [name for name in SECTIONS if not _filled(sections.get(name, ""))]
    if missing:
        problems.append("正文缺这几节或没有填内容：%s。照 .github/pull_request_template.md 写「## 节名」加正文，"
                        "没有内容的节写「无」，没做的验证写明没做" % "、".join(missing))
    if _AI.search(title + "\n" + body):
        problems.append("PR 里有 AI 生成标记。" + _AI_HELP)
    return problems


def check_changes(root, base, body, title=""):
    repo = Repo(root)
    comparison = Comparison(repo, base)
    body = _COMMENT.sub("", body.replace("\r\n", "\n"))
    problems = []
    expected = scope.expected_changes(comparison.changes())
    if expected and not re.search(r"(?m)^[\s*-]*期望文件改动[:：][ \t]*\S", _sections(body).get("验证", "")):
        problems.append("改了期望文件（%s），在「验证」一节写一行「期望文件改动：为什么变」" % "、".join(expected))
    if repo.exists(gradle.REGISTRY):
        for line in gradle.added(comparison.before(gradle.REGISTRY), repo.text(gradle.REGISTRY)):
            quoted = re.search(r'"([^"]+)"', line)
            name = quoted.group(1) if quoted else line
            name = ":".join(name.split(":")[:2])
            if name not in body:
                problems.append("新增了构建依赖 %s，正文写一行「新增依赖：%s，依据 …」" % (name, name))
    config = load_config(Tree(root))
    if config and "coupling" in config:
        problems += coupling_problems(root, config["coupling"], base, body, title)
    return problems


def check_commit_message(message):
    lines = [line for line in message.split("# ------------------------ >8")[0].split("\n")
             if not line.startswith("#")]
    text = "\n".join(lines).strip()
    problems = []
    if not text or not (_PASSTHROUGH.match(text) or _TITLE.match(text.split("\n")[0])):
        problems.append("提交信息首行格式不对：%r。%s" % (text.split("\n")[0], _TITLE_HELP))
    if _AI.search(text):
        problems.append("提交信息里有 AI 生成标记。" + _AI_HELP)
    return problems


def main():
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="检查 PR 标题与正文，或一条提交信息")
    parser.add_argument("--title", default=os.environ.get("PR_TITLE"))
    parser.add_argument("--body-file", help="不给时读环境变量 PR_BODY")
    parser.add_argument("--base", help="加查这次改动要求正文写明的事项")
    parser.add_argument("--commit-msg", help="改为检查这个提交信息文件")
    options = parser.parse_args()
    if options.commit_msg:
        problems = check_commit_message(_read(options.commit_msg))
    else:
        if options.title is None:
            parser.error("用 --title 或环境变量 PR_TITLE 给出标题")
        body = _read(options.body_file) if options.body_file else os.environ.get("PR_BODY", "")
        problems = check_pr(options.title, body)
        if options.base:
            problems += check_changes(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), options.base, body, options.title)
    for problem in problems:
        print(problem, file=sys.stderr)
    return 1 if problems else 0


def _read(path):
    with open(path, encoding="utf-8", errors="replace") as handle:
        return handle.read()


if __name__ == "__main__":
    sys.exit(main())
