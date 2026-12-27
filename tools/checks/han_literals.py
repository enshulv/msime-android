import re
import tomllib

from .scope import GENERATED
from .source import _TOKEN, line_of

ALLOWED = "tools/checks/han_literals.toml"
SOURCES = "app/src/main/"
_HAN = re.compile("[\u3400-\u4dbf\u4e00-\u9fff\U00020000-\U0003ffff]")


def check(repo, files, report):
    if not repo.exists(ALLOWED):
        report.note("跳过汉字字串检查：%s 不存在" % ALLOWED)
        return
    lists = tomllib.loads(repo.text(ALLOWED))
    allowed = {path: count for section in lists.values() for path, count in section.items()}
    for path in files:
        if not path.startswith(SOURCES) or not path.endswith((".kt", ".java")) or path in GENERATED:
            continue
        lines = list(_han_lines(repo.text(path)))
        if len(lines) <= allowed.get(path, 0):
            continue
        report.add("han-literal", "%s:%d" % (path, lines[-1]),
                   "代码里带汉字的字串有 %d 条，放行 %d 条" % (len(lines), allowed.get(path, 0)),
                   "文字写进 res/values 与 res/values-en；键盘内容、标点表、提示词这类本来就是中文的，"
                   "在 %s 里调整条数" % ALLOWED)


def _han_lines(source):
    for match in _TOKEN.finditer(source):
        if match.lastgroup in ("string", "triple") and _HAN.search(match.group()):
            yield line_of(source, match.start())
