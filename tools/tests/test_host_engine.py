import contextlib
import io
import os
import subprocess
import sys
import tempfile
import threading
import unittest
from unittest import mock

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

    def build(self, broken=(), environment=None, link_code=0, meet=None):
        calls, errors = [], io.StringIO()

        def compiler(line, **options):
            calls.append(line)
            source = line[line.index("-c") + 1] if "-c" in line else ""
            failed = os.path.basename(source) in broken if source else bool(link_code)
            if meet and source:
                meet.wait()
            with open(line[-1], "w", encoding="utf-8") as handle:
                handle.write(source)
            kind = "error: broken" if failed else "warning: noisy"
            text = ("%s:1: %s\n" % (os.path.basename(source), kind)).encode() if source else b""
            return subprocess.CompletedProcess(line, int(failed), b"", text)

        with mock.patch.object(host_engine.subprocess, "run", compiler), mock.patch.dict(os.environ, environment or {}), \
                contextlib.redirect_stderr(errors):
            code = host_engine.build(self.root, os.path.join(self.root, "out.so"), os.path.join(self.root, "jdk"))
        return code, calls, errors.getvalue()

    def sources_and_headers(self):
        self.touch("jdk", "include", "jni.h")
        return [self.touch("engine", "src", name) for name in ("a.cpp", "b.cpp", "c.cpp")]

    def test_each_source_is_compiled_on_its_own_and_linked_once_in_the_same_order(self):
        found = self.sources_and_headers()
        code, calls, _ = self.build()
        self.assertEqual(0, code)
        compiled, linked = calls[:-1], calls[-1]
        found = [os.path.normpath(path) for path in found]
        self.assertEqual(found, sorted(os.path.normpath(line[line.index("-c") + 1]) for line in compiled))
        objects = {line[-1]: os.path.normpath(line[line.index("-c") + 1]) for line in compiled}
        self.assertEqual(found, [objects[part] for part in linked if part in objects])
        self.assertEqual(["-o", os.path.join(self.root, "out.so")], linked[-2:])
        self.assertEqual({tuple(line[:-4]) for line in compiled}, {tuple(linked[:-5])})
        self.assertFalse(os.path.exists(os.path.dirname(compiled[0][-1])))

    def test_one_source_that_does_not_compile_fails_the_build_and_shows_its_errors(self):
        self.sources_and_headers()
        code, calls, errors = self.build(broken=("a.cpp",))
        self.assertNotEqual(0, code)
        self.assertIn("a.cpp:1: error: broken", errors)
        self.assertTrue(errors.rstrip().splitlines()[-1].endswith("a.cpp"), errors)
        self.assertEqual([], [line for line in calls if "-c" not in line])
        self.assertFalse(os.path.exists(os.path.dirname(calls[0][-1])))

    def test_a_link_that_fails_fails_the_build(self):
        self.sources_and_headers()
        code, _, _ = self.build(link_code=1)
        self.assertNotEqual(0, code)

    def test_sources_are_compiled_at_the_same_time(self):
        self.sources_and_headers()
        self.touch("engine", "src", "d.cpp")
        code, _, _ = self.build(environment={"MSIME_BUILD_JOBS": "2"}, meet=threading.Barrier(2, timeout=20))
        self.assertEqual(0, code)

    def test_the_number_of_compilers_can_be_lowered(self):
        self.assertEqual(3, host_engine.job_count({"MSIME_BUILD_JOBS": "3"}))
        self.assertGreaterEqual(host_engine.job_count({}), 1)

    def test_the_library_is_built_against_the_jdk_and_its_platform_headers(self):
        platform = os.path.dirname(self.touch("jdk", "include", "linux", "jni_md.h"))
        line = host_engine.options(self.root, os.path.join(self.root, "jdk"))
        self.assertIn("-I" + platform, line)
        self.assertIn("-I" + os.path.join(self.root, "jdk", "include"), line)
        self.assertEqual(["g++", "-std=c++17", "-O2", "-shared", "-fPIC"], line[:5])


if __name__ == "__main__":
    unittest.main()
