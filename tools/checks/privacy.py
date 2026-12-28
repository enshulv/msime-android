import re
import tomllib
from collections import Counter

from checks import source
from checks.repo import Comparison, GitError

CONTRACT = "contracts/privacy.toml"
GATE = "privacy/PrivacyGate"
_PRIMITIVES = (
    r"\.\s*(?:writeText|writeBytes|appendText|appendBytes|outputStream|bufferedWriter|printWriter|writer|copyTo"
    r"|renameTo|edit|execSQL|insert|insertOrThrow|insertWithOnConflict|replaceOrThrow|updateWithOnConflict"
    r"|compileStatement|executeInsert|executeUpdateDelete)\s*[({]",
    r"\b(?:db|database)\s*\.\s*(?:update|replace)\s*\(",
    r"\b(?:FileOutputStream|FileWriter|RandomAccessFile|AtomicFile|openFileOutput)\b\s*\(",
    r"\bFiles\s*\.\s*(?:move|copy|write\w*|newOutputStream|newBufferedWriter|createFile)\s*\(",
    r"(?<!fun )\bnative(?:(?:Add|Pin|Fix|Save|Delete|Remove|Import|Merge|Export|Learn|Record|Store|Write|Remember)"
    r"(?=[A-Z(])|ClearUserData|UseUserData)\w*\s*\(",
)
_FUN = re.compile(r"\bfun\b\s*(?:<[^<>]*(?:<[^<>]*>[^<>]*)*>\s*)?((?:[\w<>?*, ]+\.)*)(\w+|`[^`]*`)\s*\(")
_IMPORT = re.compile(r"^[ \t]*(?:import|package)\b[^\n]*", re.M)
_PERMIT_PARAMETER = re.compile(r":\s*RecordPermit\b(?!\s*\?)")
_PERMIT_NAME = re.compile(r"\b(\w+)\s*:\s*RecordPermit\b(?!\s*\?)")
_PERMIT_KEPT = re.compile(r"\b(?:val|var)\s+\w+\s*:\s*RecordPermit\b")
_PERMIT_TAKEN = re.compile(r"\.\s*permit\s*\(\s*\)")
_GATE_BUILT = re.compile(r"(?<!class )\bPrivacyGate\s*\(|::\s*PrivacyGate\b")
_LEARNING = re.compile(r"\bOPT_LEARNING\b|\bsetOption\w*\s*\([^)]*\bAndroidLearning\b")
_LEARNING_OWNERS = ("core/MsimeEngine", "ime/EngineConfigurator")
_LOGS = re.compile(r"\bandroid\.util\.(?:Log\b|\*)|\bdata\.diagnostics\b|\bDiagnosticLog\b")
_OUTSIDE = "<顶层>"
_ENGINE_ROOT = "engine/src/"
_ENGINE_GATE = "engine/include/msime/types/learning_permit.h"
_ENGINE_COMMIT = re.compile(r"(?:\b(?:user_?|phrases_?|journal_?)\s*(?:\.|->)|\b(?:words|phrases)\(\)\s*\.)\s*commit\s*\(")
_ENGINE_OWN_COMMIT = re.compile(r"(?<![\w.:>])commit\s*\(")
_ENGINE_OWNERS = "engine/src/learning/"
_ENGINE_MEMBER = re.compile(r"^[ \t]+(?:std::optional<\s*)?(?:const\s+)?(?:msime::)?LearningPermit\b\s*>?\s*[&*]?\s*\w+\s*;", re.M)
_ENGINE_FUNCTION = re.compile(r"^(?!namespace\b|using\b|template\b|struct\b|class\b|enum\b|extern\b)\w[^;=(){}]*?\b([\w:~]+)\(", re.M)
_ENGINE_ANONYMOUS = re.compile(r"\bnamespace\s*\{")
_ENGINE_PERMIT = re.compile(r"\bconst\s+LearningPermit\s*&")
_ENGINE_WHEN = re.compile(r"\bLearningPermit::when\s*\(")
_HOW = ("写用户输入的方法收一个 privacy.RecordPermit 参数，调用方从 PrivacyGate.permit() 拿；"
        "写的不是用户在输入框里打的东西，就在 %s 的 [[exempt]] 里登记并写明理由" % CONTRACT)


def _closing(text, start):
    opening = text[start]
    closing = {"(": ")", "{": "}", "[": "]"}[opening]
    depth = 0
    for index in range(start, len(text)):
        if text[index] == opening:
            depth += 1
        elif text[index] == closing:
            depth -= 1
            if not depth:
                return index
    return len(text) - 1


def _indent(text, offset):
    line = text[text.rfind("\n", 0, offset) + 1:offset]
    return len(line) - len(line.lstrip())


def _expression_end(text, start, indent):
    index = start
    while index < len(text):
        char = text[index]
        if char in "([{":
            index = _closing(text, index)
        elif char in ")]}":
            return index
        elif char == "\n":
            following = re.compile(r"\s*").match(text, index).end()
            continues = _indent(text, following) > indent or text.startswith((".", "?.", "?:", "&&", "||"), following)
            if not continues and text[start:index].strip():
                return index
        index += 1
    return len(text)


class Function:
    def __init__(self, name, private, parameters, start, body, end):
        self.name, self.private, self.parameters = name, private, parameters
        self.start, self.body, self.end = start, body, end


def functions(text):
    found = []
    for match in _FUN.finditer(text):
        opening = match.end() - 1
        closing = _closing(text, opening)
        index = closing + 1
        while index < len(text) and text[index] not in "{=}\n":
            index = _closing(text, index) + 1 if text[index] in "([" else index + 1
        if index < len(text) and text[index] == "\n":
            following = re.compile(r"\s*").match(text, index).end()
            if text.startswith(("{", "="), following):
                index = following
        if index >= len(text) or text[index] not in "{=":
            continue
        indent = _indent(text, match.start())
        end = _closing(text, index) if text[index] == "{" else _expression_end(text, index + 1, indent)
        modifiers = text[text.rfind("\n", 0, match.start()) + 1:match.start()]
        found.append(Function(match.group(2), bool(re.search(r"\bprivate\b", modifiers)),
                              text[opening:closing + 1], match.start(), index, end))
    return found


def _permitted(function):
    return bool(_PERMIT_PARAMETER.search(function.parameters))


def _without(text, function, others):
    body = text[function.body:function.end + 1]
    for other in others:
        if other is not function and function.body < other.start and other.end <= function.end and not other.private:
            body = body.replace(text[other.start:other.end + 1], "")
    return body


def writers(text, spreading):
    text = _IMPORT.sub("", text)
    primitives = [re.compile(p) for p in _PRIMITIVES]
    if spreading:
        names = "|".join(map(re.escape, spreading))
        primitives.append(re.compile(r"(?:\.\s*|::)(?:%s)\b" % names))
    declared = functions(text)
    bodies = {f: _without(text, f, declared) for f in declared}
    writing = {f for f in declared if any(p.search(bodies[f]) for p in primitives)}
    while True:
        names = {f.name for f in writing if not _permitted(f)}
        if not names:
            break
        calls = re.compile(r"(?:(?<![\w.])|\bthis\.|::)(?:%s)\b(?=\s*[({]|(?<=::\w)|\s*[,)])"
                           % "|".join(map(re.escape, names)))
        more = {f for f in declared if f not in writing and calls.search(bodies[f])}
        if not more:
            break
        writing |= more
    outside = text
    for function in sorted(declared, key=lambda f: -f.start):
        outside = outside[:function.start] + outside[function.end + 1:]
    hidden = [f.name for f in writing if f.private and not _permitted(f)]
    if hidden:
        names = "|".join(map(re.escape, hidden))
        primitives.append(re.compile(r"(?:(?<![\w.])(?<!fun )(?:%s)\b\s*[({]|::\s*(?:%s)\b)" % (names, names)))
    loose = [p for p in primitives if p.search(outside)]
    return [f for f in declared if f in writing], bool(loose)


def outside_functions(text):
    for function in sorted(functions(text), key=lambda f: -f.start):
        text = text[:function.start] + text[function.end + 1:]
    return text


def unchecked(text):
    found = []
    for function in functions(text):
        body = text[function.body:function.end + 1]
        for name in _PERMIT_NAME.findall(function.parameters):
            if not re.search(r"\b%s\.current\b|[(,]\s*(?:\w+\s*=\s*)?%s\s*[,)]" % (name, name), body):
                found.append(function)
                break
    return found


def engine_writers(text, owner=False):
    hidden = [(m.start(), _closing(text, m.end() - 1)) for m in _ENGINE_ANONYMOUS.finditer(text)]
    found = []
    for match in _ENGINE_FUNCTION.finditer(text):
        opening = match.end() - 1
        closing = _closing(text, opening)
        body = text.find("{", closing)
        if body < 0 or ";" in text[closing:body]:
            continue
        private = text.startswith("static ", match.start()) or any(a < match.start() < b for a, b in hidden)
        found.append(Function(match.group(1), private, text[opening:closing + 1], match.start(), body,
                              _closing(text, body)))
    commits = [_ENGINE_COMMIT, _ENGINE_OWN_COMMIT] if owner else [_ENGINE_COMMIT]
    writing = [f for f in found if any(c.search(text, f.body, f.end) for c in commits)]
    while True:
        names = {f.name for f in writing if f.private}
        if not names:
            break
        calls = re.compile(r"(?<![\w.:>])(?:%s)\s*\(" % "|".join(map(re.escape, names)))
        more = [f for f in found if f not in writing and calls.search(text, f.body, f.end)]
        if not more:
            break
        writing += more
    return sorted(writing, key=lambda f: f.start)


def _check_engine(path, raw, allowed, report):
    text = source.code_only(raw)
    seen = Counter()
    for function in engine_writers(text, path.startswith(_ENGINE_OWNERS)):
        if function.private or _ENGINE_PERMIT.search(function.parameters):
            continue
        seen[function.name] += 1
        if seen[function.name] > allowed[function.name]:
            report.add("privacy", path, "%s 写用户数据，却不要许可" % function.name,
                       "自动学习的写方法收 const LearningPermit &；使用者点名要做的动作，在 %s 的 [[exempt]] 里登记"
                       % CONTRACT, source.line_of(text, function.start))
    for match in _ENGINE_WHEN.finditer(text):
        argument = text[match.end():_closing(text, match.end() - 1)]
        if "learning_enabled" not in argument:
            report.add("privacy", path, "LearningPermit::when 的实参不是学习开关", "传 options.learning_enabled",
                       source.line_of(text, match.start()))
    return seen


def _exempt(contract):
    return {entry["file"]: Counter(entry["functions"]) for entry in contract.get("exempt", [])}


def _reachable(layout, package):
    uses = {name: set(allowed) for name, allowed in layout.packages.items()}
    for entry in layout.legacy.get("dependency", []):
        uses.setdefault(layout.area(entry["file"]), set()).add(entry["uses"])
    seen, pending = set(), [package]
    while pending:
        name = pending.pop()
        if name not in seen:
            seen.add(name)
            pending.extend(uses.get(name, ()))
    return seen


def _whole_packages(layout, contract, report):
    granted = set()
    for entry in contract.get("exempt_package", []):
        package = entry.get("package", "")
        if package not in layout.never_receives_typed_input:
            report.add("privacy", CONTRACT, "%s 不在 android.never_receives_typed_input 里，不能整包登记" % package,
                       "按函数登记；确认这个包收不到当前输入框里新打的内容，才单独开闸门 PR 把它加进 contracts/boundaries.toml 的名单")
        elif "ime" in _reachable(layout, package):
            report.add("privacy", CONTRACT, "%s 能引用 ime，拿得到输入框内容，整包登记作废" % package,
                       "删掉这条 exempt_package，按函数登记")
        elif not entry.get("why", "").strip():
            report.add("privacy", CONTRACT, "exempt_package 的 %s 没写理由" % package,
                       "在 why 里写明为什么这个包写的不是用户打的东西")
        else:
            granted.add(package)
    return granted


class _Registrations:
    def __init__(self, repo, layout, current, base):
        self.current, self.earlier, self.touched, self.table_changed = current, {}, set(), False
        if not base:
            return
        try:
            comparison = Comparison(repo, base)
            changes = comparison.changes()
        except (GitError, OSError):
            return
        before = comparison.before(CONTRACT)
        self.earlier = _exempt(tomllib.loads(before)) if before else {}
        paths = {path for _, old, new in changes for path in (old, new)}
        self.table_changed = CONTRACT in paths
        self.touched = {layout.android_file(p) for p in paths} | {p[:-len(".cpp")] for p in paths if p.endswith(".cpp")}

    def overdue(self, key, name, unused):
        if not (self.table_changed or key in self.touched):
            return 0
        added = max(0, self.current[key][name] - self.earlier.get(key, Counter())[name])
        return max(0, unused - added)

    def judge(self, key, seen, report, problem="exempt 多登记了 %s 的 %s（多 %d 条）"):
        for name, unused in sorted((self.current.get(key, Counter()) - seen).items()):
            overdue = self.overdue(key, name, unused)
            if overdue:
                report.add("privacy", CONTRACT, problem % (key, name, overdue),
                           "它现在不写盘、或已经要许可了，删掉这一条")
            if unused > overdue:
                report.note("%s 的 exempt 还没用到：%s 的 %s（%d 条）。先登记的等下一步用到，用不上就删掉"
                            % (CONTRACT, key, name, unused - overdue))


def check(repo, layout, files, report, base=None):
    keys = {path: layout.android_file(path) for path in files}
    if not any(repo.exists("%s/%s.kt" % (root, GATE)) for root in layout.android_roots):
        return
    if not repo.exists(CONTRACT):
        report.add("privacy", CONTRACT, "写盘方法的登记表不存在", "从版本库恢复它")
        return
    contract = tomllib.loads(repo.text(CONTRACT))
    exempt = _exempt(contract)
    registrations = _Registrations(repo, layout, exempt, base)
    spreading = contract.get("spreading", [])
    gates = contract.get("gates", [])
    holders = contract.get("holders", [])
    deferred = set(contract.get("deferred", []))
    whole = _whole_packages(layout, contract, report)
    engine = repo.exists(_ENGINE_GATE)
    for path, key in keys.items():
        if engine and path.startswith(_ENGINE_ROOT) and path.endswith(".cpp"):
            inner = path[:-len(".cpp")]
            allowed = exempt.get(inner, Counter())
            registrations.judge(inner, _check_engine(path, repo.text(path), allowed, report), report)
        if engine and path.startswith("engine/") and path.endswith((".cpp", ".h")):
            code = source.code_only(repo.text(path))
            member = _ENGINE_MEMBER.search(code)
            if member:
                report.add("privacy", path, "把 LearningPermit 存成成员：关掉学习它还在",
                           "写的时候现取 LearningPermit::when(options.learning_enabled)", source.line_of(code, member.start()))
        if key is None or not path.endswith(".kt"):
            continue
        text = source.code_only(repo.text(path))
        covered = layout.area(key) in whole
        if covered and key in exempt:
            report.note("%s 整包已登记，%s 的 exempt 条目可以删了" % (layout.area(key), key))
        logged = _LOGS.search(text) if covered else None
        if logged:
            report.add("privacy", path, "整包登记的 %s 包用了日志（%s）" % (layout.area(key), logged.group()),
                       "删掉，把失败交给调用方记。整包登记的包不逐个过目写盘函数，旧剪贴板、旧用户词或密钥写进日志后会随"
                       "使用者导出的日志带出去，没有别的检查会拦", source.line_of(text, logged.start()))
        seen = _check_writers(path, key, text, exempt.get(key, Counter()), spreading, None if covered else report)
        registrations.judge(key, seen, report)
        for pattern, allowed, problem, fix in (
            (_GATE_BUILT, gates, "另建一个 PrivacyGate：它没见过当前输入框，一律发许可",
             "用服务手里的那一个；确实要自己跟踪输入框的，登记到 %s 的 gates" % CONTRACT),
            (_PERMIT_KEPT, holders, "把许可存成属性：换了输入框它还在",
             "写的时候现拿 PrivacyGate.permit()；许可要跟着数据走的，登记到 %s 的 holders" % CONTRACT),
            (_LEARNING, _LEARNING_OWNERS, "绕过许可直接碰学习开关", "调用 ime 的 MsimeEngine.allowLearning(permit, wanted)"),
        ):
            match = pattern.search(text)
            if match and key not in allowed and not key.startswith("privacy/"):
                report.add("privacy", path, problem, fix, source.line_of(text, match.start()))
        if key.startswith("privacy/"):
            continue
        if key not in holders and _PERMIT_TAKEN.search(outside_functions(text)):
            report.add("privacy", path, "在方法之外取许可：这是把它存成属性", "写的时候在方法里现拿 PrivacyGate.permit()")
        for function in unchecked(text):
            if "%s#%s" % (key, function.name) not in deferred:
                report.add("privacy", path, "%s 收了 RecordPermit，却既不核对也不往下传" % function.name,
                           "写之前看 permit.current；收下时已经核对过、晚些才写的，登记到 %s 的 deferred" % CONTRACT,
                           source.line_of(text, function.start))
    present = set(keys.values()) | {path[:-len(".cpp")] for path in files if path.endswith(".cpp")}
    if len(files) >= len(repo.files()):
        for key in sorted(set(exempt) - present):
            registrations.judge(key, Counter(), report, "exempt 登记了不存在的文件 %s 的 %s（%d 条）")


def _check_writers(path, key, text, allowed, spreading, report):
    declared, loose = writers(text, spreading)
    unpermitted = [f for f in declared if not f.private and not _permitted(f)]
    seen = Counter()
    for function in unpermitted:
        seen[function.name] += 1
        if report and seen[function.name] > allowed[function.name]:
            report.add("privacy", path, "%s 会写盘，却不要许可" % function.name, _HOW,
                       source.line_of(_IMPORT.sub("", text), function.start))
    if loose:
        seen[_OUTSIDE] = 1
        if report and not allowed[_OUTSIDE]:
            report.add("privacy", path, "方法之外的代码在写盘", "把写入放进一个方法。" + _HOW)
    return seen
