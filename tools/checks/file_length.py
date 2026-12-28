from checks import scope, service_wiring, session_wiring

LIMIT = 700
WIRING_LIMIT = 400
_SOURCES = (".c", ".cc", ".cpp", ".h", ".hpp", ".kt", ".java", ".py", ".sh")
_NOT_OURS = ("engine/third_party/",)


def _limit(path):
    wiring = path.startswith(service_wiring.SERVICES) or session_wiring.is_session_path(path)
    return WIRING_LIMIT if wiring else LIMIT


def check(repo, comparison, changes, report):
    for status, old, path in changes:
        if status == "D" or not path.endswith(_SOURCES) or path.startswith(_NOT_OURS) or path in scope.GENERATED:
            continue
        if not repo.exists(path):
            continue
        length = repo.text(path).count("\n")
        limit = _limit(path)
        if length <= limit:
            continue
        before = 0 if status == "A" else (comparison.before(old) or "").count("\n")
        if length > before:
            report.note("%s 超过 %d 行，这次从 %d 行长到 %d 行；看看能不能按职责拆开（只提示，不拦）"
                        % (path, limit, before, length))
