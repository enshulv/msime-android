"""文档里写到的本仓路径、命令、任务、设置键与标识符必须在仓里找得到。"""
import difflib
import re
from typing import NamedTuple

from context_baseline import DEFAULT_PATH as BASELINE_PATH
from context_names import is_outside_name
from context_tree import BINARY_SUFFIXES, glob

CODE_SUFFIXES = ('kt', 'kts', 'java', 'c', 'cc', 'cpp', 'h', 'hpp', 'inc', 'def', 'py', 'sh', 'toml', 'yml', 'yaml',
                 'gradle', 'rs', 'ts', 'js', 'cs', 'ps1', 'md')
DATA_SUFFIXES = ('txt', 'json', 'db', 'bin', 'dat', 'csv', 'tsv', 'png', 'gguf', 'onnx', *CODE_SUFFIXES)
EXTERNAL_MARK = re.compile(r'<!--\s*不在本仓[:：](.*?)-->', re.DOTALL)
SNAPSHOT_MARK = re.compile(r'<!--\s*仓外快照[:：]\s*[\w./-]+@[0-9a-f]{7,40}\b.*?-->', re.DOTALL)
SPAN = re.compile(r'(?<!`)(`+)(?!`)(.+?)(?<!`)\1(?!`)')
FENCE = re.compile(r'^[ \t]*(`{3,}|~{3,})[ \t]*([\w+-]*)')
SHELL_FENCES = {'', 'sh', 'bash', 'shell', 'console', 'powershell'}
COMMAND_HEADS = ('tools/', 'scripts/', './', 'bash ', 'sh ', 'python ', 'python3 ', 'gradlew')
IDENTIFIER = re.compile(r'[A-Za-z_]\w*')
NAMES = (
    re.compile(r'[A-Z][a-z0-9]+(?:[A-Z][A-Za-z0-9]*)+'),
    re.compile(r'[a-z]+[A-Z][A-Za-z0-9]*'),
    re.compile(r'[a-z][a-z0-9]*(?:_[a-z0-9]+)+'),
    re.compile(r'[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+'),
    re.compile(r'[A-Za-z_]\w*(?:(?:\.|::)[A-Za-z_]\w*)*\([^()]*\)'),
    re.compile(r'[A-Z]\w*(?:\.[A-Za-z_]\w*)+|[A-Za-z_]\w*(?:::[A-Za-z_]\w*)+'),
)
DOTTED_KEY = re.compile(r'[a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+')
GRADLE_TASK = re.compile(r'(?:assemble|test|lint|connected|bundle|install)[A-Z]\w*')
FLAG = re.compile(r'--[A-Za-z][\w-]*')


class Reference(NamedTuple):
    path: str
    line: int
    target: str
    problem: str

    def message(self):
        return f'{self.path}:{self.line}：{self.problem}'


class Index:
    def __init__(self, tree, settings):
        self.tree = tree
        self.basenames = {name.rsplit('/', 1)[-1] for name in tree.files}
        self.top = {name.split('/')[0] for name in tree.files}
        self.tokens = set()
        unread = [glob(pattern) for pattern in settings.get('skip', [])]
        for name in tree.files:
            if (name != BASELINE_PATH and not name.endswith(('.md', *BINARY_SUFFIXES))
                    and not any(expression.match(name) for expression in unread)):
                self.tokens.update(IDENTIFIER.findall(tree.text(name)))
            self.tokens.update(IDENTIFIER.findall(name.rsplit('/', 1)[-1].split('.')[0]))
        self.keys = {key for pattern in settings.get('key_files', []) for name in tree.matching(pattern)
                     for key in re.findall(r'^key\s*=\s*"([^"]+)"', tree.text(name), re.MULTILINE)}
        self.key_prefixes = {key.split('.')[0] for key in self.keys}
        self.gradle = gradle_tasks(tree, settings.get('gradle_files', []))
        self.snapshots = [glob(pattern) for pattern in settings.get('snapshots', ['docs/archive/**'])]

    def has_path(self, target):
        target = target.rstrip('/')
        if target in self.tree.file_set or target in self.tree.directories:
            return True
        if '*' in target:
            expression = glob(target)
            return any(expression.match(name) or expression.match(name.rsplit('/', 1)[-1])
                       for name in (*self.tree.files, *self.tree.directories))
        return any(name.endswith('/' + target) for name in (*self.tree.files, *self.tree.directories))


def gradle_tasks(tree, files):
    text = '\n'.join(tree.text(name) for pattern in files for name in tree.matching(pattern))
    if not text:
        return set()
    variants = {'Debug', 'Release'}
    tasks = set(re.findall(r'register(?:<[^>]*>)?\(\s*"(\w+)"', text))
    for variant in variants:
        tasks.update({f'assemble{variant}', f'bundle{variant}', f'install{variant}', f'lint{variant}',
                      f'test{variant}UnitTest', f'connected{variant}AndroidTest'})
    return tasks


def closest(word, candidates):
    near = [other for other in candidates if abs(len(other) - len(word)) <= max(4, len(word) // 3)
            and (other[:2].lower() == word[:2].lower() or other[-4:] == word[-4:])]
    found = difflib.get_close_matches(word, sorted(near), n=1, cutoff=0.7)
    return found[0] if found else None


def nearest(word, candidates):
    near = closest(word, candidates)
    return f'，最接近的是 {near}' if near else ''


def as_path(span):
    """返回要按路径核对的写法；不是指向本仓的路径时返回 None。"""
    if ' ' in span or '://' in span or span.startswith(('/', '../', '~', '$', '-', '#', '<')):
        return None
    if re.fullmatch(r'\.\w+', span):
        return None
    target = re.sub(r'(?::\d+)+$', '', span.removeprefix('./'))
    target = re.sub(r'<[^<>]*>|\{[^{}]*\}', '*', target)
    target = re.sub(r'(^|/)(?:\.\.\.|…)(?=/|$)', r'\1**', target)
    target = re.sub(r'(^|/)\*\*(/\*\*)+', r'\1**', target).removesuffix('/**')
    if not re.fullmatch(r'[\w.*?@+-]+(?:/[\w.*?@+-]*)*', target) or target.strip('*./') == '':
        return None
    return target


def path_reference(index, span):
    target = as_path(span)
    if target is None:
        return None
    last = target.rstrip('/').rsplit('/', 1)[-1]
    suffix = last.rsplit('.', 1)[-1] if '.' in last else ''
    local = '/' in target and target.split('/')[0] in index.top
    if not local and suffix not in CODE_SUFFIXES:
        return None
    if index.has_path(target) or is_outside_name(target):
        return ''
    return lambda: missing_path(index, span, target, last, suffix)


def missing_path(index, span, target, last, suffix):
    same_stem = sorted(name for name in index.basenames if suffix and name.rsplit('.', 1)[0] == last.rsplit('.', 1)[0])
    near = (same_stem[0] if same_stem else None) or closest(last, index.basenames) or closest(target, index.tree.directories)
    hint = ''
    if near:
        full = next((name for name in index.tree.files if name.rsplit('/', 1)[-1] == near), near)
        hint = f'，最接近的是 {full}'
    elif index.tree.directories:
        parent = target.rsplit('.', 1)[0]
        if parent in index.tree.directories:
            hint = f'，现在是目录 {parent}/'
    stem = target.rsplit('.', 1)[0]
    if stem in index.tree.directories:
        hint = f'，现在是目录 {stem}/'
    return f'路径 {span} 在仓里找不到{hint}'


def name_reference(index, span):
    if (index.keys and DOTTED_KEY.fullmatch(span) and span.split('.')[0] in index.key_prefixes
            and span.rsplit('.', 1)[1] not in DATA_SUFFIXES):
        if span in index.keys:
            return ''
        return lambda: f'设置键 {span} 不在契约里' + nearest(span, index.keys)
    if index.gradle and GRADLE_TASK.fullmatch(span) and span.endswith(('Test', 'Debug', 'Release')):
        return task_reference(index, span)
    if not any(expression.fullmatch(span) for expression in NAMES):
        return None
    missing = [word for word in IDENTIFIER.findall(span.split('(')[0]) if word not in index.tokens]
    if not missing or is_outside_name(span):
        return ''
    return lambda: f'名字 {span} 在代码里找不到' + nearest(missing[0], index.tokens)


def task_reference(index, task):
    name = task.rsplit(':', 1)[-1]
    if name in index.gradle or name in ('build', 'check', 'clean', 'test', 'lint', 'assemble', 'tasks', 'dependencies'):
        return ''
    return lambda: f'Gradle 任务 {task} 不存在' + nearest(name, index.gradle)


def script_text(index, script):
    names = [name for name in index.tree.files if name == script or name.endswith('/' + script)]
    texts = [index.tree.text(name) for name in names]
    for name, text in zip(names, list(texts)):
        directory = name.rsplit('/', 1)[0] if '/' in name else ''
        for other in set(re.findall(r'[\w-]+\.(?:py|sh)\b', text)):
            path = f'{directory}/{other}' if directory else other
            if path in index.tree.file_set and path != name:
                texts.append(index.tree.text(path))
    return '\n'.join(texts)


def command_references(index, command):
    """返回 [(写法, 问题)]，问题为空表示核对通过。"""
    words = command.split('#')[0].split()
    found = []
    while words and words[0] in ('bash', 'sh', 'python', 'python3', 'sudo'):
        words = words[1:]
        while words and words[0].startswith('-'):
            words = words[1:]
    if not words:
        return found
    head = words[0].removeprefix('./')
    if head in ('gradlew', 'gradlew.bat'):
        if not index.gradle:
            return found
        arguments = iter(words[1:])
        for word in arguments:
            if word == '--tests':
                pattern = next(arguments, '').strip('\'"')
                names = [part for part in pattern.split('.') if part[:1].isupper() and '*' not in part]
                found.extend((part, '' if part in index.tokens else (lambda part=part: f'测试类 {part} 在代码里找不到'))
                             for part in names[:1])
            elif re.fullmatch(r'(?::?[\w-]+:)*[a-zA-Z]\w*', word):
                found.append((word, task_reference(index, word)))
        return found
    target = as_path(head)
    if target is None or '/' not in target or target.split('/')[0] not in index.top:
        return found
    if not index.has_path(target):
        return [(head, path_reference(index, head) or (lambda: f'脚本 {head} 在仓里找不到'))]
    found.append((head, ''))
    text = script_text(index, target)
    for flag in FLAG.findall(' '.join(words[1:])):
        found.append((flag, '' if flag in text else (lambda flag=flag: f'{head} 没有参数 {flag}')))
    return found


def document_references(text):
    """逐个产出 (行号, 种类, 写法)；种类是 span 或 command。"""
    fence = None
    hidden = False
    for number, line in enumerate(text.split('\n'), 1):
        opening = FENCE.match(line)
        if opening:
            if fence is None:
                fence = (opening.group(1), opening.group(2))
            elif opening.group(1).startswith(fence[0]):
                fence = None
            continue
        if fence:
            if fence[1] in SHELL_FENCES and line.strip().removeprefix('$ ').startswith(COMMAND_HEADS):
                yield number, 'command', line.strip().removeprefix('$ ')
            continue
        if hidden or '<!--' in line:
            hidden = '-->' not in line.split('<!--')[-1] if '<!--' in line else '-->' not in line
        for match in SPAN.finditer(line):
            span = match.group(2).strip()
            if not span.isascii():
                continue
            if ' ' in span:
                if span.startswith(COMMAND_HEADS):
                    yield number, 'command', span
            else:
                yield number, 'span', span


def outside_code(text):
    """抹掉代码块和行内代码，保留行号：示例里的声明写法不算声明。"""
    text = re.sub(r'^[ \t]*(`{3,}|~{3,}).*?^[ \t]*\1[^\n]*$', lambda block: '\n' * block[0].count('\n'), text,
                  flags=re.MULTILINE | re.DOTALL)
    return SPAN.sub('', re.sub(r'^(?: {4}|\t).*$', '', text, flags=re.MULTILINE))


def external_entries(text):
    entries = {}
    text = outside_code(text)
    for match in EXTERNAL_MARK.finditer(text):
        line = text.count('\n', 0, match.start()) + 1
        for entry in re.split(r'[\s、，,]+', match.group(1).strip()):
            if entry:
                entries[entry.strip('`')] = line
    return entries


def covers(entry, target):
    if entry.endswith('/'):
        return target.startswith(entry)
    return target == entry or bool(glob(entry).fullmatch(target))


def exists(index, entry):
    if '*' in entry and '/' not in entry:
        expression = glob(entry)
        return any(expression.fullmatch(key) for key in index.keys)
    if entry.endswith('/'):
        return entry.rstrip('/') in index.tree.directories
    return index.has_path(entry) or entry in index.tokens or entry in index.keys


def check_document(index, path, text, built):
    if SNAPSHOT_MARK.search(text) and any(expression.match(path) for expression in index.snapshots):
        return []
    external = external_entries(text)
    used = set()
    found = []
    for number, kind, value in document_references(text):
        if kind == 'command':
            results = command_references(index, value)
        else:
            problem = path_reference(index, value)
            if problem is None:
                problem = name_reference(index, value)
            results = [] if problem is None else [(value, problem)]
        for target, problem in results:
            declared = [entry for entry in external if covers(entry, target)]
            used.update(declared)
            if problem and not declared:
                hint = f'。仓外或还没实现的名字，在本文加一行 <!-- 不在本仓：{target} -->'
                found.append(Reference(path, number, target, problem() + hint))
    for entry, line in external.items():
        if entry not in used:
            found.append(Reference(path, line, entry, f'「不在本仓」里的 {entry} 本文没有用到，删掉'))
        elif exists(index, entry):
            stale = Reference(path, line, entry, f'「不在本仓」里的 {entry} 现在仓里有了，从声明里删掉')
            (found if entry.endswith('/') or '*' in entry else built).append(stale)
    return found


def check_references(tree, settings, only=None, built=None):
    """`only` 限定要核对的文档，不给则全部；`built` 收下已经做出来、声明可以删的名字，它们不算问题。"""
    built = [] if built is None else built
    skipped = [glob(pattern) for pattern in settings.get('skip', [])]
    documents = [name for name in tree.files if name.endswith('.md') and (only is None or name in only)
                 and not any(expression.match(name) for expression in skipped)]
    if not documents:
        return []
    index = Index(tree, settings)
    return [found for name in documents for found in check_document(index, name, tree.text(name), built)]
