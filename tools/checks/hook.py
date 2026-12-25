import json
import os
import re

_PATCH_FILE = re.compile(r"^\*\*\* (?:Add File|Update File|Move to): (.+?)\s*$", re.M)


def edited_files(payload, root):
    data = json.loads(payload)
    tool_input = data["tool_input"]
    cwd = data.get("cwd") or root
    names = [tool_input.get(key) for key in ("file_path", "notebook_path", "path")]
    for key in ("command", "input", "patch"):
        value = tool_input.get(key)
        for text in value if isinstance(value, list) else [value]:
            if isinstance(text, str):
                names.extend(_PATCH_FILE.findall(text))
    base = os.path.realpath(root)
    found = []
    for name in names:
        if not isinstance(name, str) or not name:
            continue
        absolute = os.path.realpath(os.path.join(cwd, name))
        try:
            relative = os.path.relpath(absolute, base)
        except ValueError:
            continue
        if relative != ".." and not relative.startswith(".." + os.sep):
            found.append(relative.replace(os.sep, "/"))
    return sorted(set(found))
