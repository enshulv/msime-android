#include "support.h"

#include "msime/output.h"

using msime::Candidate;
namespace source = msime::source;

static Candidate word(const std::string &text, const char *from) {
    Candidate candidate;
    candidate.text = text;
    candidate.source = from;
    return candidate;
}

static std::string joined(const std::vector<msime::Listed> &listed) {
    std::string out;
    for (const auto &entry : listed) out += std::to_string(entry.word) + entry.text + " ";
    return out;
}

int main(int argc, char **argv) {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    const std::string tables = std::string(argc > 1 ? argv[1] : "../../app/src/main/assets/dict") + "/../opencc";
    msime::ShownText shown{msime::Converter::load(tables), msime::Region::Taiwan};
    msime::SessionOptions options;
    options.traditional = true;
    const auto plain = [](const Candidate &) { return std::string(); };

    CHECK(joined(shown.listing({word("头发", source::kQuanpin)}, options, plain)) == "0頭髮 ");
    CHECK(joined(shown.listing({word("发", source::kQuanpin)}, options, plain)) == "0發 0髮 ");
    CHECK(joined(shown.listing({word("发", source::kSentence)}, options, plain)) == "0發 ");
    CHECK(joined(shown.listing({word("发", source::kRaw)}, options, plain)) == "0发 ");
    CHECK(joined(shown.listing({word("發", source::kQuanpin), word("发", source::kQuanpin)}, options, plain)) ==
          "1發 1髮 ");
    CHECK(joined(shown.listing({word("发", source::kQuanpin)}, options,
                               [](const Candidate &) { return std::string("髮"); })) == "0髮 0發 ");
    const auto picked = shown.listing({word("发", source::kQuanpin)}, options, plain);
    CHECK(picked.size() == 2 && picked[0].standard && !picked[1].standard && picked[1].writing == "髮");
    options.traditional = false;
    CHECK(joined(shown.listing({word("发", source::kQuanpin), word("发", source::kEnglish)}, options, plain)) ==
          "0发 1发 ");
    return report();
}
