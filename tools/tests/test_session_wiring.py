import os
import unittest

from support import RepoTest, run_checks

SESSION = "engine/src/session.cpp"
ASSEMBLY = """\
#include "msime/session.h"

#include "modes/mode.h"
#include "schemes/scheme.h"

bool words_only(const SessionOptions &options) {
    return options.mode == InputMode::English;
}

// 'u' opens the v mode
void Session::space() { press(' '); }
bool Session::enter_mode(char letter) { return letter != '\\0' && modes.enter(letter); }
"""


class SessionWiringTest(RepoTest):
    def session(self, added="", path=SESSION):
        self.write(path, ASSEMBLY + added + "\n")

    def assertWiring(self, added, needle, **where):
        self.session(added, **where)
        self.assertBlocked("session-wiring", needle)

    def test_calling_modes_and_schemes_through_their_interfaces_is_allowed(self):
        self.session()
        self.assertClean(rule="session-wiring")

    def test_the_header_of_one_mode_or_scheme_is_blocked(self):
        for header in ("modes/local_mode.h", "schemes/helpcode_parse.h", "msime/schemes/zhuyin.h",
                       "msime/modes/v_mode.h"):
            with self.subTest(header):
                self.assertWiring('#include "%s"' % header, header)

    def test_naming_one_mode_or_scheme_is_blocked(self):
        for line in ("EmojiMode emoji;", "std::unique_ptr<ZhuyinScheme> own;", "auto own = make_v_mode();",
                     "auto own = make_wubi_scheme();"):
            with self.subTest(line):
                self.assertWiring(line, "具体的")

    def test_a_second_branch_on_the_input_state_is_blocked(self):
        self.assertWiring("bool japanese(InputMode mode) { return mode == InputMode::Japanese; }", "InputMode::")

    def test_a_trigger_character_is_blocked(self):
        for literal in ("'u'", "'\\''", "';'"):
            with self.subTest(literal):
                self.assertWiring("bool opens(char key) { return key == %s; }" % literal, "按键字符")

    def test_a_split_off_session_file_is_checked_too(self):
        self.assertWiring("bool opens(char key) { return key == 'v'; }", "按键字符", path="engine/src/session/keys.cpp")

    def test_other_engine_files_are_not_session_files(self):
        self.write("engine/src/sessions.cpp", "bool opens(char key) { return key == 'v'; }\n")
        self.assertClean(rule="session-wiring")

    def test_a_renamed_session_implementation_is_still_checked(self):
        os.remove(os.path.join(self.root, SESSION))
        self.assertWiring("std::string Session::opens(char key) { return key == 'v' ? \"v\" : \"\"; }", "按键字符",
                          path="engine/src/talk/talk.cpp")

    def test_naming_a_mode_by_its_guide_is_blocked(self):
        self.assertWiring("bool command(char mode) { return mode == letter_of(Guide::Command); }", "Guide::")

    def test_a_session_that_cannot_be_found_is_blocked(self):
        os.remove(os.path.join(self.root, SESSION))
        self.assertBlocked("session-wiring", "tools/checks/session_wiring.py")

    def test_calling_a_session_from_elsewhere_does_not_make_a_file_part_of_it(self):
        self.write("engine/src/capi.cpp", "void feed(Session &session) {\n    session.input_letter('v');\n}\n")
        self.assertClean(rule="session-wiring")

RELEASE_COMMAND = """\
std::string release_command(Session &session, char key) {
    if (session.reading().mode != letter_of(Guide::Command)) return {};
    std::string typed = session.composition().literal();
    const bool bare_digit = typed.size() == 1 && is_ascii_digit(key);
    if (!bare_digit && !(key >= 'A' && key <= 'Z')) return {};
    session.clear_composition();
    return typed;
}
"""


class CapiWiringTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write("engine/include/msime/capi.h", "#pragma once\n")
        self.states("capi.cpp", 2)

    def states(self, name, count):
        self.write("engine/src/" + name, "bool english(InputMode m) { return m == InputMode::English; }\n" * count)

    def test_the_branches_already_there_are_kept(self):
        self.assertClean(rule="capi-wiring")

    def test_a_key_rule_written_into_the_c_api_is_blocked(self):
        self.write("engine/src/capi/command_keys.cpp", RELEASE_COMMAND)
        self.assertBlocked("capi-wiring", "Guide::")

    def test_one_more_branch_on_the_input_state_is_blocked(self):
        for name, count in (("capi.cpp", 3), ("capi/seeds.cpp", 1)):
            with self.subTest(name):
                self.states(name, count)
                self.assertBlocked("capi-wiring", "engine/src/" + name)

    def test_fewer_branches_are_only_noted(self):
        self.states("capi.cpp", 1)
        report = run_checks(self.root)
        self.assertEqual([], [str(f) for f in report.findings if f.rule == "capi-wiring"])
        self.assertTrue(any("engine/src/capi.cpp" in note for note in report.notes), report.notes)

    def test_a_c_api_that_cannot_be_found_is_blocked(self):
        os.remove(os.path.join(self.root, "engine/src/capi.cpp"))
        self.assertBlocked("capi-wiring", "tools/checks/session_wiring.py")


if __name__ == "__main__":
    unittest.main()
