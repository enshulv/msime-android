import functools
import tomllib
from xml.etree import ElementTree

from checks import releases, scope
from checks.assets import CONTRACT as ASSETS
from checks.layout import CONTRACT as BOUNDARIES
from checks.repo import Comparison, GitError
from checks.settings_contract import CONTRACT as SETTINGS

LINT = "app/lint.xml"
GATE_ENTRY = "tools/check.py"
_CEILING_LISTS = ("java", "engine_files")
_ROOT_LISTS = (("repo", "code_roots"), ("repo", "test_source_roots"), ("repo", "build_scripts"), ("repo", "root_files"))


def _allowed_edges(layers):
    level = {name: index for index, layer in enumerate(layers) for name in layer}
    return level, {(a, b) for a in level for b in level if level[b] < level[a]}


def _added(new, old):
    return [item for item in new if item not in old]


def loosened(before, after, repo):
    old, new = tomllib.loads(before), tomllib.loads(after)
    found = []
    found += _limits(old, new) + _layers(old, new) + _android(old, new) + _roots(old, new) + _legacy(old, new) + _external_names(old, new)
    found += _removed_registrations(old, new, repo)
    for section, key in (("engine", "source_roots"), ("android", "source_roots"), ("repo", "test_source_roots")):
        found += ["%s.%s 少了 %s，这些位置不再被检查" % (section, key, item)
                  for item in _added(old.get(section, {}).get(key, []), new.get(section, {}).get(key, []))]
    return found


def _limits(old, new):
    current = {limit["name"]: limit for limit in new.get("limit", [])}
    found = []
    for limit in old.get("limit", []):
        now = current.get(limit["name"])
        if now is None:
            found.append("删掉或改名了行数上限 %s" % limit["name"])
            continue
        if now["paths"] != limit["paths"]:
            found.append("%s 的 paths 换了" % limit["name"])
        if now["max_lines"] > limit["max_lines"]:
            found.append("%s 的行数上限从 %d 调高到 %d" % (limit["name"], limit["max_lines"], now["max_lines"]))
    return found


def _layers(old, new):
    old_level, old_edges = _allowed_edges(old["engine"]["layers"])
    new_level, new_edges = _allowed_edges(new["engine"]["layers"])
    found = ["新增引擎模块 %s" % name for name in sorted(set(new_level) - set(old_level))]
    found += ["放开了引擎依赖 %s -> %s" % edge for edge in sorted(new_edges - old_edges)
              if edge[0] in old_level and edge[1] in old_level]
    found += ["引擎源码根新增 %s" % r for r in _added(new["engine"]["source_roots"], old["engine"]["source_roots"])]
    return found


def _android(old, new):
    old, new = old["android"], new["android"]
    found = []
    ceiling = old.get("min_sdk_max")
    if ceiling is not None and new.get("min_sdk_max", ceiling + 1) > ceiling:
        found.append("最低系统版本的上限 android.min_sdk_max 从 %d 放宽了" % ceiling)
    if old["package"] != new["package"]:
        found.append("Android 根包从 %s 改成 %s" % (old["package"], new["package"]))
    found += ["Android 源码根新增 %s" % r for r in _added(new["source_roots"], old["source_roots"])]
    found += ["android.never_receives_typed_input 新增 %s" % name for name in
              _added(new.get("never_receives_typed_input", []), old.get("never_receives_typed_input", []))]
    for name, uses in new["packages"].items():
        if name not in old["packages"]:
            found.append("新增 Android 包 %s" % name)
        else:
            found += ["包 %s 新增引用权 %s" % (name, use) for use in _added(uses, old["packages"][name])]
    return found


def _roots(old, new):
    found = []
    for section, key in _ROOT_LISTS:
        before = old.get(section, {}).get(key)
        if before is None:
            continue
        found += ["%s.%s 新增 %s" % (section, key, item) for item in _added(new.get(section, {}).get(key, []), before)]
    if old.get("repo") and not new.get("repo"):
        found.append("删掉了 [repo] 段")
    return found


def _legacy(old, new):
    old, new = old.get("legacy", {}), new.get("legacy", {})
    found = ["legacy.%s 从 %d 调高到 %d" % (key, old[key], value) for key, value in new.items()
             if key.endswith("_max") and key in old and value > old[key]]
    for key in _CEILING_LISTS:
        found += ["legacy.%s 新增 %s" % (key, item) for item in _added(new.get(key, []), old.get(key, []))]
    for key in ("android_file", "dependency"):
        found += ["legacy.%s 新增 %s" % (key, " ".join(item.values()))
                  for item in _added(new.get(key, []), old.get(key, []))]
    allowed = {(e["rule"], e["file"]): e["max"] for e in old.get("api", [])}
    for entry in new.get("api", []):
        if entry["max"] > allowed.get((entry["rule"], entry["file"]), 0):
            found.append("legacy.api 放宽了 %s %s 到 %d" % (entry["rule"], entry["file"], entry["max"]))
    return found


def _external_names(old, new):
    def pairs(data):
        return {(e["path"], name) for e in data.get("external_name", []) for name in e["names"]}

    return ["external_name 新增 %s 的 %s" % pair for pair in sorted(pairs(new) - pairs(old))]


def _removed_registrations(old, new, repo):
    roots = ["%s/%s" % (root, new["android"]["package"].replace(".", "/")) for root in new["android"]["source_roots"]]
    found = ["删掉了子包登记 %s" % name for name in old["android"]["packages"]
             if "/" in name and name not in new["android"]["packages"]
             and any(repo.under("%s/%s" % (root, name)) for root in roots)]
    kept = {e["file"] for e in new.get("legacy", {}).get("android_file", [])}
    found += ["删掉了 legacy.android_file 里还在的 %s" % entry["file"]
              for entry in old.get("legacy", {}).get("android_file", [])
              if entry["file"] not in kept
              and any(repo.exists("%s/%s%s" % (root, entry["file"], end)) for root in roots for end in (".kt", ".java"))]
    return found


def _lint_entries(text):
    found = set()
    for issue in ElementTree.fromstring(text.encode("utf-8")) if text else ():
        attributes = tuple(sorted(issue.attrib.items()))
        if len(attributes) > 1:
            found.add(attributes)
        found.update((attributes, tuple(sorted(child.attrib.items()))) for child in issue)
    return found


def _only_tightens(repo, comparison, path):
    before = comparison.before(path)
    after = repo.text(path) if repo.exists(path) else None
    if before is None:
        return False
    if path == BOUNDARIES:
        return after is not None and not loosened(before, after, repo)
    if path == LINT:
        return _lint_entries(after) <= _lint_entries(before)
    return False


def _check_gate_scope(repo, comparison, changes, report):
    if comparison.before(GATE_ENTRY) is None:
        report.note("基线还没有闸门文件，跳过「改闸门与改产品分开」的检查")
        return
    touched = sorted({p for _, old, new in changes for p in (old, new) if scope.is_gate(p)})
    gates = [p for p in touched if not _only_tightens(repo, comparison, p)]
    if not gates:
        return
    product = scope.product_changes(changes)
    if not product:
        report.note("本 PR 改了闸门文件，需要负责人确认：" + "、".join(gates))
        return
    if any(p.startswith("tools/generate_settings.py") for p in gates):
        product = [p for p in product if p not in scope.GENERATED]
    if not product:
        return
    for path in gates:
        report.add("gate-scope", path, "同一个改动里既改了闸门又改了产品代码（例如 %s）" % product[0],
                   "闸门的改动单独开一个 PR；随产品一起提交的只能是收紧上限、删掉豁免")


def check(repo, comparison, changes, report):
    _check_gate_scope(repo, comparison, changes, report)
    _check_boundaries(repo, comparison, changes, report)
    _check_assets(repo, comparison, report)
    _check_settings(repo, comparison, changes, report)


def _check_boundaries(repo, comparison, changes, report):
    before = comparison.before(BOUNDARIES)
    if before is None or not repo.exists(BOUNDARIES):
        return
    found = loosened(before, repo.text(BOUNDARIES), repo)
    if not found:
        return
    if scope.product_changes(changes):
        for item in found:
            report.add("ratchet", BOUNDARIES, "放宽了闸门：" + item,
                       "上限、层次和引用权只许收紧，按目标结构改代码。确实要放宽时，单独开一个只改闸门的 PR")
    else:
        for item in found:
            report.note("本 PR 放宽了闸门，需要负责人确认：" + item)


def _check_assets(repo, comparison, report):
    before = comparison.before(ASSETS)
    if before is None or not repo.exists(ASSETS):
        return
    old = tomllib.loads(before).get("max_unknown", 0)
    new = tomllib.loads(repo.text(ASSETS)).get("max_unknown", 0)
    if new > old:
        report.add("ratchet", ASSETS, "max_unknown 从 %d 调高到 %d" % (old, new), "新资源要先查清来源和许可")


def _settings(texts):
    found = {}
    for text in texts:
        entries = tomllib.loads(text).get("setting", [])
        for setting in entries if isinstance(entries, list) else []:
            name = setting.get("key") if setting.get("secret") else setting.get("storage")
            if name and isinstance(name, str):
                found[name] = setting
    return found


def _settings_at(snapshot):
    texts = [snapshot.before(p) for p in snapshot.listing(SETTINGS) if p.endswith(".toml")]
    return {} if None in texts else _settings(texts)


def _published_settings(repo, comparison):
    try:
        return {ref.removeprefix("refs/tags/"): _settings_at(Comparison(repo, ref))
                for ref in releases.nearest(repo, comparison.commit)}
    except (GitError, OSError, ValueError):
        return {}


def _same_as_published(setting, name, published):
    return bool(published) and all(
        name in settings and all(repr(settings[name].get(f)) == repr(setting.get(f)) for f in ("type", "default"))
        for settings in published.values())


def _check_settings(repo, comparison, changes, report):
    old = _settings(comparison.before(p) for p in comparison.listing(SETTINGS))
    if not old:
        return
    current = _settings(repo.text(p) for p in repo.under(SETTINGS) if p.endswith(".toml"))
    migrated = {s["migrated_from"]: s for s in current.values() if "migrated_from" in s}
    tests = [repo.text(p) for _, _, p in changes if p.startswith(scope.TEST_ROOTS) and repo.exists(p)]
    published = functools.cache(lambda: _published_settings(repo, comparison))
    for name, setting in old.items():
        now = current.get(name)
        differences = _differences(setting, now)
        if differences and now is not None and _same_as_published(now, name, published()):
            report.note("%s 和发布版 %s 一致，放行类型与默认值相对基线的改动" % (name, "、".join(published())))
            differences = _differences(setting, now, restored=True)
        if not differences:
            continue
        if name in migrated:
            if not any('"%s"' % name in text for text in tests):
                report.add("settings-ratchet", SETTINGS, "%s 声明了迁移但没有带迁移测试" % name,
                           "在 tests/ 或 app/src/test/ 加一条用旧存储键 \"%s\" 写入旧值、再读出新值的测试" % name)
            continue
        report.add("settings-ratchet", SETTINGS, "已发布的设置 %s %s" % (name, "、".join(differences)),
                   "保持原样；确实要变时，在新的那一项写 migrated_from = \"%s\" 并带迁移测试" % name)


def _differences(old, new, restored=False):
    if new is None:
        return ["的存储键不见了"]
    found = []
    for field in () if restored else ("type", "default"):
        if old.get(field) != new.get(field):
            found.append("%s 从 %r 改成 %r" % (field, old.get(field), new.get(field)))
    if old.get("stored_as", "string") != new.get("stored_as", "string"):
        found.append("改了 stored_as")
    values = old.get("values", [])
    still_enum = new.get("type") == "enum" or not restored
    if old.get("type") == "enum" and still_enum and new.get("values", [])[:len(values)] != values:
        found.append("枚举已有取值被删掉或换了顺序")
    return found
