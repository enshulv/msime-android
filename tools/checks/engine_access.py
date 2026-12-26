import re
import tomllib

from checks import source

_EXTERNAL = re.compile(r"\bexternal\s+fun\s+(\w+)\s*\(([^)]*)\)")
_PRIVATE_OBJECT = re.compile(r"\bprivate\s+object\s+\w+[^{\n]*\{")
_OBJECT_NAME = re.compile(r"\bobject\s+(\w+)")
_HANDLE_PROPERTY = re.compile(r"\bval\s+(\w+)\s*=\s*NativeHandle\s*\(")
_HANDLE_BUILT = re.compile(r"\bNativeHandle\s*\(")
_BUILT_PROPERLY = re.compile(r"\b(?:val\s+\w+\s*=|class)\s+$")
_LAMBDA_PARAMETER = re.compile(r"\s*(\w+)\s*(?::\s*Long\s*)?->")
_WITH_HANDLE = re.compile(r"\bwithHandle\b")
_KEYWORD_BRACE = re.compile(r"(?:\b(?:else|try|finally|when))\s*$")
_CONDITION_WORD = re.compile(r"\b(if|when|while|for|catch)\s*$")
_FUNCTION = re.compile(r"\bfun\b\s*(?:<[^>]*>\s*)?([\w.?]+)\s*\(")
_DECLARATION_PREFIX = re.compile(r"[^\n]*$")
_UNLOCKED = {"nativeJobCancel", "nativeJobFree"}

_WRITER = "ime/EngineConfigurator"
_OWN_ENGINE = "engine/TraditionalText"
_ENGINE_FILE = "core/MsimeEngine"
_REGISTRY = "contracts/engine_access.toml"
_WRITES = "writes_options"
_LEAVES = "leaves_options"

RULE = "engine-access"


def check(repo, layout, files, report):
    product = {}
    for path in repo.files():
        key = layout.android_file(path)
        if key is not None:
            product[key] = path
    code = {}

    def text_of(key):
        if key not in code:
            code[key] = source.code_only(repo.text(product[key]))
        return code[key]

    registry = tomllib.loads(repo.text(_REGISTRY)) if repo.exists(_REGISTRY) else {}
    engine = [k for k in sorted(product) if k == _ENGINE_FILE or layout.area(k) == "engine"]
    writers = _writers(engine, text_of, registry.get(_WRITES, {}))
    entries = _entries(text_of(_WRITER), writers) if _WRITER in product else {}
    callers = {
        name: [k for k in sorted(product) if k != _WRITER and _entry_calls(name, member, text_of(k))]
        for name, member in entries.items()
    }
    selected = set(files)
    for key, path in sorted(product.items()):
        if path not in selected:
            continue
        text = text_of(key)

        def add(offset, problem, fix):
            report.add(RULE, path, problem, fix, source.line_of(text, offset))

        if layout.area(key) == "engine":
            _check_native(text, add)
            _check_registered(key, text, registry, add)
        else:
            for match in _WITH_HANDLE.finditer(text):
                add(match.start(), "在 engine 包之外取引擎句柄", "在 engine 包里写一个 MsimeEngine 扩展函数，这里调它")
        if key not in (_WRITER, _OWN_ENGINE):
            for name in sorted(writers):
                for match in re.finditer(r"\bimport\s+[\w.]+\.%s\s+as\s+\w+" % name, text):
                    add(match.start(), "给写引擎选项的函数 %s 改名导入" % name, "不改名导入；经 ime/EngineConfigurator.kt 写")
                if key not in engine:
                    for offset in _calls(name, text):
                        add(offset, "在唯一写方之外写引擎选项（%s）" % name,
                            "经 ime/EngineConfigurator.kt 里的函数写；缺的在那里加")
        for name, users in callers.items():
            if key in users and len(users) > 1:
                add(_entry_calls(name, entries[name], text)[0],
                    "引擎选项写入口 %s 有 %d 个调用文件（%s）" % (name, len(users), "、".join(users)),
                    "同一个选项只由一处决定何时写；另一处把事件交给它")


def _functions(text):
    found = list(_FUNCTION.finditer(text))
    for index, match in enumerate(found):
        end = found[index + 1].start() if index + 1 < len(found) else len(text)
        prefix = _DECLARATION_PREFIX.search(text, 0, match.start()).group()
        if re.search(r"\bexternal\b", prefix):
            continue
        receiver, _, name = match.group(1).rpartition(".")
        yield name, receiver, prefix, text[match.end():end]


def _refers(names, body):
    return any(re.search(r"(?:::\s*%s\b|(?<!\w)%s\s*\()" % (name, name), body) for name in names)


def _closure(functions, seed):
    found = set()
    while True:
        more = {name for name, _, _, body in functions if name not in found and _refers(seed | found, body)}
        if not more:
            return found
        found |= more


def _writers(engine, text_of, registered):
    seed = {name for names in registered.values() for name in names}
    functions = [f for key in engine if key != _OWN_ENGINE for f in _functions(text_of(key))]
    return _closure(functions, seed)


def _entries(text, writers):
    functions = list(_functions(text))
    writing = _closure(functions, writers)
    return {
        name: receiver != "MsimeEngine"
        for name, receiver, prefix, _ in functions
        if name in writing and not re.search(r"\bprivate\b", prefix)
    }


def _entry_calls(name, member, text):
    if member:
        return [m.start() for m in re.finditer(r"onfigurator\s*\??\.\s*%s\s*\(" % name, text)]
    return _calls(name, text)


def _calls(name, text):
    found = []
    for match in re.finditer(r"(?:::\s*%s\b|(?<!\w)%s\s*\()" % (name, name), text):
        if re.search(r"\bfun\s*(?:<[^>]*>\s*)?(?:MsimeEngine\.)?$", text[max(0, match.start() - 40):match.start()]):
            continue
        found.append(match.start())
    return found


def _check_registered(key, text, registry, add):
    owner = key.rsplit("/", 1)[-1]
    listed = set(registry.get(_WRITES, {}).get(owner, [])) | set(registry.get(_LEAVES, {}).get(owner, []))
    for match in _EXTERNAL.finditer(text):
        name, params = match.group(1), match.group(2)
        if re.match(r"\s*\w+\s*:\s*Long\b", params):
            if name not in listed:
                add(match.start(), "external 函数 %s 没登记它改不改引擎选项" % name,
                    "在 %s 的 %s 或 %s 里给 %s 加上它" % (_REGISTRY, _WRITES, _LEAVES, owner))
        elif re.search(r"\bhandle\s*:\s*Long\b", params):
            add(match.start(), "external 函数 %s 的句柄不是第一个参数" % name, "句柄写在第一个参数")


def _closing(text, opening):
    depth = 0
    for index in range(opening, len(text)):
        if text[index] == "{":
            depth += 1
        elif text[index] == "}":
            depth -= 1
            if depth == 0:
                return index
    return len(text)


def _check_native(text, add):
    externals = {name: params for name, params in _EXTERNAL.findall(text)}
    _check_private(text, add)
    _check_aliases(text, add)
    handles = set(_HANDLE_PROPERTY.findall(text))
    for match in _HANDLE_BUILT.finditer(text):
        if not _BUILT_PROPERLY.search(text[:match.start()]):
            add(match.start(), "NativeHandle 没有直接存进属性", "写成 private val 名字 = NativeHandle(指针)")
    blocks = _guarded_blocks(text, handles)
    _check_escapes(text, blocks, externals, add)
    _check_pointer_calls(text, blocks, externals, add)
    _check_handle_uses(text, handles, add)


def _check_private(text, add):
    hidden = [(m.end() - 1, _closing(text, m.end() - 1)) for m in _PRIVATE_OBJECT.finditer(text)]
    for match in _EXTERNAL.finditer(text):
        line = text[text.rfind("\n", 0, match.start()) + 1:match.start()]
        if re.search(r"\bprivate\b", line) or any(a < match.start() < b for a, b in hidden):
            continue
        add(match.start(), "external 函数 %s 别的文件调得到" % match.group(1),
            "放进 private object，或写成 private external fun；对外给持锁取句柄的函数")


def _check_aliases(text, add):
    if not _EXTERNAL.search(text):
        return
    for name in _OBJECT_NAME.findall(text):
        for match in re.finditer(r"(?<![\w.])%s\b(?!\s*(?:\.|::))" % name, text):
            if not re.search(r"\bobject\s+$", text[max(0, match.start() - 20):match.start()]):
                add(match.start(), "%s 被当作值传递或起了别名" % name, "只写成 %s.函数名 或 %s::函数名" % (name, name))


def _guarded_blocks(text, handles):
    openers = [r"\bwithHandle"] + [r"\b%s\.use" % name for name in sorted(handles)]
    blocks = []
    for match in re.finditer(r"(?:%s)\s*\{" % "|".join(openers), text):
        opening = match.end() - 1
        named = _LAMBDA_PARAMETER.match(text, opening + 1)
        start = named.end() if named else opening + 1
        blocks.append((start, _closing(text, opening), named.group(1) if named else "it"))
    return blocks


def _condition_keyword(before):
    depth = 0
    for index in range(len(before) - 1, -1, -1):
        if before[index] == ")":
            depth += 1
        elif before[index] == "(":
            depth -= 1
            if depth == 0:
                found = _CONDITION_WORD.search(before[:index])
                return found.group(1) if found else None
    return None


def _deferred(text, start, offset):
    stack = []
    for index in range(start, offset):
        if text[index] == "}" and stack:
            stack.pop()
        elif text[index] == "{":
            before = text[start:index].rstrip()
            keyword = _KEYWORD_BRACE.search(before)
            if keyword:
                kind = "when" if keyword.group().strip() == "when" else "block"
            elif before.endswith(")") and _condition_keyword(before):
                kind = "when" if _condition_keyword(before) == "when" else "block"
            elif before.endswith("->") and stack and stack[-1] == "when":
                kind = "block"
            else:
                kind = "lambda"
            stack.append(kind)
    return "lambda" in stack


def _receiver(text):
    names = [r"\b%s\s*\.\s*" % name for name in _OBJECT_NAME.findall(text)]
    return "(?:%s)" % "|".join(names + [r"(?<![\w.])"])


def _passed_to(externals, receiver, before):
    return any(re.search(r"%s%s\s*\(\s*$" % (receiver, name), before) for name in externals)


def _check_escapes(text, blocks, externals, add):
    receiver = _receiver(text)
    for start, end, parameter in blocks:
        for match in re.finditer(r"(?<![\w.])%s\b" % parameter, text[start:end]):
            offset = start + match.start()
            if _deferred(text, start, offset):
                add(offset, "引擎句柄 %s 进了持锁块里的另一层 lambda，可能锁放开之后才用" % parameter,
                    "在持锁块里直接调 external；要排到别的线程，让那个线程自己调持锁的扩展函数")
                continue
            if _passed_to(externals, receiver, text[start:offset]):
                continue
            if re.match(r"\s*[!=]=\s*0L\b", text[offset + len(parameter):end]):
                continue
            add(offset, "引擎句柄 %s 被带出持锁的调用" % parameter,
                "句柄只能直接作本文件 external 函数的第一个实参，不存、不返回、不转交")


def _check_pointer_calls(text, blocks, externals, add):
    receiver = _receiver(text)
    for name, params in externals.items():
        if name in _UNLOCKED or not re.match(r"\s*\w+\s*:\s*Long\b", params):
            continue
        for match in re.finditer(r"%s%s\s*\(" % (receiver, name), text):
            if re.search(r"\bfun\s+$", text[max(0, match.start() - 20):match.start()]):
                continue
            argument = re.match(r"\s*(\w+)\s*[,)]", text[match.end():])
            held = argument and any(
                start <= match.start() < end and argument.group(1) == parameter for start, end, parameter in blocks
            )
            if not held:
                add(match.start(), "%s 不在持锁取到的句柄上调用" % name,
                    "写成 withHandle { %s(it, …) }，别的指针经它自己的 NativeHandle.use" % name)
        for match in re.finditer(r"::\s*%s\b" % name, text):
            if not re.search(r"\b(?:withHandle|\w+\.release)\s*\(\s*\w*$", text[max(0, match.start() - 60):match.start()]):
                add(match.start(), "%s 的函数引用脱离了锁" % name, "函数引用只能交给 withHandle 或 release")


def _check_handle_uses(text, handles, add):
    for match in re.finditer(r"\bwithHandle\s*\(", text):
        if re.search(r"\bfun\s*(?:<\w+>)?\s*$", text[:match.start()]):
            continue
        if not re.match(r"\s*\w*::\w+\s*\)", text[match.end():]):
            add(match.start(), "withHandle 收到的不是 external 函数引用", "写成 withHandle { … } 或 withHandle(Xxx::名字)")
    for name in handles:
        for match in re.finditer(r"(?<![\w.])%s\b" % name, text):
            rest = text[match.end():]
            before = text[text.rfind("\n", 0, match.start()) + 1:match.start()]
            if re.match(r"\s*=\s*NativeHandle\b", rest):
                continue
            if re.match(r"\.use\s*(?:\{|\(\s*block\s*\))", rest) or re.match(r"\.release\s*\(\s*\w*::\w+\s*\)", rest):
                continue
            if re.match(r"\.take\s*\(\s*\)", rest) and re.search(r"\bfun\s+take\(\)\s*:\s*Long\s*=\s*$", before):
                continue
            add(match.start(), "句柄持有者 %s 的这种用法会让指针脱离锁" % name, "只用 use、release、take")
