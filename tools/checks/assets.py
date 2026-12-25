import hashlib
import tomllib

CONTRACT = "contracts/assets.toml"
ROOTS = ("app/src/main/assets/", "app/src/main/res/font/")
FIELDS = ("sha256", "source", "license")
BINARY = (".jar", ".aar", ".so", ".a", ".dex", ".apk", ".aab", ".class", ".zip", ".bin", ".exe", ".dll", ".o")
_SHIPPED_DIRS = ("/res/raw", "/assets/", "/libs/", "/jniLibs/")


def shipped_file(repo, path):
    return (path.startswith(ROOTS) or path.endswith(BINARY) or any(d in "/" + path for d in _SHIPPED_DIRS)
            or b"\0" in repo.bytes(path))


def check(repo, files, report):
    shipped = [f for f in repo.files() if shipped_file(repo, f)]
    if not repo.exists(CONTRACT):
        if shipped:
            report.add("asset", CONTRACT, "随包资源没有登记表", "新建它，每个资源一段 [[asset]]，见 docs/assets.md")
        return
    data = tomllib.loads(repo.text(CONTRACT))
    entries = {e.get("path"): e for e in data.get("asset", [])}
    selected = set(files)
    everything = CONTRACT in selected
    for path in shipped:
        if not everything and path not in selected:
            continue
        entry = entries.get(path)
        digest = hashlib.sha256(repo.bytes(path)).hexdigest()
        if entry is None:
            report.add("asset", path, "随包资源没有登记",
                       '在 %s 加 [[asset]]，写 path、sha256 = "%s"、source、license' % (CONTRACT, digest))
        elif entry.get("sha256") != digest:
            report.add("asset", path, "内容和登记的 SHA256 对不上",
                       '确认改动是有意的，更新来源与许可，把 sha256 改成 "%s"' % digest)
    for path, entry in entries.items():
        if path not in shipped:
            report.add("asset", CONTRACT, "登记的资源 %s 不存在" % path, "删掉这一段，或把文件放回")
        for field in FIELDS:
            if not entry.get(field):
                report.add("asset", CONTRACT, "%s 缺 %s" % (path, field), '写明依据；查不到时 license = "unknown"')
    unknown = sum(1 for e in entries.values() if e.get("license") == "unknown")
    maximum = data.get("max_unknown", 0)
    if unknown > maximum:
        report.add("asset", CONTRACT, 'license = "unknown" 的资源有 %d 个，超过上限 %d' % (unknown, maximum),
                   "新资源要先查清来源和许可，不能以 unknown 登记")
    elif unknown < maximum:
        report.note("unknown 许可的资源只剩 %d 个，请把 %s 的 max_unknown 从 %d 调到 %d"
                    % (unknown, CONTRACT, maximum, unknown))
