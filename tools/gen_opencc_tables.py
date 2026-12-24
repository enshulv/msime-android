#!/usr/bin/env python3
import hashlib
import sys
import urllib.request
from pathlib import Path

COMMIT = "025f371dc76b598d77384fbdab90c937471844d8"
BASE = f"https://raw.githubusercontent.com/BYVoid/OpenCC/{COMMIT}/"
SHIPPED = {
    "CJK_Compatibility_Ideographs.txt": "663cc10b7de7c7cee3ff9df1ee963977d6c26c00b23f8fe670fab481283ed4f9",
    "HKVariants.txt": "e5cd4345303224587102f2c9e4d2b67d2b7e349c6ce9152e4a118f4656cf7302",
    "HKVariantsPhrases.txt": "e23019c35405065d7ea174fe7487e0bde064b1af56532b3986033c9bb98e555c",
    "STCharacters.txt": "a0ca1601c70648cf48b33c3c6210ccbecc5c7eead4b4c3daf76587ba2c03582b",
    "STPhrases.txt": "f6eab5e5c6dd7640597878d3dfc6599ee1279d2bc91561eadd8e114194e2925a",
    "TSCharacters.txt": "737c21c66f55a419dd6956cb3089476cdefc5a36877452631617696df1e5d925",
    "TWVariants.txt": "e187278e119c427ca561180ac5da5b20e9f8681190458f35c327ce499e95a6a5",
    "TWVariantsPhrases.txt": "36df033675a2e9152927fa8419f0732a061cb4909c5060f25a5cfc9b08ffff06",
}
BUILD_ONLY = {
    "HKPhrases.txt": "de3ed57532c9e57e73998f696ec8afe49307b44aa01a8342aa9ae6ed1f6dd9da",
    "TWPhrases.txt": "bcb435b744ee3e522beb9b18fcc5486a36ed4763c6aa642ce18112fb5d604e31",
    "TSPhrases.txt": "362fa1b9a7d6edd04b462a32e12c9fef3adae822ab1dee9c83561cc37c06cb1f",
}
LICENSE_SHA256 = "b534e465949558eec2597b04f5092b5e161236a68dfbfd04d547592ac3964308"
REGIONAL_KEY_FILES = ("HKPhrases.txt", "TWPhrases.txt")
SHORTEST_KEPT_KEY = 3
GENERATED = "STPhrases_GeneratedFromRegionalPhrases.txt"


def parse(text):
    table = {}
    for line in text.split("\n"):
        line = line.rstrip("\r")
        if not line or line.startswith("#"):
            continue
        key, values = line.split("\t", 1)
        table[key] = values.split(" ")
    return table


def convert(text, table, longest):
    out = []
    at = 0
    while at < len(text):
        for size in range(min(longest, len(text) - at), 0, -1):
            values = table.get(text[at:at + size])
            if values:
                out.append(values[0])
                at += size
                break
        else:
            out.append(text[at])
            at += 1
    return "".join(out)


def project_regional_phrases(regional_tables, compatibility, to_simplified):
    longest = max(map(len, to_simplified), default=1)
    sources = {}
    for table in regional_tables:
        for original in table:
            key = convert(convert(original, compatibility, 1), to_simplified, longest)
            if len(key) >= SHORTEST_KEPT_KEY:
                sources.setdefault(key, []).append(original)
    conflicts = {key: found for key, found in sources.items() if len(set(found)) > 1}
    if conflicts:
        raise ValueError(f"conflicting regional phrases: {conflicts}")
    return {key: sources[key][0] for key in sorted(sources)}


def render_generated(entries):
    header = (
        "# Open Chinese Convert (OpenCC) Dictionary\n"
        f"# File: {GENERATED}\n"
        "# Format: key\tvalue(s) (values separated by spaces)\n"
        "# License: Apache-2.0 (see LICENSE)\n"
        "# Source: generated from HKPhrases.txt, TWPhrases.txt keys by tools/gen_opencc_tables.py\n"
        "\n"
    )
    return header + "".join(f"{key}\t{value}\n" for key, value in entries.items())


def fetch(cache, name, path, digest):
    target = cache / name
    if not target.exists():
        with urllib.request.urlopen(BASE + path) as response:
            target.write_bytes(response.read())
    data = target.read_bytes()
    actual = hashlib.sha256(data).hexdigest()
    if actual != digest:
        sys.exit(f"{name}: sha256 {actual} differs from the pinned {digest}; delete {target} and retry")
    return data


def main():
    tools = Path(__file__).resolve().parent
    cache = tools / ".opencc-cache" / COMMIT
    cache.mkdir(parents=True, exist_ok=True)
    output = tools.parent / "app" / "src" / "main" / "assets" / "opencc"
    output.mkdir(parents=True, exist_ok=True)

    inputs = {name: fetch(cache, name, "data/dictionary/" + name, digest)
              for name, digest in {**SHIPPED, **BUILD_ONLY}.items()}
    for name in SHIPPED:
        (output / name).write_bytes(inputs[name])
    (output / "LICENSE").write_bytes(fetch(cache, "LICENSE", "LICENSE", LICENSE_SHA256))

    tables = {name: parse(data.decode("utf-8")) for name, data in inputs.items()}
    entries = project_regional_phrases(
        [tables[name] for name in REGIONAL_KEY_FILES],
        tables["CJK_Compatibility_Ideographs.txt"],
        {**tables["TSCharacters.txt"], **tables["TSPhrases.txt"]},
    )
    (output / GENERATED).write_bytes(render_generated(entries).encode("utf-8"))

    for path in sorted(output.iterdir()):
        print(hashlib.sha256(path.read_bytes()).hexdigest(), path.name)


if __name__ == "__main__":
    main()
