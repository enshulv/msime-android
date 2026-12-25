#include "output/english_spacing.h"
#include "support.h"

int main() {
    msime::SessionOptions english;
    english.mode = msime::InputMode::English;
    CHECK(msime::after_word("help", english) == "help ");
    CHECK(msime::after_word("3-dimensional", english) == "3-dimensional");
    CHECK(msime::after_word("students'", english) == "students'");
    CHECK(msime::after_word("a ", english) == "a ");
    CHECK(msime::after_word("a\t", english) == "a\t");
    CHECK(msime::after_word("", english) == "");

    msime::SessionOptions off = english;
    off.english_commit_with_space = false;
    CHECK(msime::after_word("help", off) == "help");

    msime::SessionOptions chinese;
    CHECK(msime::after_word("help", chinese) == "help");
    return report();
}
