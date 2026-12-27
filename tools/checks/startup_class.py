import re
from xml.etree import ElementTree

from checks import source

PROPERTIES = "app/src/test/resources/robolectric.properties"
_MANIFESTS = tuple("app/src/%s/AndroidManifest.xml" % variant for variant in ("main", "debug", "release"))
_NAME = "{http://schemas.android.com/apk/res/android}name"
_APPLICATION = re.compile(r"(?m)^application\s*=\s*(?:[\w.]*\.)?(\w+)")
_FRAMEWORK = "Application"


def _declared(repo):
    for path in _MANIFESTS:
        if repo.exists(path):
            application = ElementTree.fromstring(repo.bytes(path)).find("application")
            name = "" if application is None else application.get(_NAME, "")
            if name:
                yield path, name


def _parent(repo, name):
    declaration = re.compile(r"\bclass\s+%s\s*:\s*(?:[\w.]*\.)?(\w+)\s*\(" % name)
    for path in repo.files():
        if path.startswith("app/src/") and path.endswith(".kt") and "class " + name in repo.text(path):
            found = declaration.search(source.code_only(repo.text(path)))
            if found:
                return found.group(1)
    return None


def check(repo, report):
    named = repo.exists(PROPERTIES) and _APPLICATION.search(repo.text(PROPERTIES))
    if not named:
        return
    declared = list(_declared(repo))
    name, lineage = named.group(1), {named.group(1)}
    while not lineage >= {full.rsplit(".", 1)[-1] for _, full in declared} and name != _FRAMEWORK:
        parent = _parent(repo, name)
        if parent is None or parent in lineage:
            report.add("test-application", PROPERTIES, "沿测试的启动类往上走，认不出 %s 的父类" % name,
                       "在 app/src/ 的 Kotlin 里写成 class %s : 父类(…)，父类写在冒号后第一个" % name)
            return
        name = parent
        lineage.add(name)
    for path, full in declared:
        if full.rsplit(".", 1)[-1] not in lineage:
            report.add("test-application", path,
                       "清单登记的 Application 是 %s，测试用的 %s 不继承它，它的启动代码在单测里不会执行" % (full, named.group(1)),
                       "把 %s 声明成 open，让测试用的启动类继承它" % full)
