import subprocess
import sys
import tomllib

from .scope import GENERATED
from .source import string_literals

CONTRACT = "contracts/settings"
GENERATOR = "tools/generate_settings.py"
APP_SOURCES = "app/src/main"
ENGINE_PREFIX = "opt_"
BOUNDARIES = "contracts/boundaries.toml"


def check(repo, files, report):
    found = any(p.startswith(CONTRACT + "/") for p in repo.files())
    missing = [p for p, present in ((CONTRACT, found), (GENERATOR, repo.exists(GENERATOR))) if not present]
    if missing:
        report.note("跳过设置契约与生成文件检查：%s 不存在" % "、".join(missing))
        return
    result = subprocess.run([sys.executable, "-B", repo.path(GENERATOR), "--check"], cwd=repo.root, capture_output=True,
                            env=_utf8_environment())
    if result.returncode != 0:
        output = (result.stdout + result.stderr).decode("utf-8", "replace").strip()
        report.add("settings", CONTRACT, "设置契约检查没过：" + output,
                   "运行 python3 %s，把生成文件一起提交；生成文件不手改" % GENERATOR)
        return
    _handwritten_keys(repo, report)


def _external_names(repo):
    if not repo.exists(BOUNDARIES):
        return {}
    entries = tomllib.loads(repo.text(BOUNDARIES)).get("external_name", [])
    return {entry["path"]: set(entry["names"]) for entry in entries}


def _handwritten_keys(repo, report):
    names, secrets = set(), set()
    external = _external_names(repo)
    for path in repo.under(CONTRACT):
        if not path.endswith(".toml"):
            continue
        try:
            settings = tomllib.loads(repo.text(path)).get("setting", [])
        except tomllib.TOMLDecodeError:
            continue
        names.update(setting[field] for setting in settings for field in ("key", "storage") if setting.get(field))
        secrets.update(setting.get("key") for setting in settings if setting.get("secret"))
    for path in repo.under(APP_SOURCES):
        if not path.endswith(".kt") or path in GENERATED:
            continue
        for line, literal in string_literals(repo.text(path)):
            if literal in external.get(path, ()):
                continue
            if literal in names or literal.startswith(ENGINE_PREFIX):
                constants = "SecretKeys" if literal in secrets else "SettingKeys"
                report.add("settings", "%s:%d" % (path, line), "手写了设置键名 \"%s\"" % literal,
                           "引用生成的 %s 常量；新键先写进 contracts/settings/ 再生成。"
                           "外部格式里的字段名不是设置键时，在 %s 的 [[external_name]] 里登记" % (constants, BOUNDARIES))


def _utf8_environment():
    import os
    return dict(os.environ, PYTHONUTF8="1")
