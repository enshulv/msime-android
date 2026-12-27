import re

import generate_sources
from checks import source

TABLE = "engine/include/msime/types/candidate_source.h"
ENGINE = ("engine/src/", "engine/include/")
APP = "app/src/main/"

_NAMED = re.compile(r"\bsource::k\w+")
_QUOTED = re.compile(r'\bsource\s*[!=]=\s*""|""\s*[!=]=\s*[\w.\->]*\bsource\b(?!::)')
_ASSIGNED = re.compile(r'\.source\s*=\s*""')
_APP_TEST = re.compile(
    r'\.source\s*[!=]=|(?<!for \()(?:\bsource|\.source)\s+!?in\b|\bsource\s*[!=]=\s*""'
    r"|\bwhen\s*\(\s*(?:[\w?]+\.)*source\s*\)|\.contains\(\s*(?:[\w?]+\.)*source\s*\)"
)
_COMPARED = re.compile(r"(?:[!=]=\s*|\bcase\s+)Source::(\w+)|\bSource::(\w+)\s*[!=]=")
_BRACED = re.compile(r"\{\s*Source::(\w+)")
_LISTED = re.compile(r"\{\s*Source::\w+\s*,\s*Source::(\w+)")

_FIX = "把这个性质做成 %s 里的一列，问 traits()" % TABLE


def check(repo, files, report):
    for path in files:
        if path == TABLE:
            continue
        if path.startswith(ENGINE) and path.endswith((".cpp", ".h", ".def")):
            _check_engine(path, source.code_only(repo.text(path)), report)
        elif path.startswith(APP) and path.endswith((".kt", ".java", ".cpp", ".h")):
            text = source.code_only(repo.text(path))
            for match in _APP_TEST.finditer(text):
                report.add("source-list", path, "按来源名字做判断", _FIX, source.line_of(text, match.start()))


def check_generated(repo, report):
    if not repo.exists(TABLE):
        return
    for path, produce in generate_sources.OUTPUTS:
        try:
            expected = produce(repo.text(TABLE))
        except ValueError as error:
            report.add("source-list", TABLE, str(error), "改 tools/generate_sources.py 让它认得现在的表")
            return
        if not repo.exists(path) or repo.text(path) != expected:
            report.add("source-list", path, "和特性表生成的内容不一致", "跑 python -B tools/generate_sources.py")


def _check_engine(path, text, report):
    for pattern, problem in ((_NAMED, "引擎里用字符串来源名"), (_QUOTED, "拿来源和字符串比较"), (_ASSIGNED, "把字符串赋给来源")):
        for match in pattern.finditer(text):
            report.add("source-list", path, problem, "用 Source 枚举和 %s 的特性表" % TABLE,
                       source.line_of(text, match.start()))
    start = 0
    for statement in text.split(";"):
        compared = {first or second for first, second in _COMPARED.findall(statement)}
        braced = _BRACED.findall(statement)
        if len(compared) > 1 or len(set(braced + _LISTED.findall(statement))) > 1:
            at = start + statement.index("Source::")
            report.add("source-list", path, "在特性表外列出一组来源", _FIX, source.line_of(text, at))
        start += len(statement) + 1
