import re

from checks import source

_INCLUDE = re.compile(r'^[ \t]*#[ \t]*include[ \t]*([<"])([^>"\n]+)[>"]', re.M)
_PLATFORM_HEADERS = ("android/", "jni.h")


def check(repo, layout, files, report):
    for path in files:
        inner = layout.engine_file(path)
        if inner is not None:
            _check_engine(repo, layout, path, inner, report)
        key = layout.android_file(path)
        if key is not None:
            _check_android(repo, layout, path, key, report)
    _note_stale(repo, layout, report)


def _check_engine(repo, layout, path, inner, report):
    text = source.without_comments(repo.text(path))
    module = layout.engine_module(inner)
    for match in _INCLUDE.finditer(text):
        quote, include = match.group(1), match.group(2)
        line = source.line_of(text, match.start())
        if include.startswith(_PLATFORM_HEADERS):
            report.add("dependency", path, "引擎引用了平台头文件 %s" % include,
                       "引擎是纯 C++17；平台相关的代码放 app/src/main/cpp，值从参数传进引擎", line)
            continue
        if quote != '"':
            continue
        target = layout.include_target(inner, include)
        if target == module or module not in layout.layer_of or target not in layout.layer_of:
            continue
        if layout.layer_of[target] >= layout.layer_of[module]:
            report.add("dependency", path, "模块 %s 引用了同层或更高层的模块 %s" % (module, target),
                       "只引用更低层的模块（层次见 %s 的 engine.layers）；两边都要的定义下沉到低层，"
                       "或由 session 按顺序调用两边" % "contracts/boundaries.toml", line)


def _references(layout, text):
    pattern = re.compile(r"\b%s\.((?:[a-z_]\w*\.)+)(\w+)?" % re.escape(layout.package))
    for match in pattern.finditer(text):
        if re.match(r"[ \t]*package\b", text[text.rfind("\n", 0, match.start()) + 1:match.start()]):
            continue
        parts = match.group(1).rstrip(".").split(".")
        if match.group(2):
            parts.append(match.group(2))
        yield match.start(), parts


def _target(layout, parts):
    for length in range(len(parts), 1, -1):
        key = "/".join(parts[:length])
        if key in layout.acts_as:
            return layout.area(key)
    if parts[0] == "services" and len(parts) > 1 and parts[1][:1].islower():
        return "services." + parts[1]
    return layout.registered_package(parts) or parts[0]


def edges(repo, layout, path, key):
    text = source.code_only(repo.text(path))
    area = layout.area(key)
    owner = area.split(".")[0]
    if owner not in layout.packages:
        return
    for offset, parts in _references(layout, text):
        target = _target(layout, parts)
        top = target.split(".")[0]
        if target == area or (top == owner and owner != "services") or (top not in layout.packages and top not in layout.legacy_packages):
            continue
        if target == "services" or (top != owner and top in layout.packages[owner]):
            continue
        yield source.line_of(text, offset), target


def _check_android(repo, layout, path, key, report):
    allowed = {(e["file"], e["uses"]) for e in layout.legacy.get("dependency", [])}
    for line, target in edges(repo, layout, path, key):
        if (key, target) in allowed:
            continue
        owner = layout.area(key)
        if target.startswith("services.") and owner.startswith("services."):
            fix = "服务之间互不引用；由 ime 调用两个服务并把结果传过去"
        else:
            fix = "%s 只能引用 %s；视图收状态、发动作，需要的数据和动作由 ime 传进来" % (
                owner, "、".join(layout.packages[owner.split(".")[0]]) or "无")
        report.add("dependency", path, "%s 引用了 %s" % (owner, target), fix, line)


def _note_stale(repo, layout, report):
    entries = layout.legacy.get("dependency", [])
    if not entries:
        return
    live = set()
    for path in repo.files():
        key = layout.android_file(path)
        if key is not None:
            live.update((key, target) for _, target in edges(repo, layout, path, key))
    for entry in entries:
        if (entry["file"], entry["uses"]) not in live:
            report.note("legacy.dependency 的 %s -> %s 已经消除，请删掉这一条并把 dependency_max 调低"
                        % (entry["file"], entry["uses"]))
