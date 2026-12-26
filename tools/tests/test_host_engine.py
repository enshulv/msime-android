import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import host_engine  # noqa: E402


class HostEngineTest(unittest.TestCase):
    def setUp(self):
        holder = tempfile.TemporaryDirectory()
        self.addCleanup(holder.cleanup)
        self.root = holder.name

    def touch(self, *parts):
        path = os.path.join(self.root, *parts)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        open(path, "w").close()
        return path

    def test_every_engine_and_bridge_source_is_compiled(self):
        expected = [self.touch("engine", "src", "session.cpp"), self.touch("engine", "src", "capi", "panels.cpp"),
                    self.touch("app", "src", "main", "cpp", "jni_bridge.cpp"),
                    self.touch("app", "src", "main", "cpp", "jni", "panels.cpp")]
        self.touch("engine", "src", "capi", "handle.h")
        self.touch("tests", "capi_test.cpp")
        found = [os.path.relpath(path, self.root).replace(os.sep, "/") for path in host_engine.sources(self.root)]
        self.assertEqual(sorted(os.path.relpath(path, self.root).replace(os.sep, "/") for path in expected),
                         sorted(found))

    def test_vendored_libraries_are_compiled_without_their_programs(self):
        expected = self.touch("engine", "third_party", "kenlm", "lm", "model.cc")
        self.touch("engine", "third_party", "kenlm", "lm", "build_binary_main.cc")
        self.assertEqual([os.path.normpath(expected)], [os.path.normpath(path) for path in host_engine.sources(self.root)])

    def test_the_library_is_built_against_the_jdk_and_its_platform_headers(self):
        platform = os.path.dirname(self.touch("jdk", "include", "linux", "jni_md.h"))
        line = host_engine.command(self.root, "out/libmsime.so", os.path.join(self.root, "jdk"))
        self.assertIn("-I" + platform, line)
        self.assertIn("-I" + os.path.join(self.root, "jdk", "include"), line)
        self.assertEqual(["-o", "out/libmsime.so"], line[-2:])


if __name__ == "__main__":
    unittest.main()
