import os
import subprocess

SKIPPED_DIRS = {".git", ".gradle", ".kotlin", ".cxx", ".cache", "build", "__pycache__", ".idea", ".opencc-cache"}


HOOK_VARIABLES = ("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_COMMON_DIR", "GIT_OBJECT_DIRECTORY", "GIT_PREFIX",
                  "GIT_NAMESPACE", "GIT_ALTERNATE_OBJECT_DIRECTORIES")


def forget_hook_environment():
    for name in HOOK_VARIABLES:
        os.environ.pop(name, None)


class GitError(Exception):
    pass


def git(root, *args):
    result = subprocess.run(["git", "-C", root, "-c", "core.quotepath=off"] + list(args), capture_output=True)
    if result.returncode != 0:
        raise GitError(result.stderr.decode("utf-8", "replace").strip())
    return result.stdout


class Repo:
    def __init__(self, root):
        self.root = os.path.abspath(root)
        self._files = None
        self._texts = {}

    def path(self, relative):
        return os.path.join(self.root, *relative.split("/"))

    def exists(self, relative):
        return os.path.isfile(self.path(relative))

    def bytes(self, relative):
        with open(self.path(relative), "rb") as handle:
            return handle.read()

    def text(self, relative):
        if relative not in self._texts:
            self._texts[relative] = self.bytes(relative).decode("utf-8", "replace").replace("\r\n", "\n")
        return self._texts[relative]

    def files(self):
        if self._files is None:
            self._files = sorted(f for f in self._list() if self.exists(f))
        return self._files

    def under(self, prefix):
        return [f for f in self.files() if f.startswith(prefix.rstrip("/") + "/")]

    def _list(self):
        if os.path.exists(os.path.join(self.root, ".git")):
            try:
                out = git(self.root, "ls-files", "-z", "--cached", "--others", "--exclude-standard")
                return set(out.decode("utf-8").split("\0")) - {""}
            except (GitError, OSError):
                pass
        found = set()
        for directory, names, files in os.walk(self.root):
            names[:] = [n for n in names if n not in SKIPPED_DIRS]
            base = os.path.relpath(directory, self.root).replace(os.sep, "/")
            found.update(f if base == "." else base + "/" + f for f in files if f != "local.properties")
        return found


class Comparison:
    def __init__(self, repo, base):
        self.repo = repo
        self.commit = git(repo.root, "merge-base", base, "HEAD").decode().strip()

    def changes(self):
        out = git(self.repo.root, "diff", "--name-status", "--find-renames", "-z", self.commit)
        fields = out.decode("utf-8").split("\0")
        changes = []
        index = 0
        while index < len(fields) - 1:
            status = fields[index][0]
            if status in "RC":
                changes.append((status, fields[index + 1], fields[index + 2]))
                index += 3
            else:
                changes.append((status, fields[index + 1], fields[index + 1]))
                index += 2
        untracked = git(self.repo.root, "ls-files", "-z", "--others", "--exclude-standard").decode("utf-8")
        changes.extend(("A", name, name) for name in untracked.split("\0") if name)
        return [c for c in changes if c[0] != "M" or not self._same_content(c[2])]

    def _same_content(self, relative):
        return self.repo.exists(relative) and self.before(relative) == self.repo.bytes(relative).decode("utf-8", "replace")

    def listing(self, prefix):
        out = git(self.repo.root, "ls-tree", "-r", "-z", "--name-only", self.commit, "--", prefix)
        return [name for name in out.decode("utf-8").split("\0") if name]

    def before(self, relative):
        try:
            return git(self.repo.root, "show", "%s:%s" % (self.commit, relative)).decode("utf-8", "replace")
        except GitError:
            return None
