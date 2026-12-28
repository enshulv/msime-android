import subprocess, re
def git(*a, data=None):
    r = subprocess.run(['git', *a], input=data, capture_output=True)
    if r.returncode: raise SystemExit((a, r.stderr.decode(errors='replace')))
    return r.stdout
def hunks():
    untracked = git('ls-files', '--others', '--exclude-standard', 'app', 'docs', 'tests').decode().split()
    if untracked: git('add', '-N', '--', *untracked)
    d = git('diff', '-U0', '--no-renames', '--binary')
    out = []
    for block in re.split(rb'(?m)^(?=diff --git )', d):
        if not block: continue
        parts = re.split(rb'(?m)^(?=@@ )', block)
        head, hs = parts[0], parts[1:]
        name = head.split(b'\n')[0].split(b' b/')[1].decode()
        for h in hs: out.append((name, head, h))
    return out
def key(name, h): return (name, h.split(b'\n', 1)[1])
initial = hunks()
ids = [key(n, h) for n, _, h in initial]
base = lambda n: n.rsplit('/', 1)[-1]
main = [i for i, (n, _, _) in enumerate(initial) if n.startswith(('app/src/main', 'docs', 'tests/e2e'))]
order = {i: k for k, i in enumerate(main)}
num = {k: i for i, k in order.items()}
def H(*rs):
    s = []
    for r in rs:
        a, b = (r, r) if isinstance(r, int) else r
        s += [ids[num[k]] for k in range(a, b + 1)]
    return s
def F(*names): return [ids[i] for i, (n, _, _) in enumerate(initial) if base(n) in names]
commits = [
    ("style(candidates): drop dividers and mark the first candidate with the accent colour",
     H((29, 39), 41, 82) + F('CandidateStripTest.kt'), "docs/features/toolbar-and-keyboard.md"),
    ("feat(keyboard): keep the spelling and the height when candidates expand",
     H(16, 19, (22, 28), 40, 83) + F('SurfaceTest.kt', 'LandscapeMenuHeightTest.kt'), "docs/features/toolbar-and-keyboard.md"),
    ("feat(keyboard): stop held delete at the empty composition",
     H(2, 3, 7, 67, 69, 81, 85, 86) + F('SlideThenHoldTest.kt'), "docs/features/toolbar-and-keyboard.md、docs/features/android-shell.md"),
    ("feat(keyboard): open a digits and marks page from the ?123 key",
     H(0, 1, 5, 6, 15, 17, 18, 20, 21, 42, (61, 66), (73, 75), 77, 78) + F('KeyboardLayoutsTest.kt', 'layout-qwerty.txt', 'layout-nine-key.txt'), None),
    ("style(keyboard): raise a larger key preview above the finger",
     H((46, 48), 60) + F('KeyPreviewTest.kt'), None),
    ("feat(keyboard): make long presses type the printed symbol and offer marks directly",
     H(4, (8, 14), (43, 45), (49, 59), 68, (70, 72), 76, 79, 80, 84, 87, (88, 94)), "docs/features/toolbar-and-keyboard.md、docs/features/android-shell.md、docs/features/unified-panel.md"),
]
for n, (title, wanted, doc) in enumerate(commits):
    last = n == len(commits) - 1
    now = hunks()
    chosen = [(nm, hd, h) for nm, hd, h in now if last or key(nm, h) in wanted]
    patch = b''; seen = None
    for nm, hd, h in chosen:
        if nm != seen: patch += hd; seen = nm
        patch += h
    git('apply', '--cached', '--unidiff-zero', '--whitespace=nowarn', '-', data=patch)
    msg = title + "\n\n" + ("文档：已更新 " + doc if doc else "文档：不需要，行为说明随本批末笔一起写入规格") + "\n"
    git('commit', '--no-verify' if False else '-q', '-F', '-', data=msg.encode())
    print(git('log', '-1', '--format=%h %s').decode().strip(), len(chosen))
