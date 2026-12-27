#include "support.h"

#include "msime/capi/language_model.h"
#include "msime/resources/language_model.h"

#include <fstream>

using msime::LanguageModel;
using msime::LanguageState;

int main(int argc, char **argv) {
    std::ofstream("without_kenlm.lm", std::ios::binary) << "mmap lm http://kheafield.com/code format version 5\n";

    LanguageModel model;
    CHECK(!model.load("without_kenlm.lm"));
    CHECK(!model.loaded());
    CHECK(!model.knows("我"));
    CHECK(model.continuation({}, "我") == 0.0);
    LanguageState next;
    CHECK(model.advance(model.sentence_start(), "我", next) == 0.0);
    CHECK(model.sentence_start() == LanguageState{});
    CHECK(msime_language_model_open("without_kenlm.lm") == nullptr);

    {
        Fixture fixture(argc, argv, "without_kenlm");
        msime_set_language_model(fixture.s, nullptr);
        type_letters(fixture.s, "nihao");
        CHECK(has_candidate(fixture.s, "你好"));
    }
    std::remove("without_kenlm.lm");
    return report();
}
