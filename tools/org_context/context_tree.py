"""仓库文件清单、配置与通配匹配：引用、联动、标注三组检查共用。"""
import re
import subprocess
import tomllib
from pathlib import Path

CONFIG_PATH = '.github/context.toml'
SKIPPED_PARTS = {'.git', 'node_modules', '__pycache__', '.gradle', '.kotlin', '.cxx', '.cache', 'build'}
BINARY_SUFFIXES = ('.png', '.jpg', '.jpeg', '.gif', '.webp', '.ico', '.ttf', '.otf', '.jar', '.aar', '.so', '.a',
                   '.zip', '.gz', '.xz', '.bin', '.dat', '.db', '.gguf', '.onnx', '.model', '.keystore', '.class')


class Tree:
    def __init__(self, root):
        self.root = Path(root)
        self.files = sorted(name for name in self._listed() if (self.root / name).is_file())
        self.file_set = set(self.files)
        self.directories = {'/'.join(parts[:depth]) for parts in (name.split('/') for name in self.files)
                            for depth in range(1, len(parts))}
        self._texts = {}

    def _listed(self):
        result = subprocess.run(['git', '-C', str(self.root), 'ls-files', '-z', '--cached', '--others',
                                 '--exclude-standard'], capture_output=True, check=False)
        if result.returncode == 0:
            return set(filter(None, result.stdout.decode('utf-8', errors='surrogateescape').split('\0')))
        return {path.relative_to(self.root).as_posix() for path in self.root.rglob('*')
                if path.is_file() and not SKIPPED_PARTS.intersection(path.relative_to(self.root).parts)}

    def text(self, name):
        if name not in self._texts:
            raw = (self.root / name).read_bytes()
            self._texts[name] = raw.decode('utf-8-sig', errors='replace').replace('\r\n', '\n')
        return self._texts[name]

    def matching(self, pattern):
        expression = glob(pattern)
        return [name for name in self.files if expression.match(name)]


def glob(pattern):
    """`*` 不跨目录，`**` 跨目录；以 `/` 结尾表示目录下全部；匹配到目录时也包含其下文件。"""
    if pattern.endswith('/'):
        pattern += '**'
    pieces = re.split(r'(\*\*/|\*\*|\*|\?)', pattern)
    wildcards = {'**/': r'(?:.*/)?', '**': r'.*', '*': r'[^/]*', '?': r'[^/]'}
    body = ''.join(wildcards.get(piece, re.escape(piece)) for piece in pieces)
    return re.compile(body + r'(?:/.*)?\Z')


def load_config(tree):
    if CONFIG_PATH not in tree.file_set:
        return None
    return tomllib.loads(tree.text(CONFIG_PATH))
