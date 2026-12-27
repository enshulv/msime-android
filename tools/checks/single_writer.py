import re

from checks import source

APP = "app/src/main/"

_TABLES = "app/src/main/java/app/msime/android/data/custom/SchemeFiles.kt"
_BACKUP_PATHS = "app/src/main/java/app/msime/android/data/backup/BackupPaths.kt"
_BACKUP = "app/src/main/java/app/msime/android/data/backup/BackupRepository.kt"

_DIRECTORIES = (
    ("helpcode/custom", "自定义码表只经 data/custom 的 helpcodeTables() 读写", (
        (re.compile(r'"(?:[^"\n]*[^\w"\n])?helpcode/custom(?!\w)|"helpcode/?"[^\n]*"/?custom(?!\w)'),
         (_TABLES, _BACKUP_PATHS)),
        (re.compile(r"\bBackupPaths\s*\.\s*HELPCODE\b"), (_BACKUP_PATHS, _BACKUP)),
    )),
)


def check(repo, files, report):
    for path in files:
        if not (path.startswith(APP) and path.endswith((".kt", ".java"))):
            continue
        text = source.without_comments(repo.text(path))
        for directory, fix, ways in _DIRECTORIES:
            for pattern, owners in ways:
                found = None if path in owners else pattern.search(text)
                if found:
                    report.add("single-writer", path, "这里自己指向了 %s" % directory, fix,
                               source.line_of(text, found.start()))
                    break
