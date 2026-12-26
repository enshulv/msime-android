import re

SERVICE = "app/src/main/java/app/msime/android/core/MsimeInputService"
DISPATCH = "app/src/main/java/app/msime/android/ime/KeyDispatch.kt"

_RULES = (
    (re.compile(r"\bKeyAction\b"), "输入服务里出现了按键动作", "按键与长按的分派写在 ime/KeyDispatch"),
    (re.compile(r"\bsettings\s*\.|\bSettingKeys\b|\bSettingsStore\.|\bgetSharedPreferences\b"),
     "输入服务自己在读设置", "读设置写在用它的模块里，服务只把 settings 交过去"),
    (re.compile(r"\.msd\b|\bBundledDictionaries\b|\bAssetInstaller\b"),
     "输入服务里出现了词库文件", "引擎要装哪些词库写在 ime/EngineStartup"),
)


def check(repo, report):
    if not repo.exists(DISPATCH):
        report.add("service-wiring", DISPATCH, "按键分派模块不在了",
                   "分派留在这个文件；要改名，同时改 tools/checks/service_wiring.py 里的路径")
    for path in repo.files():
        if not (path.startswith(SERVICE) and path.endswith(".kt")):
            continue
        for number, line in enumerate(repo.text(path).splitlines(), 1):
            if line.startswith("import "):
                continue
            for pattern, message, fix in _RULES:
                if pattern.search(line):
                    report.add("service-wiring", path, message, fix, number)
