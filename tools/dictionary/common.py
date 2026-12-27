import codecs


def _encoding(path):
    with open(path, "rb") as source:
        head = source.read(2)
    return "utf-16" if head in (codecs.BOM_UTF16_LE, codecs.BOM_UTF16_BE) else "utf-8-sig"


def lines(path):
    with open(path, encoding=_encoding(path), newline="") as source:
        for line in source:
            yield line.rstrip("\r\n")


def data_lines(source):
    return (line for line in source if line and not line.startswith("#"))
