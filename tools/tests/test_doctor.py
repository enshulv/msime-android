import os
import unittest

from support import ROOT

import doctor  # noqa: E402

SDK = "/sdk"

LINUX_OUTPUT = {
    "git": "git version 2.43.0",
    "bash": "GNU bash, version 5.2.21(1)-release",
    "cmake": "cmake version 3.28.3",
    "make": "GNU Make 4.3",
    "g++": "g++ (Ubuntu 13.3.0) 13.3.0",
    "gcov": "gcov (Ubuntu 13.3.0) 13.3.0",
    "java": 'openjdk version "17.0.11" 2024-04-16',
    "javac": "javac 17.0.11",
    "clang-format-18": "Ubuntu clang-format version 18.1.3",
    "ktlint": "ktlint version 1.8.0",
    "curl": "curl 8.5.0",
    "adb": "Android Debug Bridge version 1.0.41",
    "emulator": "Android emulator version 35.1.20.0",
}


class FakeMachine:
    def __init__(self, system="linux", outputs=None, sdk=True, python=(3, 12, 3)):
        self.system = system
        self.python = python
        self.outputs = dict(LINUX_OUTPUT if outputs is None else outputs)
        self.env = {"ANDROID_HOME": SDK} if sdk else {}
        self.dirs = set()
        if sdk:
            for part in ("", "/platforms/android-34", "/cmake/3.22.1", "/licenses", "/ndk", "/ndk/26.1.10909125",
                         "/system-images/android-34/default/x86_64"):
                self.dirs.add(SDK + part)

    def which(self, name):
        return "/bin/" + name if name in self.outputs else None

    def output(self, args):
        name = args[0].rsplit("/", 1)[-1]
        return self.outputs.get(name)

    def isdir(self, path):
        return path.replace("\\", "/").rstrip("/") in self.dirs

    def read(self, path):
        return None


def examine(machine):
    return {item.name: item for item in doctor.examine(machine, ROOT)}


class DoctorTest(unittest.TestCase):
    def test_complete_machine_passes(self):
        items = doctor.examine(FakeMachine(), ROOT)
        self.assertEqual([], [i.name for i in items if i.state != doctor.OK])
        self.assertEqual(0, doctor.exit_code(items))

    def test_missing_compiler_is_reported_with_install_command(self):
        machine = FakeMachine()
        del machine.outputs["g++"]
        item = examine(machine)["C++ 编译器"]
        self.assertEqual(doctor.MISSING, item.state)
        self.assertIn("apt install", item.install)
        self.assertEqual(1, doctor.exit_code(doctor.examine(machine, ROOT)))

    def test_old_python_is_wrong_version(self):
        item = examine(FakeMachine(python=(3, 10, 12)))["Python"]
        self.assertEqual(doctor.WRONG, item.state)
        self.assertIn("3.10.12", item.found)

    def test_jdk_outside_range_is_wrong_version(self):
        for banner in ('openjdk version "11.0.2"', 'openjdk version "25" 2025-09-16', 'java version "1.8.0_391"'):
            machine = FakeMachine()
            machine.outputs["java"] = banner
            self.assertEqual(doctor.WRONG, examine(machine)["JDK"].state, banner)

    def test_old_cmake_and_other_clang_format_are_wrong_versions(self):
        machine = FakeMachine()
        machine.outputs["cmake"] = "cmake version 3.16.3"
        machine.outputs["clang-format-18"] = "clang-format version 17.0.6"
        found = examine(machine)
        self.assertEqual(doctor.WRONG, found["CMake"].state)
        self.assertEqual(doctor.WRONG, found["clang-format"].state)

    def test_a_program_that_cannot_run_counts_as_missing(self):
        machine = FakeMachine()
        machine.outputs["git"] = None
        self.assertEqual(doctor.MISSING, examine(machine)["git"].state)

    def test_missing_sdk_reports_every_sdk_item_and_fails(self):
        items = examine(FakeMachine(sdk=False))
        self.assertEqual(doctor.MISSING, items["Android SDK"].state)
        self.assertNotIn("SDK 平台", items)

    def test_missing_sdk_package_names_the_sdkmanager_argument(self):
        machine = FakeMachine()
        machine.dirs.discard(SDK + "/platforms/android-34")
        item = examine(machine)["SDK 平台"]
        self.assertEqual(doctor.MISSING, item.state)
        self.assertIn('"platforms;android-34"', item.install)

    def test_either_emulator_image_counts_and_the_end_to_end_one_is_suggested(self):
        machine = FakeMachine()
        image = SDK + "/system-images/android-34/default/x86_64"
        machine.dirs.discard(image)
        self.assertIn("google_apis", examine(machine)["系统镜像"].install)
        machine.dirs.add(image.replace("/default/", "/google_apis/"))
        self.assertEqual(doctor.OK, examine(machine)["系统镜像"].state)

    def test_missing_device_tools_do_not_fail(self):
        machine = FakeMachine()
        for name in ("adb", "emulator"):
            del machine.outputs[name]
        items = doctor.examine(machine, ROOT)
        self.assertEqual(0, doctor.exit_code(items))
        self.assertEqual(doctor.MISSING, {i.name: i for i in items}["adb"].state)

    def test_native_windows_sends_engine_tests_to_wsl_without_failing(self):
        outputs = {k: v for k, v in LINUX_OUTPUT.items() if k not in ("g++", "gcov", "make", "cmake")}
        items = doctor.examine(FakeMachine("win32", outputs), ROOT)
        found = {i.name: i for i in items}
        self.assertEqual(doctor.UNSUPPORTED, found["C++ 编译器"].state)
        self.assertIn("WSL", found["C++ 编译器"].install)
        self.assertEqual(0, doctor.exit_code(items))

    def test_macos_llvm_gcov_is_flagged_but_does_not_fail(self):
        machine = FakeMachine(system="darwin")
        machine.outputs["gcov"] = "Apple LLVM version 15.0.0"
        items = doctor.examine(machine, ROOT)
        self.assertEqual(doctor.WRONG, {i.name: i for i in items}["gcov"].state)
        self.assertEqual(0, doctor.exit_code(items))

    def test_each_system_gets_its_own_install_command(self):
        for system, marker in (("linux", "apt"), ("darwin", "brew"), ("win32", "winget")):
            machine = FakeMachine(system, {})
            self.assertIn(marker, examine(machine)["git"].install, system)

    def test_versions_come_from_the_repository_files(self):
        with open(os.path.join(ROOT, "app", "build.gradle.kts"), encoding="utf-8") as handle:
            build = handle.read()
        wanted = doctor.wanted_versions(ROOT)
        self.assertIn("compileSdk = %s" % wanted["platform"], build)
        self.assertIn('version = "%s"' % wanted["sdk_cmake"], build)

    def test_report_lists_state_and_install_command(self):
        machine = FakeMachine()
        del machine.outputs["g++"]
        text = doctor.report(doctor.examine(machine, ROOT))
        self.assertIn("[缺失] C++ 编译器", text)
        self.assertIn("装：", text)


if __name__ == "__main__":
    unittest.main()
