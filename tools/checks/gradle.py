import re
import tomllib

from checks import source

REGISTRY = "contracts/dependencies.toml"
WRAPPER = "gradle/wrapper/gradle-wrapper.properties"
_BLOCKS = ("dependencies", "plugins", "repositories")
_SECTIONS = _BLOCKS + ("modules", "distributions")
_MIN_SDK = re.compile(r"\bminSdk(?:Version)?\b[ \t]*[=( ][ \t]*([\w.]+)")
_INCLUDE = re.compile(r"^[ \t]*(include(?:Build|Flat)?[ \t]*\(.*)$", re.M)
_OUTSIDE = re.compile(
    r"\b(?:\w*[iI]mplementation|api|\w*[aA]pi(?=\s*\()|compileOnly|runtimeOnly|annotationProcessor|kapt|ksp|classpath"
    r"|buildscript|apply|sourceSets|srcDirs?|setSrcDirs|fileTree|files|maven|ivy|flatDir|includeBuild|dependencies|plugins|repositories)\b"
    r"(?=\s*[({.=\"])")
_PACKAGE_PREFIX = re.compile(r"\b(?:org|com|io|java|javax|android|androidx)\.(?:[a-z]\w*\.)+(?=[A-Z])")


def build_scripts(repo):
    return [f for f in repo.files() if f.endswith((".gradle.kts", ".gradle"))]


def _blocks(text):
    spans = []
    for match in re.finditer(r"\b(%s)\s*\{" % "|".join(_BLOCKS), text):
        depth, index = 1, match.end()
        while index < len(text) and depth:
            depth += {"{": 1, "}": -1}.get(text[index], 0)
            index += 1
        spans.append((match.group(1), match.start(), match.end(), index - 1))
    return spans


def declarations(repo):
    found = {name: {} for name in _SECTIONS}
    outside = []
    for path in build_scripts(repo):
        text = source.without_comments(repo.text(path))
        rest = list(text)
        for name, start, inner, end in _blocks(text):
            for line in text[inner:end].split("\n"):
                if line.strip() not in ("", "}", "{"):
                    found[name].setdefault(line.strip(), path)
            rest[start:end + 1] = [c if c == "\n" else " " for c in rest[start:end + 1]]
        remaining = "".join(rest)
        for match in _INCLUDE.finditer(remaining):
            found["modules"].setdefault(match.group(1).strip(), path)
        code = _PACKAGE_PREFIX.sub(lambda match: " " * len(match.group()), source.code_only(remaining))
        for match in _OUTSIDE.finditer(code):
            line = source.line_of(code, match.start())
            outside.append((path, line, remaining.split("\n")[line - 1].strip()))
    if repo.exists(WRAPPER):
        for line in repo.text(WRAPPER).split("\n"):
            if line.startswith("distributionUrl"):
                found["distributions"].setdefault(line.strip(), WRAPPER)
    return found, outside


def registered(text):
    data = tomllib.loads(text)
    return {name: set(data.get(name, [])) for name in _SECTIONS}


def check(repo, report):
    if not build_scripts(repo):
        return
    if not repo.exists(REGISTRY):
        report.add("dependency-registry", REGISTRY, "依赖登记表不存在", "从版本库恢复它")
        return
    listed = registered(repo.text(REGISTRY))
    found, outside = declarations(repo)
    for name in _SECTIONS:
        for line, path in found[name].items():
            if line not in listed[name]:
                report.add("dependency-registry", path, "没登记的 %s 声明：%s" % (name, line),
                           "依赖和插件要 issue 批准；批准后把这一行原样加进 %s 的 %s，并在 PR 正文写「新增依赖」" % (REGISTRY, name))
        for line in sorted(listed[name] - set(found[name])):
            report.add("dependency-registry", REGISTRY, "%s 里登记的这一行已经没人用：%s" % (name, line), "删掉这一行")
    for path, line, text in outside:
        report.add("dependency-registry", path, "在 dependencies、plugins、repositories 块之外声明构建依赖：%s" % text,
                   "写进对应的块里，一行一个声明", line)


def check_min_sdk(repo, ceiling, report):
    if ceiling is None:
        return
    for path in build_scripts(repo):
        text = source.without_comments(repo.text(path))
        for match in _MIN_SDK.finditer(text):
            value = match.group(1)
            if value.isdigit() and int(value) <= ceiling:
                continue
            report.add("min-sdk", path, "最低系统版本写成了 %s，上限是 %d" % (value, ceiling),
                       "直接写不超过 %d 的数字：已发布的 0.11.0 从 API %d 就能装，抬高后这些手机装不上新版、旧数据接不过来；"
                       "更高版本才有的接口加版本判断" % (ceiling, ceiling), source.line_of(text, match.start()))


def added(before, after):
    if before is None:
        return []
    old = registered(before)
    new = registered(after)
    return [line for name in _SECTIONS for line in sorted(new[name] - old[name])]
