import re
import subprocess
import sys
import tomllib

from .scope import GENERATED
from .source import line_of, masked_strings, string_literals

CONTRACT = "contracts/settings"
GENERATOR = "tools/generate_settings.py"
APP_SOURCES = "app/src/main"
ENGINE_PREFIX = "opt_"
BOUNDARIES = "contracts/boundaries.toml"
STORAGE_NAME = r"[\w.]*?SettingKeys\.(?P<key>\w+)\.(?:STORAGE|storage)"
DEFAULT_NAME = r"[\w.]*?SettingKeys\.(?P<other>\w+)\.(?:DEFAULT|fallback|VALUES)"
NAMED = r"(?:\w+\s*=\s*)?"
STORAGE_ARGUMENT = re.compile(NAMED + STORAGE_NAME)
DEFAULT_ARGUMENT = re.compile(NAMED + DEFAULT_NAME)
LITERAL_ARGUMENT = re.compile(NAMED + r'(?:true|false|-?\d[\w.]*|"s")')
SPLIT_EXPRESSIONS = [
    re.compile(r"\bva[lr]\s+\w+(?:\s*:\s*[\w.?]+)?\s*=\s*" + STORAGE_NAME + r"\b(?!\s+to\b)"),
    re.compile(STORAGE_NAME + r"\s+to\s+" + DEFAULT_NAME),
    re.compile(STORAGE_NAME + r"\b[^\n]*?\)\s*\?:\s*[\w.]*?SettingKeys\.(?!(?P=key)\b)\w+\.(?:DEFAULT|fallback)\b"),
]
PARSER_CALL = re.compile(r"SettingKeys\.(\w+)\.read$")


def check(repo, files, report):
    found = any(p.startswith(CONTRACT + "/") for p in repo.files())
    missing = [p for p, present in ((CONTRACT, found), (GENERATOR, repo.exists(GENERATOR))) if not present]
    if missing:
        report.note("跳过设置契约与生成文件检查：%s 不存在" % "、".join(missing))
        return
    result = subprocess.run([sys.executable, "-B", repo.path(GENERATOR), "--check"], cwd=repo.root, capture_output=True,
                            env=_utf8_environment())
    if result.returncode != 0:
        output = (result.stdout + result.stderr).decode("utf-8", "replace").strip()
        report.add("settings", CONTRACT, "设置契约检查没过：" + output,
                   "运行 python3 %s，把生成文件一起提交；生成文件不手改" % GENERATOR)
        return
    _handwritten_keys(repo, report)
    _split_keys(repo, report)


def _split_keys(repo, report):
    for path in repo.under(APP_SOURCES):
        if not path.endswith(".kt") or path in GENERATED:
            continue
        text = masked_strings(repo.text(path))
        for offset in sorted(set(_split_offsets(text))):
            report.add("settings", path, "设置的键名和默认值分开手传，两处可能写成不同的设置",
                       "传整个键：settings.read(SettingKeys.名字) 或 choose(SettingKeys.名字)", line_of(text, offset))


def _split_offsets(text):
    for pattern in SPLIT_EXPRESSIONS:
        for match in pattern.finditer(text):
            yield match.start()
    for start, callee, arguments in _calls(text):
        if _splits_a_key(callee, arguments):
            yield start


def _splits_a_key(callee, arguments):
    parser = PARSER_CALL.search(callee)
    if parser:
        return any(key != parser[1] for key in re.findall(r"SettingKeys\.(\w+)", ",".join(arguments)))
    keys = {match["key"] for match in map(STORAGE_ARGUMENT.fullmatch, arguments) if match}
    if not keys:
        return False
    defaults = {match["other"] for match in map(DEFAULT_ARGUMENT.fullmatch, arguments) if match}
    method = callee.rsplit(".", 1)[-1]
    if defaults and (defaults != keys or not method.startswith(("set", "put"))):
        return True
    return method.startswith("get") and any(map(LITERAL_ARGUMENT.fullmatch, arguments))


def _calls(text):
    open_brackets = []
    for match in re.finditer(r"[(\[{}\]),]", text):
        mark = match[0]
        if mark in "([{":
            callee = re.search(r"[\w.]*$", text[:match.start()][-200:])[0] if mark == "(" else ""
            open_brackets.append((match.start(), callee, [match.end()]))
        elif not open_brackets:
            continue
        elif mark == ",":
            open_brackets[-1][2].append(match.end())
        else:
            start, callee, cuts = open_brackets.pop()
            ends = [cut - 1 for cut in cuts[1:]] + [match.start()]
            if text[start] == "(":
                yield start, callee, [text[begin:end].strip() for begin, end in zip(cuts, ends)]


def _external_names(repo):
    if not repo.exists(BOUNDARIES):
        return {}
    entries = tomllib.loads(repo.text(BOUNDARIES)).get("external_name", [])
    return {entry["path"]: set(entry["names"]) for entry in entries}


def _handwritten_keys(repo, report):
    names, secrets = set(), set()
    external = _external_names(repo)
    for path in repo.under(CONTRACT):
        if not path.endswith(".toml"):
            continue
        try:
            settings = tomllib.loads(repo.text(path)).get("setting", [])
        except tomllib.TOMLDecodeError:
            continue
        names.update(setting[field] for setting in settings for field in ("key", "storage") if setting.get(field))
        secrets.update(setting.get("key") for setting in settings if setting.get("secret"))
    for path in repo.under(APP_SOURCES):
        if not path.endswith(".kt") or path in GENERATED:
            continue
        for line, literal in string_literals(repo.text(path)):
            if literal in external.get(path, ()):
                continue
            if literal in names or literal.startswith(ENGINE_PREFIX):
                constants = "SecretKeys" if literal in secrets else "SettingKeys"
                report.add("settings", "%s:%d" % (path, line), "手写了设置键名 \"%s\"" % literal,
                           "引用生成的 %s 常量；新键先写进 contracts/settings/ 再生成。"
                           "外部格式里的字段名不是设置键时，在 %s 的 [[external_name]] 里登记" % (constants, BOUNDARIES))


def _utf8_environment():
    import os
    return dict(os.environ, PYTHONUTF8="1")
