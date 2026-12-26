#include "msime/types/input.h"
#include "msime/types/key_stroke.h"
#include "support.h"

#include <initializer_list>

using namespace msime;

namespace {

template <class Enum> void expect_numbers(std::initializer_list<Enum> members) {
    int number = 0;
    for (const Enum member : members) CHECK(static_cast<int>(member) == number++);
}

} // namespace

int main() {
    expect_numbers<InputScheme>(
        {InputScheme::Quanpin, InputScheme::Shuangpin, InputScheme::NineKey, InputScheme::Wubi, InputScheme::Zhuyin});
    expect_numbers<KeyKind>({KeyKind::Char, KeyKind::Space, KeyKind::Enter, KeyKind::Backspace, KeyKind::Escape,
                             KeyKind::Tab, KeyKind::Up, KeyKind::Down, KeyKind::Left, KeyKind::Right, KeyKind::Home,
                             KeyKind::End, KeyKind::Delete, KeyKind::Insert, KeyKind::PageUp, KeyKind::PageDown,
                             KeyKind::Numpad, KeyKind::Other});
    expect_numbers<KeyOutcome>({KeyOutcome::Pass, KeyOutcome::Handled, KeyOutcome::OpenList, KeyOutcome::CloseList,
                                KeyOutcome::SelectHighlighted, KeyOutcome::SelectOnPage, KeyOutcome::HighlightPrevious,
                                KeyOutcome::HighlightNext, KeyOutcome::PreviousPage, KeyOutcome::NextPage});
    return report();
}
