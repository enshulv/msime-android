import re

_VENDOR = re.compile(
    r"-----BEGIN (?:[A-Z]+ )?PRIVATE KEY-----"
    r"|\bAKIA[0-9A-Z]{16}\b"
    r"|\bgh[pousr]_[A-Za-z0-9]{36,}\b"
    r"|\bgithub_pat_[A-Za-z0-9_]{40,}\b"
    r"|\bsk-(?:ant-|proj-)?[A-Za-z0-9_-]{24,}\b"
    r"|\bAIza[0-9A-Za-z_-]{35}\b"
    r"|\bxox[abposr]-[0-9A-Za-z-]{20,}\b"
    r"|\bLTAI[0-9A-Za-z]{12,}\b"
    r"|\bAKID[0-9A-Za-z]{32}\b")
_ASSIGNED = re.compile(
    r"(?i)(?:api[_-]?key|secret(?:[_-]?key)?|access[_-]?key|token|password|passwd)[\"']?\s*[:=]\s*"
    r"[\"']([A-Za-z0-9+/=_.-]{20,})[\"']")
_PLACEHOLDER = re.compile(r"(?i)example|fake|dummy|placeholder|your[_-]|xxxx|0{8}|\.\.\.")
_TEST_PATH = re.compile(r"(^|/)(tests?|androidTest|testdata|golden)/")
_SKIPPED = ("app/src/main/assets/", "app/src/main/res/font/")
_LIMIT = 1 << 20


def check(repo, files, report):
    for path in files:
        if path.startswith(_SKIPPED):
            continue
        data = repo.bytes(path)
        if len(data) > _LIMIT or b"\0" in data:
            continue
        in_tests = bool(_TEST_PATH.search(path))
        for number, line in enumerate(repo.text(path).split("\n"), 1):
            found = [m.group() for m in _VENDOR.finditer(line)]
            if not in_tests:
                found += [m.group(1) for m in _ASSIGNED.finditer(line) if _looks_random(m.group(1))]
            if any(not _PLACEHOLDER.search(value) for value in found):
                report.add("secret", path, "这一行像是提交了密钥",
                           "从代码里拿掉并作废它；密钥由用户在设置里填，经 credentials 模块存取。示例值写成带 EXAMPLE 的占位串",
                           number)


def _looks_random(value):
    return any(c.isdigit() for c in value) and any(c.isalpha() for c in value) and not re.fullmatch(
        r"[a-z0-9]+(?:[_.-][a-z0-9]+)+|[A-Z0-9]+(?:_[A-Z0-9]+)+", value)
