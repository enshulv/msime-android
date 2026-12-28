import re

from checks import source

SESSION = "engine/src/session.cpp"
_SPLIT = "engine/src/session/"
_ENGINE = "engine/src/"
_CODE = (".cpp", ".h")
_MEMBER_DEFINED = re.compile(r"(?m)^(?:[^\s;=(){}#][^;=(){}\n]*?)?\bSession::~?\w+\s*\(")
_STATE_BRANCHES_KEPT = 1
_C_API = ("engine/src/capi.cpp", "engine/src/capi/")
_C_API_DECLARED = "engine/include/msime/capi.h"
_C_API_STATE_BRANCHES_KEPT = {"engine/src/capi.cpp": 3, "engine/src/capi/english.cpp": 1,
                              "engine/src/capi/leave.cpp": 4, "engine/src/capi/zhuyin.cpp": 1}
_GUIDE_NAMED = re.compile(r"\bGuide\s*::")

_ONE_HEADER = re.compile(
    r'^[ \t]*#[ \t]*include[ \t]*"((?:msime/)?(?:modes|schemes)/(?!(?:mode|scheme)\.h")[^"\n]+)"', re.M)
_ONE_CLASS = re.compile(r"\b((?!Input(?:Mode|Scheme)\b)[A-Z]\w*(?:Mode|Scheme)|make_\w*(?:mode|scheme))\b")
_STATE_NAMED = re.compile(r"\bInputMode\s*::")
_SHARED_CHARACTERS = ("' '", "'\\0'")
_TO_THE_MODE = "规则写进 modes/ 里的 Mode 或 schemes/ 里的 Scheme，会话只经它们的接口调用"


def check(repo, report):
    engine = [path for path in repo.files() if path.startswith(_ENGINE) and path.endswith(_CODE)]
    sessions = [path for path in engine if _is_session(repo, path)]
    c_api = [path for path in engine if path.startswith(_C_API)]
    if not sessions:
        _report_missing("session-wiring", SESSION, "会话实现", report)
    if not c_api and repo.exists(_C_API_DECLARED):
        _report_missing("capi-wiring", _C_API[0], "C API 实现", report)
    for path in sessions:
        _check_file(repo, path, report)
    for path in c_api:
        _check_c_api(repo, path, report)


def is_session_path(path):
    return path == SESSION or path.startswith(_SPLIT)


def _is_session(repo, path):
    return is_session_path(path) or bool(_MEMBER_DEFINED.search(source.code_only(repo.text(path))))


def _report_missing(rule, path, what, report):
    report.add(rule, path, "找不到%s，这条检查没有东西可查" % what,
               "它搬走或改名了，把新位置写进 tools/checks/session_wiring.py")


def _check_guides(rule, path, code, report):
    for match in _GUIDE_NAMED.finditer(code):
        report.add(rule, path, "用 Guide:: 点名了某一种模式", _TO_THE_MODE, source.line_of(code, match.start()))


def _check_c_api(repo, path, report):
    code = source.code_only(repo.text(path))
    _check_guides("capi-wiring", path, code, report)
    states = list(_STATE_NAMED.finditer(code))
    kept = _C_API_STATE_BRANCHES_KEPT.get(path, 0)
    if len(states) > kept:
        report.add("capi-wiring", path, "C API 按 InputMode:: 分支有 %d 处，只许 %d 处" % (len(states), kept),
                   "C API 只做类型转换和生命周期；" + _TO_THE_MODE, source.line_of(code, states[-1].start()))
    elif len(states) < kept:
        report.note("%s 的 InputMode:: 只剩 %d 处，请把 tools/checks/session_wiring.py 里的 %d 调低"
                    % (path, len(states), kept))


def _check_file(repo, path, report):
    text = repo.text(path)
    kept = source.without_comments(text)
    code = source.code_only(text)
    for match in _ONE_HEADER.finditer(kept):
        report.add("session-wiring", path, "会话引用了某一种模式或方案的头文件 %s" % match.group(1), _TO_THE_MODE,
                   source.line_of(kept, match.start()))
    for match in _ONE_CLASS.finditer(code):
        report.add("session-wiring", path, "会话点名了具体的模式或方案 %s" % match.group(1), _TO_THE_MODE,
                   source.line_of(code, match.start()))
    _check_guides("session-wiring", path, code, report)
    states = list(_STATE_NAMED.finditer(code))
    if len(states) > _STATE_BRANCHES_KEPT:
        report.add("session-wiring", path, "会话按 InputMode:: 分支有 %d 处，只留 %d 处" % (len(states), _STATE_BRANCHES_KEPT),
                   _TO_THE_MODE, source.line_of(code, states[-1].start()))
    for offset, literal in source.char_literals(text):
        if literal not in _SHARED_CHARACTERS:
            report.add("session-wiring", path, "会话认按键字符 %s" % literal, _TO_THE_MODE,
                       source.line_of(text, offset))
