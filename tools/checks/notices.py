import os
import re

from checks import gradle

NOTICE = "NOTICE.md"
_SHIPPED = re.compile(r"""^(?!test|androidTest|debug)\w*(?:[iI]mplementation|[rR]untimeOnly|api|Api)\(["']([^:"']+:[^:"']+)""")
_VENDORED_ROOTS = ("engine/", "app/src/main/")
_BUILD = "app/build.gradle.kts"
_ASSETS = "app/src/main/assets/"
_TEXTS = "licenses/"
_MENTION = re.compile(r"`([^`\s]+)`|(?<![\w/.-])(licenses/[\w-]+(?:\.[\w-]+)+)")
_LICENCE_NAME = re.compile(r"(?:LICEN[CS]E|COPYING)(?:[-.][\w.-]*)?$")
_PACKAGED = re.compile(r'''rootProject\.file\("([^"]+)"\)''')


def _mentioned(text):
    found = (first or second for first, second in _MENTION.findall(text))
    return sorted({path for path in found if not path.endswith("/")
                   and (path.startswith(_TEXTS) or _LICENCE_NAME.match(os.path.basename(path)))})


def _licence_files(repo, report, text):
    packaged = set(_PACKAGED.findall(repo.text(_BUILD))) if repo.exists(_BUILD) else set()
    for path in _mentioned(text):
        if not repo.exists(path):
            report.add("notice", NOTICE, "提到的许可文件不存在：%s" % path, "补上文件，或改成实际的路径")
        elif path not in packaged and not path.startswith(_ASSETS):
            report.add("notice", NOTICE, "提到的许可文件没有打进安装包：%s" % path,
                       "在 %s 的许可文件清单里加上它" % _BUILD)
    for path in repo.files():
        if path.startswith(_TEXTS) and path not in packaged:
            report.add("notice", _BUILD, "许可条文没有打进安装包：%s" % path,
                       "在 %s 的许可文件清单里加上它" % _BUILD)


def _named(name, text):
    return re.search(r"(?<![\w.-])%s(?![\w-]|\.\w)" % re.escape(name), text) is not None


def check(repo, report):
    if not repo.exists(NOTICE):
        return
    text = repo.text(NOTICE)
    _licence_files(repo, report, text)
    if repo.exists(gradle.REGISTRY):
        for line in sorted(gradle.registered(repo.text(gradle.REGISTRY))["dependencies"]):
            shipped = _SHIPPED.match(line)
            if shipped and not _named(shipped.group(1), text):
                report.add("notice", NOTICE, "随包依赖没有声明：%s" % shipped.group(1),
                           "在 %s 写上这个坐标、版权与许可" % NOTICE)
    for path in repo.files():
        if not (path.startswith(_VENDORED_ROOTS) and path.endswith("/UPSTREAM.md")):
            continue
        directory = os.path.dirname(path)
        if directory not in text:
            report.add("notice", NOTICE, "带进来的源码没有声明：%s" % directory,
                       "在 %s 写上这个目录、版权与许可" % NOTICE)
