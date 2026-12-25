"""改动会不会让规格写着的东西过期或缺一块：设置键、设置的取值、规格引用的界面文字。"""
import collections
import re
import tomllib

from context_tree import glob

CHINESE_LITERAL = re.compile(r'"(?:\\.|[^"\\\n])*[\u4e00-\u9fff](?:\\.|[^"\\\n])*"')
RESOURCE_TEXT = re.compile(r'<(?:string|item)\b[^>]*>(.*?)</(?:string|item)>', re.DOTALL)
PLACEHOLDER = re.compile(r'\$\{[^}]*\}|\$\w+|%(?:\d\$)?[sd]')
QUOTED = re.compile(r'「([^」\n]+)」|『([^』\n]+)』|“([^”\n]+)”|"([^"\n]+)"|`([^`\n]+)`')
DEFAULT_HEADING = '默认'
OPTION_FIELDS = ('allowed', 'values', 'items')
BOUND_FIELDS = ('min', 'max', 'extra')
SWITCH = {True: ('true', '开', '开启', '打开', '启用'), False: ('false', '关', '关闭', '停用')}


def matches(path, patterns):
    return any(glob(pattern).match(path) for pattern in patterns)


def settings_of(text):
    try:
        data = tomllib.loads(text)
    except tomllib.TOMLDecodeError:
        return {}
    return {item['key']: item for item in data.get('setting', []) if 'key' in item}


def settings_in(contents, patterns):
    """返回 (旧设置, 新设置)，按键合并所有契约文件。"""
    before, after = {}, {}
    for path, old, new in contents:
        if matches(path, patterns):
            before.update(settings_of(old))
            after.update(settings_of(new))
    return before, after


def texts_in(path, text):
    """一个文件里用户能看到的中文：代码里的字面值、资源里的条目、契约里的标题与选项名。"""
    if path.endswith('.toml'):
        found = [value for item in settings_of(text).values()
                 for value in (item.get('title'), *item.get('labels', ())) if isinstance(value, str)]
    elif path.endswith('.xml'):
        found = RESOURCE_TEXT.findall(text)
    else:
        found = [literal[1:-1] for literal in CHINESE_LITERAL.findall(text)]
    return [PLACEHOLDER.sub('%', item) for item in found if re.search(r'[\u4e00-\u9fff]', item)]


def lost_texts(contents, patterns, remaining):
    """改动过的文件里原有、现在整个仓的界面文字里都没有的中文。`remaining()` 给出改后全部界面文字。"""
    before, after = collections.Counter(), collections.Counter()
    for path, old, new in contents:
        if matches(path, patterns):
            before.update(texts_in(path, old))
            after.update(texts_in(path, new))
    candidates = set(before - after)
    return candidates - set(remaining()) if candidates else set()


def quoted(line):
    return {PLACEHOLDER.sub('%', next(filter(None, found))) for found in QUOTED.findall(line)}


SECTION_NAMED = re.compile(r'\[([A-Za-z_]\w*)\]|`([A-Za-z_]\w*)(?:\.\*)?`')
RANGE = re.compile(r'`([A-Za-z_]\w*?)(\d+)`[ \t]*(?:到|至|~|-)[ \t]*`(?:[A-Za-z_]\w*?)??_?(\d+)`')


def written_names(line):
    """一行里反引号写的名字；`名字_<占位>` 按通配，`a_1` 到 `_3` 按区间展开。"""
    spans = re.findall(r'`([^`\n]+)`', line)
    for prefix, first, last in RANGE.findall(line):
        spans += [f'{prefix}{number}' for number in range(int(first), int(last) + 1)]
    return spans


def sections_of(text):
    """文档里点名过的设置节：`[节]`、`` `节` `` 或 `` `节.*` ``。"""
    return {next(filter(None, found)) for found in SECTION_NAMED.findall(text)}


def pattern_of(span):
    """把带占位的写法编成正则；占位之前没有字面名字的写法什么也不算。"""
    parts = re.split(r'<[^<>]*>', span)
    if len(parts) > 1 and not re.search(r'[A-Za-z]', parts[0]):
        return None
    return r'\w+'.join(map(re.escape, parts))


def mentions(line, key, sections=frozenset()):
    """这一行写没写这个设置：全名总算；只写末段时要带下划线，或本文点名过它的节。"""
    section, _, tail = key.rpartition('.')
    if re.search(rf'(?<![\w.]){re.escape(key)}(?![\w.])', line):
        return True
    names = [key, tail] if '_' in tail or section in sections else [key]
    patterns = filter(None, map(pattern_of, written_names(line)))
    return any(re.fullmatch(pattern, name) for pattern in patterns for name in names)


def shown_to_users(settings, internal=()):
    """返回用户看得到的设置键：存进配置的或机密的，除了单列的内部项。"""
    return {key for key, item in settings.items()
            if key not in internal and (item.get('secret') or item.get('storage', key) != '')}


def states(text, value):
    """这段文字里写没写这个取值。"""
    if isinstance(value, bool):
        words = '|'.join(SWITCH[value])
        return bool(re.search(rf'默认(?:{words})|(?<![\u4e00-\u9fff\w])(?:{words})(?![\u4e00-\u9fff\w])', text))
    if value == '' or isinstance(value, (list, dict)):
        return False
    return bool(re.search(rf'(?<![A-Za-z0-9_.]){re.escape(str(value))}(?![A-Za-z0-9_])', text))


def stale_value(old, new, line, default_cell):
    """这一行还写着旧取值时，返回说明。"""
    before, after = old.get('default'), new.get('default')
    if before != after:
        text = line if default_cell is None else default_cell
        if states(text, before) and not (default_cell is None and states(text, f'默认 {after}')):
            return f'默认值 {before}，现在是 {after}'
    for field in OPTION_FIELDS:
        options, now = old.get(field) or [], new.get(field) or []
        if options == now:
            continue
        removed = [item for item in options if item not in now and states(line, item)]
        if removed:
            return f'可选项里的 {"、".join(map(str, removed))}，现在没有了'
        added = [item for item in now if item not in options and not states(line, item)]
        if added and sum(states(line, item) for item in options) >= 2:
            return f'一组可选项，缺了新增的 {"、".join(map(str, added))}'
    for field in BOUND_FIELDS:
        if old.get(field) != new.get(field) and field in old:
            if states(line, old[field]) and not states(line, new.get(field)):
                return f'取值范围 {old[field]}，现在是 {new.get(field)}'
    return None
