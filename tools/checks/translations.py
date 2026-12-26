import posixpath
import re
import xml.etree.ElementTree as ElementTree

RESOURCES = re.compile(r"^(?P<root>.*/res)/values(?P<locale>-[a-z]{2,3}(-r[A-Z]{2})?)?/[^/]+\.xml$")
TEXT_TAGS = ("string", "plurals", "string-array")


def check(repo, report):
    roots = {}
    for path in repo.files():
        match = RESOURCES.match(path)
        if match:
            roots.setdefault(match["root"], {}).setdefault(match["locale"] or "", []).append(path)
    for root, locales in sorted(roots.items()):
        default = _texts(repo, locales.get("", []), report)
        for locale, paths in sorted(locales.items()):
            translated = _texts(repo, paths, report) if locale else {}
            if locale and (translated or _holds_strings(paths)):
                _compare(posixpath.join(root, "values" + locale), default, translated, report)


def _holds_strings(paths):
    return any(posixpath.basename(path).startswith("strings") for path in paths)


def _texts(repo, paths, report):
    texts = {}
    for path in paths:
        try:
            resources = ElementTree.fromstring(repo.bytes(path))
        except ElementTree.ParseError as error:
            report.add("translation", path, "资源文件解析不了：%s" % error, "写成合法的 XML")
            continue
        for element in resources:
            if element.tag in TEXT_TAGS and element.get("translatable") != "false":
                size = len(element) if element.tag == "string-array" else 0
                texts[element.get("name")] = (path, size)
    return texts


def _compare(directory, default, translated, report):
    for name, (path, size) in sorted(default.items()):
        if name not in translated:
            report.add("translation", path, "%s 在 %s 里没有译文" % (name, directory),
                       "在 %s 里补上；本来就不该翻译的写 translatable=\"false\"" % directory)
        elif translated[name][1] != size:
            report.add("translation", translated[name][0], "%s 的条目数与默认语言不一致" % name, "两边条目一一对应")
    for name, (path, _) in sorted(translated.items()):
        if name not in default:
            report.add("translation", path, "%s 只在这里有，默认语言里没有" % name, "先写进默认语言的 values 目录，或删掉")
