#!/usr/bin/env python3
import re

_ANNOTATION = r"@[\w.]+(?:\((?:[^()]|\([^()]*\))*\))?"
_CLASS = re.compile(r"^(\s*)(?:%s\s+)*(?:[a-z]+\s+)*(?:class|object)\s+(\w+)" % _ANNOTATION)
_MEMBER = re.compile(r"^\s*(?:@|(?:[a-z]+\s+)*(?:fun|val|var|class|object|init)\b)")
_NAME = re.compile(r"\bfun\s+(?:`([^`]+)`|(\w+))\s*\(")
_TEST = re.compile(r"@(?:org\.junit\.)?Test\b")
_PACKAGE = re.compile(r"^package\s+([\w.]+)", re.M)
_NOT_CODE = re.compile(r'""".*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'|//[^\n]*|/\*.*?\*/', re.S)


def _indent(line):
    return len(line) - len(line.lstrip())


def _end_of_member(lines, declaration, indent):
    for index in range(declaration + 1, len(lines)):
        line = lines[index]
        if not line.strip():
            continue
        if _indent(line) == indent and _MEMBER.match(line):
            return index
        if _indent(line) < indent and line.lstrip().startswith("}"):
            return index
    return len(lines)


def kotlin_cases(text):
    lines = text.split("\n")
    classes, found, index = [], [], 0
    while index < len(lines):
        line = lines[index]
        owner = _CLASS.match(line)
        if owner:
            classes = [c for c in classes if c[0] < len(owner.group(1))] + [(len(owner.group(1)), owner.group(2))]
        if not line.lstrip().startswith("@"):
            index += 1
            continue
        indent, declaration = _indent(line), index
        while declaration < len(lines) - 1 and not (_NAME.search(lines[declaration])
                                                    or _CLASS.match(lines[declaration])):
            declaration += 1
        name = _NAME.search(lines[declaration])
        if not name or not _TEST.search("\n".join(lines[index:declaration + 1])):
            index += 1
            continue
        end = _end_of_member(lines, declaration, indent)
        owners = [c[1] for c in classes if c[0] < indent]
        body = "".join("".join(lines[index:end]).split())
        found.append((owners[-1] if owners else "", name.group(1) or name.group(2), body))
        index = end
    return found


def annotated(text):
    return len(_TEST.findall(_NOT_CODE.sub(" ", text)))


def package(text):
    found = _PACKAGE.search(text)
    return found.group(1) if found else ""


def changed_cases(before_texts, after_texts):
    known = {(name, body) for text in before_texts for _, name, body in kotlin_cases(text)}
    return [(package(text), owner, name) for text in after_texts for owner, name, body in kotlin_cases(text)
            if (name, body) not in known]
