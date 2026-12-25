import contextlib
import io
import os
import re
import sys
import tempfile
import unittest

TOOLS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROOT = os.path.dirname(TOOLS)
sys.path.insert(0, TOOLS)

import test_shard  # noqa: E402

SHARDS = 2


class ShardTest(unittest.TestCase):
    def setUp(self):
        holder = tempfile.TemporaryDirectory()
        self.addCleanup(holder.cleanup)
        self.root = holder.name

    def write(self, path, text):
        full = os.path.join(self.root, "app", "src", "test", path)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, "w", encoding="utf-8") as handle:
            handle.write(text)

    def split(self):
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            return test_shard.run(self.root, ["0", "2"])

    def groups(self):
        return [test_shard.group(self.root, shard, SHARDS) for shard in range(SHARDS)]

    def test_every_declared_class_is_in_exactly_one_group(self):
        for number in range(12):
            self.write("kotlin/a/b/C%dTest.kt" % number, "package a.b\n\nclass C%dTest {\n}\n" % number)
        self.write("java/a/JavaTest.java", "package a;\n\npublic final class JavaTest {\n}\n")
        self.write("kotlin/a/Several.kt", "package a\n\n@RunWith(X::class)\n@Config(sdk = [34]) class One\n\n"
                   "internal abstract class Two\n\nobject Three\n\n    class Nested\n")
        first, second = self.groups()
        everything = test_shard.classes(self.root)
        self.assertEqual({"a.b.C%dTest" % n for n in range(12)} | {"a.JavaTest", "a.One", "a.Two", "a.Three"},
                         set(everything))
        self.assertEqual(sorted(everything), sorted(first + second))
        self.assertEqual(set(), set(first) & set(second))
        self.assertTrue(first and second)

    def test_a_new_class_lands_in_one_group_without_moving_the_others(self):
        self.write("kotlin/a/ATest.kt", "package a\n\nclass ATest\n")
        before = self.groups()
        self.write("kotlin/a/BTest.kt", "package a\n\nclass BTest\n")
        after = self.groups()
        self.assertEqual(1, sum("a.BTest" in found for found in after))
        for old, new in zip(before, after):
            self.assertEqual(old, [name for name in new if name != "a.BTest"])

    def test_a_group_leaves_out_exactly_the_classes_of_the_other(self):
        for name in ("ATest", "BTest", "CTest", "DTest"):
            self.write("kotlin/a/%s.kt" % name, "package a\n\nclass %s\n" % name)
        for shard in range(SHARDS):
            others = [name for other in range(SHARDS) if other != shard
                      for name in test_shard.group(self.root, other, SHARDS)]
            expected = [pattern for name in sorted(others)
                        for pattern in ("a/%s.class" % name[2:], "a/%s$*.class" % name[2:])]
            self.assertEqual(expected, test_shard.excluded(self.root, shard, SHARDS))

    def test_the_groups_of_this_repository_cover_every_test_file(self):
        groups = [set(test_shard.group(ROOT, shard, SHARDS)) for shard in range(SHARDS)]
        self.assertEqual(set(test_shard.classes(ROOT)), set().union(*groups))
        self.assertEqual(set(), groups[0] & groups[1])
        for folder, _, names in os.walk(os.path.join(ROOT, "app", "src", "test")):
            for name in names:
                with open(os.path.join(folder, name), encoding="utf-8", errors="replace") as handle:
                    if not re.search(r"@Test\b", handle.read()):
                        continue
                stem = os.path.splitext(name)[0]
                with self.subTest(name):
                    self.assertTrue(any(found.rsplit(".", 1)[1] == stem for found in set().union(*groups)))

    def test_a_test_class_no_group_would_list_is_red(self):
        self.write("kotlin/a/Plain.kt", "package a\n\nclass Plain {\n    @Test fun t() = Unit\n}\n")
        self.assertEqual([], test_shard.unlisted(self.root))
        self.assertEqual(0, self.split())
        self.write("kotlin/a/Odd.kt", "package a\n\n@[Suppress(\"unused\")] class Odd {\n"
                   "    @Test fun t() = Unit\n}\n")
        self.assertEqual(["a.Odd"], test_shard.unlisted(self.root))
        self.assertEqual(1, self.split())

    def test_a_class_literal_or_a_comment_is_not_taken_for_a_test_class(self):
        self.write("kotlin/a/ATest.kt", "package a\n\n@RunWith(Runner::class)\nclass ATest {\n"
                   "@Test fun t() = assertEquals(Other::class, type)\n}\n")
        self.assertEqual([], test_shard.unlisted(self.root))

    def test_annotation_and_inline_classes_beside_tests_are_listed(self):
        self.write("kotlin/a/ATest.kt", "package a\n\nannotation class Slow\n\ninternal inline class Id(val v: Int)\n\n"
                   "class ATest {\n    @Test fun t() = Unit\n}\n")
        self.assertEqual([], test_shard.unlisted(self.root))

    def test_every_test_class_of_this_repository_is_listed(self):
        self.assertEqual([], test_shard.unlisted(ROOT))

    def test_the_workflow_runs_every_group_once(self):
        with open(os.path.join(ROOT, ".github", "workflows", "ci.yml"), encoding="utf-8") as handle:
            text = handle.read()
        matrix = re.search(r"shard: \[([^\]]*)\]", text).group(1)
        total = int(re.search(r"tools/test_shard\.py \$\{\{ matrix\.shard \}\} (\d+)", text).group(1))
        self.assertEqual(list(range(total)), [int(value) for value in matrix.split(",")])
        self.assertEqual(SHARDS, total)


if __name__ == "__main__":
    unittest.main()
