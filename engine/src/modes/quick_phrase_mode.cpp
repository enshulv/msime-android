#include "modes/local_mode.h"

#include "msime/utf8.h"

#include <algorithm>
#include <tuple>

namespace msime {

namespace {

constexpr size_t kListed = 100;

class QuickPhraseMode : public LocalMode {
  public:
    QuickPhraseMode() : LocalMode(Guide::QuickPhrase, &SchemeTraits::letter_modes, &SessionOptions::quick_phrase) {}

  protected:
    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        const QuickPhrases *phrases = query.resources.phrases;
        if (!phrases) return;
        const std::string typed(code);
        std::vector<const QuickPhrase *> hits;
        for (const auto &phrase : phrases->phrases()) {
            if (starts_with(to_lower_ascii(phrase.code), typed)) hits.push_back(&phrase);
        }
        std::sort(hits.begin(), hits.end(), [](const QuickPhrase *a, const QuickPhrase *b) {
            return std::tie(b->weight, a->code, a->text) < std::tie(a->weight, b->code, b->text);
        });
        if (hits.size() > kListed) hits.resize(kListed);
        for (const auto *phrase : hits) offer(query, out, phrase->text, Source::QuickPhrase);
    }
};

} // namespace

std::unique_ptr<Mode> make_quick_phrase_mode() {
    return std::make_unique<QuickPhraseMode>();
}

} // namespace msime
