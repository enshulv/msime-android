from checks import source

APP = "app/src/main/"

_DIRECTORIES = (
    ("helpcode/custom", ("app/src/main/java/app/msime/android/data/custom/SchemeFiles.kt",
                         "app/src/main/java/app/msime/android/data/backup/BackupPaths.kt"),
     "自定义码表只经 data/custom 的 helpcodeTables() 读写"),
)


def check(repo, files, report):
    for path in files:
        if not (path.startswith(APP) and path.endswith((".kt", ".java"))):
            continue
        text = repo.text(path)
        for directory, owners, fix in _DIRECTORIES:
            if path in owners:
                continue
            found = text.find('"' + directory)
            if found >= 0:
                report.add("single-writer", path, "这里自己指向了 %s" % directory, fix, source.line_of(text, found))
