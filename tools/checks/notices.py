import os
import re

from checks import gradle

NOTICE = "NOTICE.md"
_SHIPPED = re.compile(r"""^(?!test|androidTest|debug)\w*(?:[iI]mplementation|[rR]untimeOnly|api|Api)\(["']([^:"']+:[^:"']+)""")
_VENDORED_ROOTS = ("engine/", "app/src/main/")


def _named(name, text):
    return re.search(r"(?<![\w.-])%s(?![\w-]|\.\w)" % re.escape(name), text) is not None


def check(repo, report):
    if not repo.exists(NOTICE):
        return
    text = repo.text(NOTICE)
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
