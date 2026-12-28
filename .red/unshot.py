import re, base64, collections, os, sys
log, out, prefix = sys.argv[1:4]
parts = collections.defaultdict(str)
for line in open(log, encoding='utf-8', errors='replace'):
    m = re.search(r'SHOT (p\d\S+) ([A-Za-z0-9+/=]+)\s*$', line)
    if m:
        parts[m.group(1)] += m.group(2)
os.makedirs(out, exist_ok=True)
for name, text in parts.items():
    open(f'{out}/{prefix}__{name}.png', 'wb').write(base64.b64decode(text))
print(len(parts), ' '.join(sorted(parts)))
for line in open(log, encoding='utf-8', errors='replace'):
    m = re.search(r'Z (\s*(PASS|FAIL|ERROR)\b.*|\s+(step|actual|expected):.*)', line)
    if m:
        print(m.group(1)[:200])
