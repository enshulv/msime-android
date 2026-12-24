#include "support.h"

#include "msime/punctuation.h"

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    // ---------- punctuation ----------
    {
        msime::PunctuationPolicy policy;
        CHECK(policy.translate(',') == "，");
        CHECK(policy.translate('.') == "。");
        CHECK(policy.translate('"') == "“");
        CHECK(policy.translate('"') == "”");
        CHECK(policy.translate('<') == "《");
        CHECK(policy.translate('<') == "〈");
        CHECK(policy.translate('>') == "〉");
        CHECK(policy.translate('>') == "》");
    }
    return report();
}
