"""仓库用 .github/context.toml 打开的检查：引用、联动登记、规则标注、清单对照。"""
import re

from context_coupling import registry_problems
from context_refs import check_references
from context_tree import glob

MARK = re.compile(r'〔(检查[:：][^〔〕]+|分库检查[:：][^〔〕]+|靠评审)〕')
SECTION = '^## {}[ \t]*$(.*?)(?=^## |\\Z)'


def section(text, heading):
    """返回 (节内容, 起始行号)；找不到返回 None。"""
    match = re.search(SECTION.format(re.escape(heading)), text, re.MULTILINE | re.DOTALL)
    if not match:
        return None
    return match.group(1), text.count('\n', 0, match.start(1)) + 1


def rules(body):
    """逐条给出列表项或表格数据行：(相对行号, 文字)。"""
    entry = None
    table_rows = 0
    for number, line in enumerate(body.split('\n')):
        if re.match(r'(?:[-*]|\d+\.) ', line):
            if entry:
                yield entry
            entry = [number, line]
        elif entry and line.startswith((' ', '\t')):
            entry[1] += ' ' + line.strip()
            continue
        else:
            if entry:
                yield entry
                entry = None
            if line.startswith('|'):
                table_rows += 1
                if table_rows > 2:
                    yield [number, line]
            else:
                table_rows = 0
    if entry:
        yield entry


class Checks:
    """标注里写的检查名要么是仓里的文件，要么作为字符串字面量出现在检查代码里。"""

    def __init__(self, tree, settings):
        self.tree = tree
        source = '\n'.join(tree.text(name) for pattern in settings.get('sources', [])
                           for name in tree.matching(pattern))
        self.literals = set(re.findall(r'[\'"]([\w.-]+)[\'"]', source))

    def exists(self, name):
        return name in self.literals or name in self.tree.file_set or name.rstrip('/') in self.tree.directories


def guard_problems(tree, settings):
    checks = Checks(tree, settings)
    problems = []
    for item in settings.get('documents', []):
        path = item['path']
        for heading in item['sections']:
            found = section(tree.text(path), heading) if path in tree.file_set else None
            if found is None:
                problems.append((path, 1, heading, f'配置里要求标注的〈{heading}〉找不到'))
                continue
            body, start = found
            for offset, text in rules(body):
                line = start + offset
                marks = MARK.findall(text)
                if not marks:
                    problems.append((path, line, text[:40], '这条规则没有标明由谁守。句末写〔检查：名字〕、〔分库检查：名字〕或〔靠评审〕'))
                for mark in marks:
                    if mark == '靠评审' or mark.startswith('分库检查'):
                        continue
                    for name in re.split(r'[、,]', mark[3:]):
                        name = name.strip().strip('`')
                        if not checks.exists(name):
                            problems.append((path, line, name, f'标注的检查 {name} 不存在'))
    return problems


def listed(body, column):
    """表格某一列里反引号中的写法；column 为 None 时取整节所有反引号写法。"""
    if column is None:
        return set(re.findall(r'`([^`\n]+)`', body))
    found = set()
    for _, row in rules(body):
        cells = [cell.strip() for cell in row.strip().strip('|').split('|')]
        if row.startswith('|') and column < len(cells):
            found.update(re.findall(r'`([^`\n]+)`', cells[column]))
    return found


def actual(tree, item):
    if 'directories' in item:
        prefix = item['directories'].rstrip('/') + '/'
        return {name[len(prefix):].split('/')[0] + '/' for name in tree.directories if name.startswith(prefix)}
    if 'literals' in item:
        expression = re.compile(item['literals'])
        return {found for pattern in item['from'] for name in tree.matching(pattern)
                for found in expression.findall(tree.text(name))}
    return {name for pattern in item['files'] for name in tree.matching(pattern)}


def mirror_problems(tree, items):
    """文档里的清单与它的唯一来源逐项对照。"""
    problems = []
    for item in items:
        path, heading = item['path'], item['section']
        found = section(tree.text(path), heading) if path in tree.file_set else None
        if found is None:
            problems.append((path, 1, heading, f'配置里要对照的〈{heading}〉找不到'))
            continue
        body, start = found
        written = {entry.rstrip('/') for entry in listed(body, item.get('column'))}
        excluded = [glob(pattern) for pattern in item.get('except', [])]
        real = {entry.rstrip('/') for entry in actual(tree, item)}
        real = {entry for entry in real if not any(e.match(entry) for e in excluded)}
        for name in sorted(real - written):
            problems.append((path, start, name, f'〈{heading}〉缺 {name}（来源里有）'))
        if item.get('only', True):
            for name in sorted(written - real):
                problems.append((path, start, name, f'〈{heading}〉写着 {name}，来源里没有'))
    return problems


def fact_problems(tree, config, only=None, built=None):
    """返回 [(路径, 行号, 写法, 问题)]。"""
    problems = []
    if 'references' in config:
        problems += [(found.path, found.line, found.target, found.problem)
                     for found in check_references(tree, config['references'], only, built)]
    if 'coupling' in config:
        problems += registry_problems(tree, config['coupling'])
    if 'guards' in config:
        problems += guard_problems(tree, config['guards'])
    if 'mirror' in config:
        problems += mirror_problems(tree, config['mirror'])
    return problems
