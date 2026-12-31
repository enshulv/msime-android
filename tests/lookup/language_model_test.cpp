#include "language_support.h"

#include "msime/resources/language_model.h"

#include <cmath>
#include <iterator>

using msime::LanguageModel;
using msime::LanguageState;

namespace {

bool near(double actual, double expected) {
    return std::fabs(actual - expected) < 0.05;
}

std::string read_file(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    return std::string(std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>());
}

} // namespace

int main() {
    const std::string binary = build_model("lm_load", {{{"我", -1.0}, {"想", -2.0}}, {{"我 想", -0.25}}});

    LanguageModel model;
    CHECK(!model.loaded());
    CHECK(!model.knows("我"));
    LanguageState unused;
    CHECK(model.advance(model.sentence_start(), "我", unused) == 0.0);

    CHECK(model.load(binary));
    CHECK(model.loaded());
    CHECK(model.knows("我"));
    CHECK(!model.knows("你"));
    CHECK(near(model.continuation({}, "我"), -1.0));
    CHECK(near(model.continuation({"我"}, "想"), -0.25));
    CHECK(model.continuation({}, "你") < -10.0);

    LanguageState first;
    LanguageState again;
    model.advance(model.sentence_start(), "我", first);
    model.advance(model.sentence_start(), "我", again);
    CHECK(first == again);
    model.advance(model.sentence_start(), "想", again);
    CHECK(!(first == again));

    CHECK(!model.load("lm_missing.lm"));
    CHECK(!model.loaded());

    {
        std::ofstream("lm_garbage.lm", std::ios::binary) << "definitely not a language model, only some text bytes";
        std::ofstream("lm_empty.lm", std::ios::binary);
        write_arpa("lm_text.arpa", {{{"我", -1.0}}, {}});
        const std::string bytes = read_file(binary);
        std::ofstream("lm_cut.lm", std::ios::binary) << bytes.substr(0, bytes.size() / 2);
        std::ofstream("lm_header.lm", std::ios::binary) << bytes.substr(0, 100);
    }
    for (const char *path : {"lm_garbage.lm", "lm_empty.lm", "lm_text.arpa", "lm_cut.lm", "lm_header.lm"}) {
        CHECK(model.load(binary));
        CHECK(!model.load(path));
        CHECK(!model.loaded());
        std::remove(path);
    }
    std::remove(binary.c_str());
    return report();
}
