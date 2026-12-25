"""存量基线：登记过的违规只打印，新增或变大的失败，修好或变小后提示删改条目；PR 里基线不许比目标分支宽。"""
import json
from typing import NamedTuple

DEFAULT_PATH = '.github/context-baseline.json'
RELAX_LABEL = 'context-baseline-relax'
TARGETED = ('link', 'skill-field', 'fact')
REGISTRABLE = ('size', *TARGETED, 'skill-name', 'skill-copy', 'note-status', 'claude-import', 'skill-pointer')


class Violation(NamedTuple):
    kind: str
    file: str
    message: str
    target: str = ''
    size: int = 0
    shadowed: bool = False
    line: int = 0

    @property
    def key(self):
        return self.kind, self.file, self.target


def describe(key):
    return ' '.join(filter(None, key))


def entry_error(entry, path):
    if not isinstance(entry, dict):
        return '每一条要是一个对象'
    kind = entry.get('kind')
    if kind == 'entry':
        return '链到组织 AGENTS.md 这一条不能登记，删掉它，在根 AGENTS.md 加上那一行'
    if kind not in REGISTRABLE:
        return f'不认识的种类 {kind!r}，可用：{"、".join(REGISTRABLE)}'
    for field in ('file', 'reason', *(('target',) if kind in TARGETED else ())):
        if not isinstance(entry.get(field), str) or not entry[field].strip():
            return f'{kind} 条目缺少 {field}' + ('（理由）' if field == 'reason' else '')
    if kind == 'size' and type(entry.get('max_bytes')) is not int:
        return f'size 条目 {entry["file"]} 缺少整数 max_bytes'
    return None


def load(path):
    """返回 ({键: 条目}, [基线本身的问题])。"""
    try:
        violations = json.loads(path.read_text(encoding='utf-8-sig'))['violations']
        if not isinstance(violations, list):
            raise TypeError('violations 要是数组')
    except (ValueError, KeyError, TypeError) as error:
        return {}, [f'{path.name}：读不懂，应为 {DEFAULT_PATH} 格式 {{"violations": [...]}}（{error!r}）']
    entries, problems = {}, []
    for entry in violations:
        error = entry_error(entry, path)
        if error:
            problems.append(f'{path.name}：{error}')
            continue
        key = entry['kind'], entry['file'], entry.get('target', '') if entry['kind'] in TARGETED else ''
        if key in entries:
            problems.append(f'{path.name}：{describe(key)} 重复登记，留一条')
        entries[key] = entry
    return entries, problems


def evaluate(violations, entries):
    """返回 (不通过的行, 存量的行, 提示改基线的行)。"""
    failures, known, hints = [], [], []
    for violation in violations:
        entry = entries.get(violation.key)
        if entry is None:
            failures.append(violation.message)
            continue
        if violation.kind == 'size' and violation.size > entry['max_bytes']:
            failures.append(f'{violation.message}。超过登记的上限 {entry["max_bytes"]}')
            continue
        known.append(f'存量（{entry["reason"]}）：{violation.message}')
        if violation.kind == 'size' and violation.size < entry['max_bytes']:
            hints.append(f'提示：{violation.file} 现在合计 {violation.size} 字节，低于登记的 {entry["max_bytes"]}。'
                         f'请在基线里把上限调低到 {violation.size}')
    present = {violation.key for violation in violations}
    hints.extend(f'提示：{describe(key)}：基线里登记的违规已经不在。请把这条删掉' for key in entries if key not in present)
    return failures, known, hints


def loosened(entries, target):
    """`entries` 相对目标分支的 `target` 放宽了哪些地方。"""
    lines = []
    for key, entry in entries.items():
        before = target.get(key)
        if before is None:
            lines.append(f'基线放宽：新增条目 {describe(key)}')
        elif entry['kind'] == 'size' and entry['max_bytes'] > before['max_bytes']:
            lines.append(f'基线放宽：{describe(key)} 的上限从 {before["max_bytes"]} 调到 {entry["max_bytes"]}')
    return lines


def generate(violations, reason):
    entries = {}
    for violation in violations:
        if violation.kind not in REGISTRABLE:
            continue
        entry = {'kind': violation.kind, 'file': violation.file}
        if violation.kind in TARGETED:
            entry['target'] = violation.target
        if violation.kind == 'size':
            entry['max_bytes'] = violation.size
        entry['reason'] = reason
        entries[violation.key] = entry
    return {'violations': list(entries.values())}
