#include "support.h"

#include "msime/lookup/fuzzy.h"

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    // ---------- fuzzy ----------
    {
        auto variants = msime::fuzzy_syllables("shi", msime::kFuzzySSh);
        bool has_si = false;
        for (const auto &v : variants) has_si = has_si || v == "si";
        CHECK(has_si);
        CHECK(msime::fuzzy_syllables("shi", 0).size() == 1);
    }
    return report();
}
