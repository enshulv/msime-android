#include "support.h"

#include "msime/schemes/zhuyin.h"

#include <utility>

namespace {

using msime::KeyKind;
using msime::KeyOutcome;
using msime::KeyPlan;
using msime::KeyStroke;

constexpr msime::ZhuyinKeyState kEmpty{false, false, false, false, false};
constexpr msime::ZhuyinKeyState kOpen{true, true, false, false, false};
constexpr msime::ZhuyinKeyState kDone{true, false, true, true, false};
constexpr msime::ZhuyinKeyState kMixed{true, true, true, true, false};
constexpr msime::ZhuyinKeyState kUnlisted{true, false, true, false, false};
constexpr msime::ZhuyinKeyState kListed{true, false, true, true, true};

KeyPlan plan(const msime::ZhuyinKeyState &state, KeyKind kind, char ch = 0, bool shift = false, bool caps = false) {
    KeyStroke stroke;
    stroke.kind = kind;
    stroke.ch = ch;
    stroke.shift = shift;
    stroke.caps_lock = caps;
    return msime::plan_zhuyin_key(stroke, state);
}

KeyPlan ch(const msime::ZhuyinKeyState &state, char value, bool shift = false) {
    return plan(state, KeyKind::Char, value, shift);
}

bool passes(const KeyPlan &p) {
    return p.outcome == KeyOutcome::Pass && !p.commit && !p.erase && !p.clear && !p.type && p.text.empty();
}
bool commits_then_passes(const KeyPlan &p) {
    return p.outcome == KeyOutcome::Pass && p.commit && !p.type && p.text.empty();
}
bool types(const KeyPlan &p, char value) {
    return p.type == value && !p.commit && !p.erase && p.text.empty();
}
bool swallowed(const KeyPlan &p) {
    return p.outcome == KeyOutcome::Handled && !p.commit && !p.erase && !p.clear && !p.type && p.text.empty();
}

void empty_composition() {
    for (char key : std::string("abcdefghijklmnopqrstuvwxyz12589,./;-0")) {
        CHECK(types(ch(kEmpty, key), key) && ch(kEmpty, key).outcome == KeyOutcome::Handled);
        CHECK(passes(plan(kEmpty, KeyKind::Char, key, false, true)));
    }
    const std::pair<char, const char *> marks[] = {{'<', "，"}, {'>', "。"}, {'?', "？"}, {':', "："},
                                                   {'[', "「"}, {']', "」"}, {'{', "『"}, {'}', "』"}};
    for (const auto &[key, mark] : marks) {
        CHECK(ch(kEmpty, key).text == mark && ch(kEmpty, key).outcome == KeyOutcome::Handled);
        CHECK(!ch(kEmpty, key).commit);
        for (const auto &state : {kDone, kMixed, kOpen, kListed}) {
            const KeyPlan p = ch(state, key);
            CHECK(p.commit && p.text == mark && p.outcome == KeyOutcome::Handled && !p.type);
        }
    }
    for (char key : std::string("3467")) CHECK(passes(ch(kEmpty, key)));
    CHECK(passes(plan(kEmpty, KeyKind::Space)));
    CHECK(passes(ch(kEmpty, 'A', true)));
    CHECK(passes(plan(kEmpty, KeyKind::Numpad, '1')));
    for (KeyKind kind : {KeyKind::Enter, KeyKind::Backspace, KeyKind::Escape, KeyKind::Down, KeyKind::Tab,
                         KeyKind::Left, KeyKind::Delete, KeyKind::Other}) {
        CHECK(passes(plan(kEmpty, kind)));
    }
}

void list_closed() {
    for (const auto &state : {kOpen, kDone, kMixed}) {
        CHECK(types(ch(state, 's'), 's'));
        CHECK(types(ch(state, '8'), '8'));
    }
    for (char key : std::string("3467")) {
        CHECK(types(ch(kOpen, key), key));
        CHECK(types(ch(kMixed, key), key));
        CHECK(commits_then_passes(ch(kDone, key)));
    }
    CHECK(types(plan(kOpen, KeyKind::Space), ' '));
    CHECK(plan(kDone, KeyKind::Space).outcome == KeyOutcome::OpenList);
    CHECK(swallowed(plan(kUnlisted, KeyKind::Space)));
    CHECK(plan(kDone, KeyKind::Down).outcome == KeyOutcome::OpenList);
    CHECK(swallowed(plan(kOpen, KeyKind::Down)));
    for (const auto &state : {kOpen, kDone, kMixed}) {
        const KeyPlan enter = plan(state, KeyKind::Enter);
        CHECK(enter.commit && enter.outcome == KeyOutcome::Handled && enter.text.empty());
        CHECK(plan(state, KeyKind::Backspace).erase);
        CHECK(plan(state, KeyKind::Backspace).outcome == KeyOutcome::Handled);
        CHECK(plan(state, KeyKind::Escape).clear);
        CHECK(commits_then_passes(ch(state, 'A', true)));
        CHECK(commits_then_passes(plan(state, KeyKind::Numpad, '1')));
        CHECK(commits_then_passes(plan(state, KeyKind::Tab)));
        CHECK(commits_then_passes(ch(state, '!', true)));
        for (KeyKind kind : {KeyKind::Left, KeyKind::Right, KeyKind::Up, KeyKind::Home, KeyKind::End, KeyKind::Delete,
                             KeyKind::Insert, KeyKind::PageUp, KeyKind::PageDown}) {
            CHECK(swallowed(plan(state, kind)));
        }
        CHECK(passes(plan(state, KeyKind::Other)));
    }
}

void list_open() {
    for (char key = '1'; key <= '9'; ++key) {
        for (KeyKind kind : {KeyKind::Char, KeyKind::Numpad}) {
            const KeyPlan p = plan(kListed, kind, key);
            CHECK(p.outcome == KeyOutcome::SelectOnPage && p.ordinal == key - '0' && !p.type);
        }
    }
    CHECK(plan(kListed, KeyKind::Space).outcome == KeyOutcome::SelectHighlighted);
    CHECK(plan(kListed, KeyKind::Up).outcome == KeyOutcome::HighlightPrevious);
    CHECK(plan(kListed, KeyKind::Down).outcome == KeyOutcome::HighlightNext);
    CHECK(plan(kListed, KeyKind::PageUp).outcome == KeyOutcome::PreviousPage);
    CHECK(plan(kListed, KeyKind::PageDown).outcome == KeyOutcome::NextPage);
    CHECK(plan(kListed, KeyKind::Tab).outcome == KeyOutcome::NextPage);
    CHECK(plan(kListed, KeyKind::Tab, 0, true).outcome == KeyOutcome::PreviousPage);
    for (char key : std::string("a0,./;-")) {
        const KeyPlan p = ch(kListed, key);
        CHECK(p.outcome == KeyOutcome::CloseList && types(p, key));
    }
    CHECK(plan(kListed, KeyKind::Enter).commit);
    for (KeyKind kind : {KeyKind::Backspace, KeyKind::Escape}) {
        const KeyPlan p = plan(kListed, kind);
        CHECK(p.outcome == KeyOutcome::CloseList && !p.erase && !p.clear && !p.commit);
    }
    CHECK(commits_then_passes(ch(kListed, 'A', true)));
    CHECK(commits_then_passes(ch(kListed, '!', true)));
    for (KeyKind kind :
         {KeyKind::Left, KeyKind::Right, KeyKind::Home, KeyKind::End, KeyKind::Delete, KeyKind::Insert}) {
        CHECK(swallowed(plan(kListed, kind)));
    }
}

void modifiers_go_to_the_application() {
    for (const auto &state : {kEmpty, kOpen, kDone, kListed}) {
        for (bool alt : {false, true}) {
            KeyStroke stroke;
            stroke.kind = KeyKind::Char;
            stroke.ch = 'a';
            stroke.ctrl = !alt;
            stroke.alt = alt;
            CHECK(passes(msime::plan_zhuyin_key(stroke, state)));
        }
    }
}

} // namespace

int main() {
    empty_composition();
    list_closed();
    list_open();
    modifiers_go_to_the_application();
    return report();
}
