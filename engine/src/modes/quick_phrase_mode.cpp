#include "modes/local_mode.h"

#include "msime/resources/dictionary.h"
#include "msime/utf8.h"

#include <algorithm>
#include <tuple>
#include <unordered_set>

namespace msime {

namespace {

constexpr size_t kListed = 100;

class QuickPhraseMode : public LocalMode {
  public:
    QuickPhraseMode() : LocalMode(Guide::QuickPhrase, &SchemeTraits::letter_modes, &SessionOptions::quick_phrase) {}

  protected:
    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        const std::string typed(code);
        std::vector<const QuickPhrase *> hits;
        if (const QuickPhrases *phrases = query.resources.phrases) {
            for (const auto &phrase : phrases->phrases()) {
                if (starts_with(to_lower_ascii(phrase.code), typed)) hits.push_back(&phrase);
            }
        }
        std::sort(hits.begin(), hits.end(), [](const QuickPhrase *a, const QuickPhrase *b) {
            return std::tie(b->weight, a->code, a->text) < std::tie(a->weight, b->code, b->text);
        });
        if (hits.size() > kListed) hits.resize(kListed);
        for (const auto *phrase : hits) offer(query, out, phrase->text, Source::QuickPhrase);
        offer_packed(query, typed, out);
    }

  private:
    void offer_packed(const Query &query, const std::string &typed, std::vector<Candidate> &out) const {
        const Dictionary *dictionary = query.resources.dictionary;
        if (!dictionary || !dictionary->pack_phrases()) return;
        std::vector<const PackPhrase *> hits;
        for (const auto &phrase : dictionary->pack_phrases()->rows()) {
            if (starts_with(phrase.code, typed)) hits.push_back(&phrase);
        }
        std::stable_sort(hits.begin(), hits.end(),
                         [](const PackPhrase *a, const PackPhrase *b) { return a->code < b->code; });
        std::unordered_set<std::string> listed;
        for (const auto &row : out) listed.insert(row.text);
        for (const auto *phrase : hits) {
            if (out.size() >= kListed) return;
            if (listed.insert(phrase->text).second) offer(query, out, phrase->text, Source::QuickPhrase);
        }
    }
};

} // namespace

std::unique_ptr<Mode> make_quick_phrase_mode() {
    return std::make_unique<QuickPhraseMode>();
}

} // namespace msime
