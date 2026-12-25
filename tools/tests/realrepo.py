import atexit
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

import project
from project import JAVA
from support import ROOT, run_checks

from checks.repo import Repo  # noqa: E402

NET = ("package %s\n\nimport java.net.URL\n\nfun send(text: String): String =\n"
       '    URL("https://example.invalid/?q=" + text).openConnection().toString()\n')
_template = None
OWN_DOCUMENTS = (".github/context.toml", ".github/ISSUE_TEMPLATE/")


def template():
    global _template
    if _template is None:
        root = tempfile.mkdtemp(prefix="msime-real-")
        atexit.register(shutil.rmtree, root, True)
        for path in Repo(ROOT).files():
            if path.startswith(("tools/", ".github/")) and not path.startswith(OWN_DOCUMENTS):
                target = os.path.join(root, path)
                os.makedirs(os.path.dirname(target), exist_ok=True)
                shutil.copyfile(os.path.join(ROOT, path), target)
        for path, text in project.FILES.items():
            target = os.path.join(root, path)
            os.makedirs(os.path.dirname(target), exist_ok=True)
            with open(target, "w", encoding="utf-8", newline="\n") as handle:
                handle.write(text)
        subprocess.run([sys.executable, "-B", os.path.join(root, "tools", "generate_settings.py")], cwd=root,
                       check=True, capture_output=True, env=dict(os.environ, PYTHONUTF8="1"))
        _git(root, "init", "-q", "-b", "main")
        _git(root, "add", "-A", "-f")
        _git(root, "commit", "-q", "-m", "chore: base")
        refs = os.path.join(root, ".git", "refs", "heads")
        shutil.copy(os.path.join(refs, "main"), os.path.join(refs, "base"))
        _template = root
    return _template


def _git(root, *args):
    return subprocess.run(
        ["git", "-C", root, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "-c", "core.autocrlf=false",
         "-c", "core.hooksPath=" + os.devnull] + list(args), check=True, capture_output=True).stdout


class RealRepoTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.root = template()

    def tearDown(self):
        _git(self.root, "reset", "-q", "--hard", "base")
        _git(self.root, "clean", "-q", "-fdx")

    def path(self, relative):
        return os.path.join(self.root, relative)

    def git(self, *args):
        return _git(self.root, *args)

    def read(self, relative):
        with open(self.path(relative), encoding="utf-8", newline="") as handle:
            return handle.read()

    def write(self, relative, text):
        os.makedirs(os.path.dirname(self.path(relative)), exist_ok=True)
        data = text if isinstance(text, bytes) else text.encode("utf-8")
        with open(self.path(relative), "wb") as handle:
            handle.write(data)

    def append(self, relative, text):
        self.write(relative, self.read(relative) + text)

    def replace(self, relative, old, new):
        text = self.read(relative)
        self.assertIn(old, text, relative)
        self.write(relative, text.replace(old, new, 1))

    def remove(self, relative):
        os.remove(self.path(relative))

    def generate(self):
        subprocess.run([sys.executable, "-B", self.path("tools/generate_settings.py")], cwd=self.root, check=True,
                       capture_output=True, env=dict(os.environ, PYTHONUTF8="1"))

    def report(self, base="base"):
        return run_checks(self.root, base=base)

    def assertBlocked(self, rule, needle="", base="base"):
        found = [str(f) for f in self.report(base).findings]
        matching = [f for f in found if "[%s]" % rule in f and needle in f]
        self.assertTrue(matching, "%s/%s 应当拦下，实际：%s" % (rule, needle, found))

    def assertClean(self, base="base"):
        self.assertEqual([], [str(f) for f in self.report(base).findings])
