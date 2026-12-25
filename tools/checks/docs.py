import posixpath
import re
from urllib.parse import unquote

AGENTS_LIMIT = 32 * 1024
NOTES = ".agents/notes/"
SKILLS = ".agents/skills/"
POINTERS = ".claude/skills/"
STATUS = {"implemented": "现行", "superseded": "已被取代", "rejected": "已否决"}
_FENCE = re.compile(r"^[ \t]*(```|~~~).*?(^[ \t]*\1[ \t]*$|\Z)", re.M | re.S)
_CODE_SPAN = re.compile(r"(`+)(?:(?!\1).)+?\1", re.S)
_COMMENT = re.compile(r"<!--.*?-->", re.S)
_LINK = re.compile(r"\]\(\s*(?:<([^<>\n]*)>|((?:[^()\s]|\([^()\s]*\))+))(?:\s+(?:\"[^\"\n]*\"|'[^'\n]*'))?\s*\)")


def check(repo, files, report):
    for path in files:
        if path.endswith(".md"):
            _check_links(repo, path, report)
        if path.startswith(NOTES) and path.count("/") >= 4:
            _check_note(repo, path, report)
    if any(posixpath.basename(f) == "AGENTS.md" for f in files):
        _check_agents(repo, report)
    if any(f.startswith((SKILLS, POINTERS)) for f in files):
        _check_skills(repo, report)


def _blank(match):
    return "\n" * match.group().count("\n")


def _check_links(repo, path, report):
    text = repo.text(path)
    for pattern in (_FENCE, _COMMENT, _CODE_SPAN):
        text = pattern.sub(_blank, text)
    for match in _LINK.finditer(text):
        target = match.group(1) if match.group(1) is not None else match.group(2)
        if re.match(r"[A-Za-z][A-Za-z0-9+.-]*:", target) or target.startswith(("#", "//", "/")):
            continue
        name = unquote(target.split("#")[0].split("?")[0])
        if not name:
            continue
        resolved = posixpath.normpath(posixpath.join(posixpath.dirname(path), name))
        if resolved == "." or resolved in repo.files() or repo.under(resolved) or resolved.startswith(".."):
            continue
        report.add("docs-link", path, "链接指向不存在的 %s" % target, "改成现在的相对路径，或删掉链接",
                   text.count("\n", 0, match.start()) + 1)


def _check_note(repo, path, report):
    state = path.split("/")[2]
    if state not in STATUS:
        report.add("docs-note", path, "决策记录放在未知的状态目录 %s" % state, "用 " + "、".join(STATUS))
        return
    match = re.search(r"^状态[:：]\s*(\S.*)$", repo.text(path), re.M)
    if not match or not match.group(1).startswith(STATUS[state]):
        report.add("docs-note", path, "状态行和所在目录 %s 不一致" % state,
                   "写成「状态：%s」，或把文件移到对应状态的目录" % STATUS[state])


def _check_agents(repo, report):
    sizes = {posixpath.dirname(f): len(repo.bytes(f)) for f in repo.files() if posixpath.basename(f) == "AGENTS.md"}
    for directory in sizes:
        parts = directory.split("/") if directory else []
        total = sum(sizes.get("/".join(parts[:i]), 0) for i in range(len(parts) + 1))
        if total > AGENTS_LIMIT:
            path = posixpath.join(directory, "AGENTS.md")
            report.add("docs-agents", path, "从根到这一层的 AGENTS.md 合计 %d 字节，超过 %d" % (total, AGENTS_LIMIT),
                       "把细节移进 docs/ 或 .agents/skills/，这里只留每次改动都要知道的规矩")


def _front_matter(text):
    match = re.match(r"---\n(.*?)\n---\n", text, re.S)
    if not match:
        return {}
    return dict(re.findall(r"^([\w-]+):[ \t]*(.*?)[ \t]*$", match.group(1), re.M))


def _skills(repo, prefix):
    return {f[len(prefix):].split("/")[0]: f for f in repo.under(prefix) if f.endswith("/SKILL.md")}


def _check_skills(repo, report):
    sources, pointers = _skills(repo, SKILLS), _skills(repo, POINTERS)
    for name, path in sources.items():
        target = POINTERS + name + "/SKILL.md"
        if name not in pointers:
            report.add("docs-skill", target, "技能 %s 没有指针文件" % name,
                       "新建它：front matter 照抄 %s，正文写「读 `%s` 并照做。」" % (path, path))
            continue
        here, there = _front_matter(repo.text(pointers[name])), _front_matter(repo.text(path))
        for field in ("name", "description"):
            if not there.get(field) or here.get(field) != there.get(field):
                report.add("docs-skill", target, "%s 和 %s 的不一致或缺失" % (field, path), "front matter 两边逐字相同")
        if path not in repo.text(pointers[name]):
            report.add("docs-skill", target, "指针没有指向 " + path, "正文写「读 `%s` 并照做。」" % path)
    for name, path in pointers.items():
        if name not in sources:
            report.add("docs-skill", path, "指针 %s 没有对应的技能" % name, "技能内容写在 %s%s/SKILL.md" % (SKILLS, name))
