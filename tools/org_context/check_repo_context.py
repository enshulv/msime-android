#!/usr/bin/env python3
"""检查一个仓库检出里给编码代理看的上下文：python check_repo_context.py <仓库路径>"""
import argparse
import json
import os
import re
import subprocess
import sys
from pathlib import Path
from urllib.parse import unquote

import context_baseline
from context_baseline import Violation
from context_facts import fact_problems
from context_tree import Tree, load_config

LINK_LINE = ('组织级约定和跨仓边界见 [组织 AGENTS.md](https://github.com/metasequoiaime/.github/blob/main/AGENTS.md)；'
             '本仓规则可以补充或加严组织规则，不能放宽。')
ORGANIZATION_LINK = re.compile(r'github\.com/metasequoiaime/\.github/blob/[^/\s)]+/AGENTS\.md(?![\w.-])', re.IGNORECASE)
SIZE_LIMIT = 32 * 1024
THIRD_PARTY = {'.git', 'vendor', 'third_party', 'node_modules'}
STATUS_VALUES = {
    'proposed': ('proposed', '提议'),
    'implemented': ('implemented', '现行', '已实现'),
    'rejected': ('rejected', '已否决'),
    'superseded': ('superseded', '已被取代'),
}
STATUS_LINE = re.compile(r'^(?:\*\*)?(?:状态|Status)(?:\*\*)?\s*[:：](?:\*\*)?(.*)$')
HIDDEN_MARKDOWN = re.compile(r'<!--.*?-->|^ {0,3}(`{3,}|~{3,}).*?(?:^ {0,3}\1[`~]*[ \t]*$|\Z)|(?<!`)(`+)(?!`).+?(?<!`)\2(?!`)',
                             re.DOTALL | re.MULTILINE)
INLINE_LINK = re.compile(r'\]\(\s*(<[^<>\n]*>|(?:[^()\s]|\([^()\s]*\))+)(?:\s+(?:"[^"\n]*"|\'[^\'\n]*\'))?\s*\)')
REFERENCE_LINK = re.compile(r'^ {0,3}\[[^\]^\n][^\]\n]*\]:[ \t]*(<[^<>\n]*>|\S+)', re.MULTILINE)
IMPORT = re.compile(r'(?<![\w`@])@((?:\.{1,2}/)*AGENTS\.md)(?![\w/-])')


def links_to_org_agents(text):
    return bool(ORGANIZATION_LINK.search(text))


def violation(kind, path, problem, remedy, **details):
    return Violation(kind, path, f'{path}：{problem}。改法：{remedy}', **details)


def read(path):
    return path.read_bytes().decode('utf-8-sig', errors='replace').replace('\r\n', '\n')


class Checkout:
    def __init__(self, root):
        self.root = root
        self._names = {}
        modules = root / '.gitmodules'
        self.submodules = [tuple(path.strip().split('/')) for path in
                           re.findall(r'^\s*path\s*=\s*(.+)$', read(modules), re.MULTILINE)] if modules.is_file() else []
        self.files = sorted(path for path in self._listed() if not self.third_party(path.split('/'))
                            and (root / path).is_file())

    def _listed(self):
        result = subprocess.run(['git', '-C', str(self.root), 'ls-files', '-z', '--cached', '--others',
                                 '--exclude-standard'], capture_output=True, check=False)
        if result.returncode == 0:
            return set(filter(None, result.stdout.decode('utf-8', errors='surrogateescape').split('\0')))
        found = set()
        for directory, subdirectories, names in os.walk(self.root):
            subdirectories[:] = [name for name in subdirectories if name not in THIRD_PARTY]
            found.update((Path(directory) / name).relative_to(self.root).as_posix() for name in names)
        return found

    def third_party(self, parts):
        parts = tuple(parts)
        return bool(THIRD_PARTY.intersection(parts)) or any(parts[:len(m)] == m for m in self.submodules)

    def exists(self, parts):
        current = self.root
        for part in parts:
            if current not in self._names:
                self._names[current] = set(os.listdir(current)) if current.is_dir() else set()
            if part not in self._names[current]:
                return False
            current = current / part
        return True


def entry_problems(checkout):
    entry = checkout.root / 'AGENTS.md'
    if 'AGENTS.md' not in checkout.files:
        return [violation('entry', 'AGENTS.md', '仓库根没有入口文件', f'新建它并写入这一行：{LINK_LINE}')]
    if not links_to_org_agents(read(entry)):
        return [violation('entry', 'AGENTS.md', '没有链到组织 AGENTS.md', f'加上这一行：{LINK_LINE}')]
    return []


def size_problems(checkout):
    sizes = {tuple(path.split('/')[:-1]): len(read(checkout.root / path).encode('utf-8'))
             for path in checkout.files if path.split('/')[-1] == 'AGENTS.md'}
    problems = []
    for directory, own in sorted(sizes.items()):
        chain = [directory[:depth] for depth in range(len(directory) + 1) if directory[:depth] in sizes]
        total = sum(sizes[link] for link in chain)
        if total > SIZE_LIMIT:
            names = ' + '.join('/'.join((*link, 'AGENTS.md')) for link in chain)
            found = violation('size', names, f'合计 {total} 字节，超出 {total - SIZE_LIMIT} 字节（上限 {SIZE_LIMIT}，'
                                             '超出部分代理读不到）', '把细节移到 docs/ 或技能里，这里留链接',
                              size=total, shadowed=total - own > SIZE_LIMIT)
            problems.append(found._replace(file='/'.join((*directory, 'AGENTS.md'))))
    return problems


def link_targets(text):
    visible = HIDDEN_MARKDOWN.sub(' ', text)
    for match in [*INLINE_LINK.finditer(visible), *REFERENCE_LINK.finditer(visible)]:
        yield match.group(1).strip('<>')


def resolve(directory, target):
    """返回目标相对仓根的路径段；不指向本仓文件时返回 None。"""
    if re.match(r'[a-zA-Z][\w+.-]*:|//|#', target) or '…' in target:
        return None
    path = unquote(re.split(r'[#?]', target, maxsplit=1)[0])
    parts = [] if path.startswith('/') else list(directory)
    for part in path.split('/'):
        if part == '..':
            if not parts:
                return None
            parts.pop()
        elif part not in ('', '.'):
            parts.append(part)
    return parts


def sealed_notes(checkout):
    """归档笔记的内容被 manifest.json 里的摘要封住，改链接会破坏封印。"""
    manifest = checkout.root / '.agents' / 'notes' / 'archived' / 'manifest.json'
    if not manifest.is_file():
        return set()
    try:
        return {f'.agents/notes/{name}' for name in json.loads(read(manifest))['files']}
    except (ValueError, KeyError, TypeError):
        return set()


def link_problems(checkout, every_document=False):
    problems = []
    sealed = sealed_notes(checkout)
    for path in checkout.files:
        parts = path.split('/')
        if path in sealed or not path.endswith('.md'):
            continue
        if not (every_document or parts[-1] == 'AGENTS.md' or parts[0] in ('docs', '.agents')):
            continue
        for target in link_targets(read(checkout.root / path)):
            resolved = resolve(parts[:-1], target)
            if resolved is None or checkout.third_party(resolved) or checkout.exists(resolved):
                continue
            problems.append(violation('link', path, f'链接 {target} 指向的文件不存在（区分大小写）',
                                      '改成现在的路径，或删掉这个链接', target=target))
    return problems


def frontmatter(text):
    match = re.match(r'---[ \t]*\n(.*?)\n---[ \t]*(?:\n|$)', text, re.DOTALL)
    if not match:
        return {}
    fields, key = {}, None
    for line in match.group(1).split('\n'):
        header = re.match(r'([\w-]+):(.*)$', line)
        if header:
            key, value = header.group(1), header.group(2).strip()
            fields[key] = '' if re.fullmatch(r'[>|][+-]?', value) else value.strip('"\'')
        elif key and line.startswith((' ', '\t')):
            fields[key] = f'{fields[key]} {line.strip()}'.strip()
    return fields


def points_to(checkout, name):
    copy = checkout.root / '.claude' / 'skills' / name
    source = checkout.root / '.agents' / 'skills' / name
    if not copy.exists() and not copy.is_symlink():
        return True
    if copy.resolve() == source.resolve():
        return True
    entry = copy / 'SKILL.md' if copy.is_dir() else copy
    if not entry.is_file():
        return False
    if entry.resolve() == (source / 'SKILL.md').resolve():
        return True
    return bool(re.search(rf'\.agents/skills/{re.escape(name)}(?![\w-])', read(entry)))


def skill_problems(checkout):
    problems = []
    for path in checkout.files:
        parts = path.split('/')
        if len(parts) != 4 or parts[:2] != ['.agents', 'skills'] or parts[3] != 'SKILL.md':
            continue
        name = parts[2]
        fields = frontmatter(read(checkout.root / path))
        for key in ('name', 'description'):
            if not fields.get(key):
                problems.append(violation('skill-field', path, f'开头的 --- 区块缺少 {key}', f'补上 `{key}:`', target=key))
        if fields.get('name') and fields['name'] != name:
            problems.append(violation('skill-name', path, f'name 是 {fields["name"]}，目录叫 {name}', '两者改成同一个名字'))
        if not points_to(checkout, name):
            problems.append(violation('skill-copy', f'.claude/skills/{name}', f'没有指向 {path}，两份会各改各的',
                                      f'换成指向 ../../.agents/skills/{name} 的符号链接，或正文只写让读 {path}'))
    return problems


def note_status(text):
    for line in text.split('\n')[:8]:
        if line.startswith('## '):
            break
        match = STATUS_LINE.match(line.strip())
        if match:
            return match.group(1).strip().strip('*').strip()
    return None


def note_problems(checkout, states=None):
    problems = []
    for path in checkout.files:
        parts = path.split('/')
        if len(parts) < 4 or parts[:2] != ['.agents', 'notes'] or not path.endswith('.md'):
            continue
        folder = parts[2]
        if states and folder not in states:
            problems.append(violation('note-status', path, f'决策记录放在未知的状态目录 {folder}', f'用 {"、".join(states)}'))
            continue
        if folder not in STATUS_VALUES or parts[-1] == 'README.md':
            continue
        status = note_status(read(checkout.root / path))
        if status is None:
            problems.append(violation('note-status', path, '标题下没有状态行',
                                      f'加一行 `Status: {STATUS_VALUES[folder][0]}`'))
        elif not status.lower().startswith(STATUS_VALUES[folder]):
            problems.append(violation('note-status', path, f'状态行写的是「{status[:30]}」，文件在 {folder}/',
                                      '改状态行，或把文件移到对应的文件夹'))
    return problems


def imports_agents(checkout, path):
    target = checkout.root / path
    if target.resolve().name == 'AGENTS.md':
        return True
    text = read(target)
    directory = path.split('/')[:-1]
    if re.fullmatch(r'(?:\.{1,2}/)*AGENTS\.md\n?', text):
        imports = [text.strip()]
    else:
        imports = IMPORT.findall(HIDDEN_MARKDOWN.sub(' ', text))
    return any(resolved is not None and checkout.exists(resolved)
               for resolved in (resolve(directory, imported) for imported in imports))


def claude_problems(checkout):
    problems = []
    for path in checkout.files:
        parts = path.split('/')
        if parts[-1] != 'CLAUDE.md':
            continue
        sibling = '/'.join((*parts[:-1], 'AGENTS.md'))
        if len(parts) > 1 and parts != ['.claude', 'CLAUDE.md'] and sibling not in checkout.files:
            continue
        if not imports_agents(checkout, path):
            line = '@../AGENTS.md' if parts[0] == '.claude' else '@AGENTS.md'
            problems.append(violation('claude-import', path, '没有导入 AGENTS.md，Claude Code 读不到规矩（普通链接不算导入）',
                                      f'单独写一行 {line}'))
    return problems


def pointer_problems(checkout):
    """仓库要求每个技能都有 .claude 指针，front matter 与正本逐字相同。"""
    problems = []
    skills = {parts[2]: path for path in checkout.files if len(parts := path.split('/')) == 4
              and parts[:2] == ['.agents', 'skills'] and parts[3] == 'SKILL.md'}
    pointers = {parts[2]: path for path in checkout.files if len(parts := path.split('/')) == 4
                and parts[:2] == ['.claude', 'skills'] and parts[3] == 'SKILL.md'}
    for name, path in skills.items():
        target = f'.claude/skills/{name}/SKILL.md'
        if name not in pointers:
            problems.append(violation('skill-pointer', target, f'技能 {name} 没有指针文件',
                                      f'新建它：front matter 照抄 {path}，正文写「读 `{path}` 并照做。」'))
            continue
        here, there = frontmatter(read(checkout.root / target)), frontmatter(read(checkout.root / path))
        for key in ('name', 'description'):
            if not there.get(key) or here.get(key) != there.get(key):
                problems.append(violation('skill-pointer', target, f'{key} 和 {path} 的不一致或缺失',
                                          'front matter 两边逐字相同', target=key))
        if path not in read(checkout.root / target):
            problems.append(violation('skill-pointer', target, f'指针没有指向 {path}', f'正文写「读 `{path}` 并照做。」'))
    for name, path in pointers.items():
        if name not in skills:
            problems.append(violation('skill-pointer', path, f'指针 {name} 没有对应的技能',
                                      f'技能内容写在 .agents/skills/{name}/SKILL.md'))
    return problems


def find_violations(root, entry_required=True, defaults=None, documents=None, built=None):
    checkout = Checkout(Path(root))
    tree = Tree(root)
    config = {**(defaults or {}), **(load_config(tree) or {})}
    violations = entry_problems(checkout) if entry_required else []
    violations += size_problems(checkout)
    violations += link_problems(checkout, config.get('links', {}).get('every_document', False))
    violations += skill_problems(checkout) + note_problems(checkout, config.get('notes', {}).get('states'))
    violations += claude_problems(checkout)
    if config.get('skills', {}).get('pointers') == 'required':
        violations += pointer_problems(checkout)
    violations += [violation('fact', path, f'第 {line} 行 {problem}', '改文档或代码，让两边一致', target=target, line=line)
                   for path, line, target, problem in fact_problems(tree, config, documents, built)]
    return violations


def check_repository(root, built=None):
    """不带基线的结果；超限文件底下更长的链不重复报。"""
    return [found.message for found in find_violations(root, built=built) if not found.shadowed]


def removable(built):
    """已经做出来的声明只提示，不算不通过。"""
    if not built:
        return []
    names = '、'.join(f'{found.path} 的 {found.target}' for found in built[:5])
    return [f'提示：{len(built)} 个「不在本仓」声明的名字仓里已经有了，可以删：{names}' + ('等' if len(built) > 5 else '')]


def write_baseline(root, path, reason):
    violations = find_violations(root)
    generated = context_baseline.generate(violations, reason)
    if generated['violations']:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes((json.dumps(generated, ensure_ascii=False, indent=2) + '\n').encode('utf-8'))
        print(f'写入 {len(generated["violations"])} 条到 {path}')
    else:
        print('没有可登记的违规，不写文件')
    forbidden = [found.message for found in violations if found.kind not in context_baseline.REGISTRABLE]
    for message in forbidden:
        print(f'不能登记，现在就改：{message}')
    return 1 if forbidden else 0


def compare_with_target(entries, target, allow_relax):
    """返回 (不通过的行, 只打印的行)。"""
    if not target.is_file():
        return [], ['提示：目标分支还没有基线文件，按首次接入放行']
    relaxed = context_baseline.loosened(entries, context_baseline.load(target)[0])
    label = context_baseline.RELAX_LABEL
    if allow_relax:
        return [], [f'已放行（本次运行由打 {label} 标签触发，只对当前提交有效）：{line}' for line in relaxed]
    return [f'{line}。改回目标分支的样子；维护者确需放宽时给 PR 打 {label} 标签（已经打过的移掉再打）'
            for line in relaxed], []


def report(root, path, target=None, allow_relax=False):
    if not path.is_file():
        built = []
        problems = check_repository(root, built)
        for line in removable(built):
            print(line)
        for problem in problems:
            print(problem)
        print(f'{len(problems)} 处不通过')
        return 1 if problems else 0
    entries, invalid = context_baseline.load(path)
    built = []
    failures, known, hints = context_baseline.evaluate(find_violations(root, built=built), entries)
    hints = [*hints, *removable(built)]
    notices = []
    if target:
        relaxed, notices = compare_with_target(entries, target, allow_relax)
        failures = [*failures, *relaxed]
    for line in [*known, *hints, *notices, *invalid, *failures]:
        print(line)
    print(f'{len(invalid) + len(failures)} 处不通过，{len(known)} 处存量')
    return 1 if invalid or failures else 0


def main(arguments):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('repository', type=Path)
    parser.add_argument('--baseline', type=Path, help=f'默认是 <仓库路径>/{context_baseline.DEFAULT_PATH}')
    parser.add_argument('--write-baseline', action='store_true', help='按现状生成初始基线，已有文件时拒绝')
    parser.add_argument('--base', type=Path, help='目标分支上的基线文件；文件不存在表示首次接入')
    parser.add_argument('--allow-relax', action='store_true', help='放行相对 --base 的放宽（工作流只在打标签触发的运行里传）')
    parser.add_argument('--reason', help='写进每一条的理由，--write-baseline 必填')
    options = parser.parse_args(arguments)
    if not options.repository.is_dir():
        parser.error(f'不是目录：{options.repository}')
    path = options.baseline or options.repository / context_baseline.DEFAULT_PATH
    if options.write_baseline:
        if not (options.reason or '').strip():
            parser.error('--write-baseline 要带 --reason')
        if path.exists():
            parser.error(f'{path} 已经存在；基线只许手工删改条目')
        return write_baseline(options.repository, path, options.reason)
    if options.baseline and not path.is_file():
        parser.error(f'找不到基线文件 {path}')
    return report(options.repository, path, options.base, options.allow_relax)


if __name__ == '__main__':
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding='utf-8', errors='replace')
    sys.exit(main(sys.argv[1:]))
