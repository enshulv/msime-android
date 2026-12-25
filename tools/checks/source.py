import re

_TOKEN = re.compile(
    r'(?P<line>//[^\n]*)'
    r'|(?P<block>/\*.*?(?:\*/|\Z))'
    r'|(?P<cppraw>\bR"(?P<delim>[^()\s\\]{0,16})\(.*?\)(?P=delim)")'
    r'|(?P<triple>""".*?(?:"""|\Z))'
    r'|(?P<string>"(?:\\.|[^"\\\n])*")'
    r"|(?P<char>(?<![0-9A-Za-z_])'(?:\\.[^'\n]{0,8}|[^'\\\n])')",
    re.S,
)


def _blank(text):
    return "\n" * text.count("\n")


def without_comments(source):
    def replace(match):
        if match.lastgroup in ("line", "block"):
            return " " + _blank(match.group())
        return match.group()

    return _TOKEN.sub(replace, source)


def string_literals(source):
    for match in _TOKEN.finditer(source):
        if match.lastgroup == "string":
            yield source.count("\n", 0, match.start()) + 1, match.group()[1:-1]


def code_only(source):
    def replace(match):
        if match.lastgroup in ("line", "block"):
            return " " + _blank(match.group())
        return '""' + _blank(match.group())

    return _TOKEN.sub(replace, source)


def tokens(source):
    found, position = [], 0
    text = without_comments(source)
    for match in _TOKEN.finditer(text):
        found += re.findall(r"\w+|[^\w\s]", text[position:match.start()])
        found.append(match.group())
        position = match.end()
    found += re.findall(r"\w+|[^\w\s]", text[position:])
    return "\x01".join(found)


def line_of(text, offset):
    return text.count("\n", 0, offset) + 1
