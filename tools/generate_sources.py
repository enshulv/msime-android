#!/usr/bin/env python3
import os
import re
import sys

sys.dont_write_bytecode = True

TABLE = "engine/include/msime/types/candidate_source.h"
OUTPUT = "app/src/main/java/app/msime/android/data/CandidateSources.kt"
ENGINE_OUTPUT = "app/src/main/java/app/msime/android/engine/ShortenedSources.kt"
USES = (
    ("recent", "Recorded", "RECENT"),
    ("menu", "Generated", "GENERATED"),
    ("translation", "Untranslated", "UNTRANSLATED"),
    ("translation", "ByEntry", "TRANSLATED_BY_ENTRY"),
    ("rerank_pool", "Pooled", "RERANK_POOL"),
    ("maker", "App", "MADE_BY_APP"),
)

_FIELD = re.compile(r"^    ([A-Z]\w+) (\w+);$", re.M)
_ENUM = re.compile(r"^enum class (\w+) \{([^}]*)\};$", re.M)
_ROW = re.compile(r"^    ROW\((.*?)\)(?: \\)?$", re.M)


def rows(table, asked):
    fields = _FIELD.findall(table)
    enums = {name: [value.strip() for value in values.split(",")] for name, values in _ENUM.findall(table)}
    declared = {field: enums.get(kind, []) for kind, field in fields}
    for field, value in asked:
        if value not in declared.get(field, []):
            raise ValueError("%s has no column %s with value %s" % (TABLE, field, value))
    matched = _ROW.findall(table)
    if not matched or len(matched) != table.count("    ROW("):
        raise ValueError("%s has a row that cannot be read" % TABLE)
    for row in matched:
        cells = [cell.strip() for cell in row.split(",")]
        if len(cells) != len(fields) + 2:
            raise ValueError("%s has a row with the wrong number of cells: %s" % (TABLE, cells[0]))
        yield cells[1], {field: cell for (_, field), cell in zip(fields, cells[2:])}


def uses_by_source(table):
    found = []
    for quoted, values in rows(table, [(field, value) for field, value, _ in USES]):
        name = quoted.strip('"')
        uses = [use for field, value, use in USES if values[field] == value]
        if uses:
            found.append((name, uses))
    return found


def render(table):
    entries = []
    for name, uses in uses_by_source(table):
        listed = ",\n".join("        SourceUse.%s" % use for use in uses)
        entries.append('    "%s" to setOf(\n%s\n    )' % (name, listed))
    return "\n".join((
        "package app.msime.android.data",
        "",
        "enum class SourceUse {",
        ",\n".join("    %s" % use for _, _, use in USES),
        "}",
        "",
        "private val SOURCE_USES: Map<String, Set<SourceUse>> = mapOf(",
        ",\n".join(entries),
        ")",
        "",
        "fun String.usedAs(use: SourceUse): Boolean = use in SOURCE_USES[this].orEmpty()",
        "",
    ))


def render_engine(table):
    names = [name for name, values in rows(table, [("label", "Shortened")]) if values["label"] == "Shortened"]
    return "\n".join((
        "package app.msime.android.engine",
        "",
        "private val SHORTENED = setOf(%s)" % ", ".join(names),
        "",
        "fun shownShortened(name: String): Boolean = name in SHORTENED",
        "",
    ))


OUTPUTS = ((OUTPUT, render), (ENGINE_OUTPUT, render_engine))


def main(root):
    with open(os.path.join(root, TABLE), encoding="utf-8") as handle:
        table = handle.read()
    for path, produce in OUTPUTS:
        with open(os.path.join(root, path), "w", encoding="utf-8", newline="\n") as handle:
            handle.write(produce(table))


if __name__ == "__main__":
    main(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
