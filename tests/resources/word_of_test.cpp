#include "msime/resources/dictionary.h"
#include "msime/resources/word_of.h"
#include "support.h"

#include <vector>

int main() {
    msime::WordItem hello;
    hello.value = "Hello";

    std::vector<msime::WordItem> by_value{hello};
    for (const auto &found : by_value) CHECK(msime::word_of(found).value == "Hello");

    const std::vector<const msime::WordItem *> by_pointer{&hello};
    for (const auto &found : by_pointer) CHECK(&msime::word_of(found) == &hello);

    return report();
}
