"""文档登记它管哪些代码；行为很可能变了而规格没改时，PR 正文要写「文档：不需要，理由」。"""
import argparse
import os
import re
import subprocess
import sys
from pathlib import Path

import context_behaviour as behaviour
from context_tree import BINARY_SUFFIXES, CONFIG_PATH, Tree, glob, load_config

LINE = re.compile(r'^管辖代码[:：](.*)$', re.MULTILINE)
NOTHING_YET = '尚无实现'
WAIVER = re.compile(r'^[ \t>*-]*文档[:：][ \t]*不需要[ \t]*[，,。；;：:（(]?(.*)$', re.MULTILINE)
CITATION = re.compile(r'([A-Za-z0-9_.][\w./-]*\.md)[`\]) \t]*〈([^〈〉]+)〉')
EMPTY_REASONS = {'不需要', '不用改', '没有影响', '不影响规格', 'none'}
SHORTEST_REASON = 4
HEADING = re.compile(r'^#{1,6}[ \t]+(?:[\d.]+[ \t]+)?(.+?)[ \t]*$', re.MULTILINE)
OTHER_REASON = '「文档：不需要，<这次改动为什么不影响规格>」'
COMMENT = re.compile(r'<!--.*?-->', re.DOTALL)


def registration(text):
    """返回登记的通配列表；没有登记行返回 None；写明尚无实现返回空列表。"""
    match = LINE.search(text)
    if not match:
        return None
    patterns = re.findall(r'`([^`]+)`', match.group(1))
    if patterns:
        return patterns
    return [] if NOTHING_YET in match.group(1) else None


def required_documents(tree, settings):
    return sorted({name for pattern in settings.get('required', []) for name in tree.matching(pattern)})


def registry_problems(tree, settings):
    """返回 [(路径, 行号, 写法, 问题)]。"""
    problems = []
    for path in required_documents(tree, settings):
        text = tree.text(path)
        patterns = registration(text)
        if patterns is None:
            problems.append((path, 1, '管辖代码',
                             f'没有登记管哪些代码。加一行「管辖代码：`目录/`、`文件`」；还没有代码写「管辖代码：{NOTHING_YET}」'))
            continue
        line = text.count('\n', 0, LINE.search(text).start()) + 1
        for pattern in patterns:
            if not tree.matching(pattern):
                problems.append((path, line, pattern, f'登记的 {pattern} 匹配不到任何文件'))
    return problems


def citation_problems(tree, reasons):
    """理由里点了规格的某一节时，那份文件和那一节要在。"""
    problems = []
    for reason in reasons:
        for path, heading in CITATION.findall(reason):
            if path not in tree.file_set:
                problems.append(f'理由里点名的 {path} 不存在')
            elif heading.strip() not in HEADING.findall(tree.text(path)):
                problems.append(f'理由里点名的 {path} 没有〈{heading}〉这一节')
    return problems


def is_reason(text):
    word = text.strip().strip('。.，,；;（）()！! ')
    return (len(word) >= SHORTEST_REASON and word.lower() not in EMPTY_REASONS
            and not (word.startswith('<') and word.endswith('>')))


def specification_lines(tree, path, text):
    """逐行给出 (行号, 行, 所在表格的默认列内容)；HTML 注释（声明、快照标记）不算规格写的话。"""
    text = COMMENT.sub(lambda found: '\n' * found[0].count('\n'), text)
    column = None
    for number, line in enumerate(text.split('\n'), 1):
        cells = [cell.strip() for cell in line.strip().strip('|').split('|')] if line.startswith('|') else []
        if not cells:
            column = None
        elif column is None:
            column = next((index for index, cell in enumerate(cells) if behaviour.DEFAULT_HEADING in cell), -1)
        yield number, line, cells[column] if cells and 0 <= column < len(cells) else None


def stale_specifications(tree, documents, contents, settings, read_before):
    """返回规格里过期或缺失的地方，每处一行。"""
    before, after = behaviour.settings_in(contents, settings.get('settings', []))
    texts = settings.get('strings', []) + settings.get('settings', [])

    def remaining():
        return [item for path in tree.files if behaviour.matches(path, texts)
                for item in behaviour.texts_in(path, tree.text(path))]

    lost = behaviour.lost_texts(contents, texts, remaining)
    added = sorted((after.keys() - before.keys()) & behaviour.shown_to_users(after, settings.get('internal', ())))
    written = set()
    found = []
    for path in documents:
        old_lines = set(read_before(path).split('\n'))
        sections = behaviour.sections_of(tree.text(path))
        for number, line, default_cell in specification_lines(tree, path, tree.text(path)):
            written.update(key for key in added if behaviour.mentions(line, key, sections))
            if line not in old_lines:
                continue
            for text in sorted(lost & behaviour.quoted(line)):
                found.append(f'  {path}:{number} 引用了界面文字「{text}」，代码里已经没有这句')
            for key in sorted(before):
                if not behaviour.mentions(line, key, sections):
                    continue
                if key not in after:
                    found.append(f'  {path}:{number} 写着设置 {key}，它已经删掉')
                    continue
                stale = behaviour.stale_value(before[key], after[key], line, default_cell)
                if stale:
                    found.append(f'  {path}:{number} 写着设置 {key} 的旧{stale}')
    found += [f'  新增的设置 {key} 没有任何规格写到' for key in added if key not in written]
    return found


def verdict(stale, tree, body):
    if not stale:
        return []
    written = [reason.strip() for reason in WAIVER.findall(COMMENT.sub('', body.replace('\r\n', '\n')))]
    reasons = [reason for reason in written if is_reason(reason)]
    if reasons:
        return citation_problems(tree, reasons)
    empty = '\n写了「文档：不需要」但后面不是理由，要说清为什么规格不用改。' if written else ''
    return ['这次改动会让规格过期或缺一块：\n' + '\n'.join(stale) + empty +
            f'\n改法二选一：改上面指出的规格；或在 PR 正文单独写一行{OTHER_REASON}']


def git(root, *arguments):
    result = subprocess.run(['git', '-C', str(root), '-c', 'core.quotepath=off', *arguments],
                            capture_output=True, check=True)
    return result.stdout.decode('utf-8', errors='replace')


def comparison(root, base):
    """返回 (改动过的路径含改名前后两端, 比较起点)。"""
    start = git(root, 'merge-base', base, 'HEAD').strip()
    fields = git(root, 'diff', '--name-status', '--find-renames', '-z', start).split('\0')
    changed, index = set(), 0
    while index < len(fields) - 1:
        count = 2 if fields[index][0] in 'RC' else 1
        changed.update(fields[index + 1:index + 1 + count])
        index += count + 1
    changed.update(filter(None, git(root, 'ls-files', '-z', '--others', '--exclude-standard').split('\0')))
    return changed, start


def read_at(root, revision, path):
    try:
        return git(root, 'show', f'{revision}:{path}').replace('\r\n', '\n')
    except subprocess.CalledProcessError:
        return ''


def coupling_problems(root, settings, base, body, title):
    tree = Tree(root)
    changed, start = comparison(root, base)
    contents = [(path, read_at(root, start, path), tree.text(path) if path in tree.file_set else '')
                for path in sorted(changed) if not path.endswith(BINARY_SUFFIXES)]
    stale = stale_specifications(tree, required_documents(tree, settings), contents, settings.get('behaviour', {}),
                                 lambda path: read_at(root, start, path))
    return verdict(stale, tree, body)


def main(arguments):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('repository', type=Path)
    parser.add_argument('--base', required=True, help='目标分支的引用')
    parser.add_argument('--body-file', help='PR 正文；不给时读环境变量 PR_BODY')
    parser.add_argument('--title', default=os.environ.get('PR_TITLE', ''), help='PR 标题，决定改动类型')
    options = parser.parse_args(arguments)
    config = load_config(Tree(options.repository))
    if not config or 'coupling' not in config:
        print(f'{CONFIG_PATH} 没有 [coupling]，跳过')
        return 0
    body = (Path(options.body_file).read_text(encoding='utf-8') if options.body_file
            else os.environ.get('PR_BODY', ''))
    problems = coupling_problems(options.repository, config['coupling'], options.base, body, options.title)
    for problem in problems:
        print(problem, file=sys.stderr)
    return 1 if problems else 0


if __name__ == '__main__':
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding='utf-8', errors='replace')
    sys.exit(main(sys.argv[1:]))
