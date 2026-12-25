import posixpath

from checks.layout import CONTRACT

_LISTS = (("java", "java_max"), ("engine_files", "engine_files_max"), ("android_file", "android_files_max"),
          ("dependency", "dependency_max"), ("api", "api_max"))


def check(repo, layout, files, report):
    _check_language(layout, files, report)
    _check_places(layout, files, report)
    _check_limits(repo, layout, files, report)
    _check_ceilings(repo, layout, report)


def _check_language(layout, files, report):
    registered = set(layout.legacy.get("java", []))
    for path in files:
        name = posixpath.basename(path)
        if path.endswith(".java") and path not in registered:
            report.add("language", path, "新增了 Java 文件", "Android 端用 Kotlin，改成 .kt")
        elif path.endswith(".rs") or name in ("Cargo.toml", "Cargo.lock"):
            report.add("language", path, "引入了 Rust", "引擎用 C++17，Android 端用 Kotlin")


def _check_places(layout, files, report):
    engine_legacy = set(layout.legacy.get("engine_files", []))
    for path in files:
        inner = layout.engine_file(path)
        if inner is not None and path not in engine_legacy:
            module = layout.engine_module(inner)
            if module not in layout.layer_of:
                report.add("growth", path, "引擎模块 %s 没有登记" % module,
                           "按 docs/architecture.md〈往哪里长〉放进已有模块；确实要新模块时，先改那份文档和 " + CONTRACT)
        key = layout.android_file(path)
        if key is None or key in layout.acts_as:
            continue
        package = key.split("/")[0] if "/" in key else ""
        if package in layout.packages:
            continue
        if package in layout.legacy_packages:
            report.add("growth", path, "往只出不进的旧包 %s 里新增了文件 %s" % (package, posixpath.basename(path)),
                       "放进目标包：" + "、".join(layout.packages))
        else:
            report.add("growth", path, "Android 包 %s 没有登记" % (package or "（根包）"),
                       "放进已登记的包：%s；确实要新包时，先改 docs/architecture.md 和 %s"
                       % ("、".join(layout.packages), CONTRACT))


def _check_limits(repo, layout, files, report):
    for limit in layout.limits:
        members = [p for p in repo.files() if any(
            p == prefix or p.startswith(prefix + "/") or posixpath.splitext(p)[0] == prefix
            for prefix in limit["paths"])]
        if not members:
            report.add("growth", CONTRACT, "行数上限 %s 的 paths 匹配不到任何文件" % limit["name"],
                       "把 paths 改成这份代码现在的位置；代码拆没了就把整段删掉（单独开只改闸门的 PR）")
            continue
        lines = sum(repo.text(p).count("\n") for p in members)
        maximum = limit["max_lines"]
        if lines > maximum:
            if set(members) & set(files):
                report.add("growth", members[0], "%s 共 %d 行，超过登记的上限 %d" % (limit["name"], lines, maximum),
                           "新功能放进自己的模块，这里只加调用；不要调高 " + CONTRACT + " 里的上限")
        elif lines < maximum:
            report.note("%s 现在 %d 行，请把 %s 里的 max_lines 从 %d 调到 %d"
                        % (limit["name"], lines, CONTRACT, maximum, lines))


def _check_ceilings(repo, layout, report):
    for name, ceiling_name in _LISTS:
        entries = layout.legacy.get(name, [])
        ceiling = layout.legacy.get(ceiling_name, 0)
        if len(entries) > ceiling:
            report.add("growth", CONTRACT, "legacy.%s 有 %d 条，超过上限 %d" % (name, len(entries), ceiling),
                       "例外表只许变短：按目标结构写新代码，不要往 legacy 里加")
        elif len(entries) < ceiling:
            report.note("legacy.%s 只剩 %d 条，请把 %s 从 %d 调到 %d" % (name, len(entries), ceiling_name,
                                                                        ceiling, len(entries)))
    present = set(repo.files())
    for path in layout.legacy.get("java", []) + layout.legacy.get("engine_files", []):
        if path not in present:
            report.note("legacy 里的 %s 已经不存在，请删掉这一条并把对应上限调低" % path)
