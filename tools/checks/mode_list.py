import re

GUIDES = "engine/include/msime/types/mode_guide.h"
MODES = "engine/src/modes/"
ORDER = MODES + "mode_order.def"
APP = "app/src/main/java/app/msime/android/ime/QuickMode.kt"

_GUIDE = re.compile(r"^\s+\w+ = '([^'\\])',", re.M)
_ENTRY = re.compile(r"^    [A-Z_]+\(\s*'(.)',", re.M)
_ROW = re.compile(r"^MSIME_MODE\((\w+)\)", re.M)
_MODE = re.compile(r"\bclass \w+ : public (?:Local)?Mode\b")
_FACTORY = re.compile(r"\bmake_(\w+)_mode\(\)")


def check(repo, report):
    if repo.exists(GUIDES):
        _check_letters(repo, report)
    if repo.exists(ORDER):
        _check_order(repo, report)


def _check_letters(repo, report):
    engine = _GUIDE.findall(repo.text(GUIDES))
    app = _ENTRY.findall(repo.text(APP)) if repo.exists(APP) else []
    for path, letters in ((GUIDES, engine), (APP, app)):
        for letter in sorted({letter for letter in letters if letters.count(letter) > 1}):
            report.add("mode-list", path, "两个快捷模式用了同一个引导字母 %s" % letter, "换一个没用过的字母")
    for letter in sorted(set(engine) - set(app)):
        report.add("mode-list", APP, "引擎有快捷模式 %s，应用没有描述" % letter,
                   "在 QuickMode 里加一项，写全标题、键盘和最近使用")
    for letter in sorted(set(app) - set(engine)):
        report.add("mode-list", GUIDES, "应用描述了快捷模式 %s，引擎没有" % letter, "在 Guide 里加上，或删掉应用那一项")


def _check_order(repo, report):
    listed = set(_ROW.findall(repo.text(ORDER)))
    for path in repo.files():
        if not (path.startswith(MODES) and path.endswith(".cpp")):
            continue
        text = repo.text(path)
        if not _MODE.search(text):
            continue
        names = _FACTORY.findall(text)
        if not names or not set(names) <= listed:
            report.add("mode-list", path, "快捷模式没有登记进 mode_order.def，不会生效",
                       "提供 make_<名字>_mode()，并在 %s 加 MSIME_MODE(<名字>)" % ORDER)
