import re
import tomllib

from . import source
from .scope import GENERATED

CONTRACT = "contracts/settings"
CATALOG = "app/src/main/java/app/msime/android/resources/ResourceCatalog.kt"
APP_SOURCES = "app/src/main"
ENGINE_SOURCES = ("engine/src", "engine/include")
MIGRATIONS = tuple("app/src/main/java/app/msime/android/settings/%s.kt" % name
                   for name in ("SettingsTransfer", "HelpcodeMigration"))
_APP_CODE = (".kt",)
_ENGINE_CODE = (".cpp", ".h", ".inc", ".def")
_IMPORT = re.compile(r"^\s*import\s.*$", re.MULTILINE)
_RESOURCE = re.compile(r'^const val (\w+) = "', re.MULTILINE)

AWAITING_READER = frozenset({"PACK_DISCIPLINES", "PACK_WORKS", "PACK_PLACES_BRANDS", "PACK_NAMES"})


def check(repo, report):
    app = _code(repo, (APP_SOURCES,), _APP_CODE, skip=(CATALOG,) + MIGRATIONS)
    _switches(repo, app, _code(repo, ENGINE_SOURCES, _ENGINE_CODE), report)
    _resources(repo, app, report)


def _code(repo, roots, suffixes, skip=()):
    paths = (p for root in roots for p in repo.under(root) if p.endswith(suffixes))
    return "\n".join(_IMPORT.sub("", source.code_only(repo.text(p)))
                     for p in paths if p not in GENERATED and p not in skip)


def _switches(repo, app, engine, report):
    for path in repo.under(CONTRACT):
        if not path.endswith(".toml"):
            continue
        try:
            settings = tomllib.loads(repo.text(path)).get("setting", [])
        except tomllib.TOMLDecodeError:
            continue
        for setting in settings if isinstance(settings, list) else ():
            if setting.get("type") != "bool" or _read(setting, app, engine):
                continue
            report.add("readers", path, "开关 %s 没有读方：拨它不改变任何行为" % setting["key"],
                       "在应用或引擎里读它并让行为跟着变；还做不出来就先不要加这个开关")


def _read(setting, app, engine):
    if _mentions(app, "".join(part[:1].upper() + part[1:] for part in re.split(r"[._]", setting["key"]))):
        return True
    member = setting.get("member")
    return bool(member) and _mentions(engine, member)


def _resources(repo, app, report):
    if not repo.exists(CATALOG):
        return
    for name in _RESOURCE.findall(repo.text(CATALOG)):
        read = _mentions(app, name)
        if not read and name not in AWAITING_READER:
            report.add("readers", CATALOG, "可选资源 %s 没有读方：导入后什么都不会发生" % name,
                       "在应用里接上读它的代码；还做不出来就先从清单里拿掉")
        if read and name in AWAITING_READER:
            report.add("readers", CATALOG, "可选资源 %s 已经有读方" % name,
                       "从 tools/checks/readers.py 的 AWAITING_READER 里删掉它")


def _mentions(code, name):
    return re.search(r"\b%s\b" % re.escape(name), code) is not None
