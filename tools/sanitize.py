#!/usr/bin/env python3
import os
import sys
import tempfile

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import engine_build  # noqa: E402

FLAGS = "-fsanitize=address,undefined -fno-sanitize-recover=all -fno-omit-frame-pointer -g -O1"


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    with tempfile.TemporaryDirectory(prefix="msime-san-") as tree:
        engine_build.copy_tree(root, tree)
        code, output, _ = engine_build.run_tests(tree, FLAGS, {"SANITIZE": "1"})
    print(output if code else output[-6000:])
    return 1 if code else 0


if __name__ == "__main__":
    sys.exit(main())
