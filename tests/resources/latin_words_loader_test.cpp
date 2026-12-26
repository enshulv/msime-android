#include "msime/resources/latin_words.h"
#include "support.h"

#include <string>
#include <vector>

using namespace msime;

static const LatinWord *word_of(const std::string &text) {
    for (const auto &word : latin_words()) {
        if (word.text == text) return &word;
    }
    return nullptr;
}

static std::vector<std::string> latin_after(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "latin") out.push_back(msime_candidate_text(s, i));
    }
    return out;
}

static bool offers(MsimeSession *s, const std::string &keys, const std::string &text) {
    for (const auto &found : latin_after(s, keys)) {
        if (found == text) return true;
    }
    return false;
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "latin_words_loader");
        MsimeSession *s = fixture.s;

        CHECK(latin_words().size() > 1000);
        const LatinWord *shirt = word_of("T恤");
        CHECK(shirt != nullptr);
        if (shirt) {
            CHECK((shirt->units == std::vector<std::string>{"t", "xu"}));
            CHECK(!shirt->whole_only);
            CHECK(shirt->weight > 0);
        }
        const LatinWord *plate = word_of("浙E");
        CHECK(plate != nullptr && plate->whole_only);

        CHECK(offers(s, "txu", "T恤"));
        CHECK(offers(s, "kalaok", "卡拉OK"));
        CHECK(offers(s, "upan", "U盘"));
        CHECK(latin_after(s, "i").empty());
        CHECK(latin_after(s, "v").empty());
        CHECK(latin_after(s, "u").empty());
    }
    return report();
}
