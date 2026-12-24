import posixpath
import re

from checks import source
from checks.layout import CONTRACT

CODE = (".kt", ".kts", ".java", ".gradle", ".groovy", ".scala", ".c", ".cc", ".cpp", ".cxx", ".h", ".hh", ".hpp",
        ".inc", ".m", ".mm", ".aidl", ".rs", ".py", ".sh", ".js", ".ts", ".bat", ".ps1")
_PACKAGE = re.compile(r"^[ \t]*package[ \t]+([\w.]+)", re.M)


def check(repo, layout, files, report):
    rules = layout.data.get("repo")
    if not rules:
        return
    roots = tuple(root + "/" for root in rules["code_roots"])
    scripts = set(rules["build_scripts"]) | set(rules.get("root_files", []))
    for path in files:
        script = path.endswith((".kts", ".gradle"))
        if path.endswith(CODE) and path not in scripts and (script or not path.startswith(roots)):
            report.add("location", path, "代码文件放在没登记的位置",
                       "放进登记过的根目录：%s；确实要新位置（源码集、Gradle 模块）时单独开 PR 改 %s"
                       % ("、".join(rules["code_roots"]), CONTRACT))
        elif path.endswith((".kt", ".java")):
            _check_package(repo, layout, path, report)


def _check_package(repo, layout, path, report):
    for root in layout.android_source_roots:
        if path.startswith(root + "/"):
            inner = path[len(root) + 1:]
            if not path.startswith(tuple(r + "/" for r in layout.android_roots)):
                report.add("location", path, "产品代码不在包 %s 之下" % layout.package,
                           "放到 %s/%s/<包>/ 下" % (root, layout.package.replace(".", "/")))
                return
            _compare_package(repo, path, inner, report)
            return
    for root in layout.data["repo"].get("test_source_roots", []):
        if path.startswith(root + "/"):
            _compare_package(repo, path, path[len(root) + 1:], report)


def _compare_package(repo, path, inner, report):
    expected = posixpath.dirname(inner).replace("/", ".")
    match = _PACKAGE.search(source.code_only(repo.text(path)))
    declared = match.group(1) if match else ""
    if declared != expected:
        report.add("location", path, "package 是「%s」，目录对应「%s」" % (declared, expected),
                   "两者改成一致；依赖方向和联网检查按目录判断")
