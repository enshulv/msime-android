#include "modes/mode.h"
#include "msime/learning/user_dictionary.h"
#include "query/english_listing.h"

#include "learning/english_words.h"
#include "msime/resources/t9_index.h"
#include "msime/resources/word_of.h"
#include "msime/utf8.h"

#include <cmath>

namespace msime {

namespace {

Candidate word_candidate(const std::string &text, const std::string &key, int32_t weight, int consumed) {
    Candidate candidate;
    candidate.text = text;
    candidate.key = key;
    candidate.source = Source::English;
    candidate.consumed_raw = consumed;
    candidate.weight = weight;
    return candidate;
}

double learned_weight(const UserDictionary *user, const Candidate &candidate) {
    if (!user) return candidate.weight;
    const int64_t weight = user->effective(DictionaryKind::English, candidate.key, candidate.text, candidate.weight);
    return static_cast<double>(weight) / learning::kWeightUnit;
}
constexpr size_t kGridLimit = 96;
constexpr size_t kPhraseLimit = 1000;

RecordedWords recorded_words(const UserDictionary *user, const std::string &typed) {
    RecordedWords out;
    if (!user) return out;
    for (const UserWord *word : user->records_with_prefix(DictionaryKind::English, to_lower_ascii(typed))) {
        out.emplace(word->key, word->value);
    }
    return out;
}

class EnglishMode : public Mode {
  public:
    std::optional<KeyAction> key(const ModeContext &context, const CompositionView &, char ch) const override {
        if (context.options.mode != InputMode::English || context.traits.grid_keys || ch != '\'') return std::nullopt;
        return KeyAction::Reject;
    }

    std::optional<std::string> preedit(const ModeContext &context, const CompositionView &composition) const override {
        if (context.options.mode != InputMode::English) return std::nullopt;
        return composition.literal();
    }

    std::optional<SpaceAction> space(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const override {
        if (context.options.mode != InputMode::English) return std::nullopt;
        if (composition.keys.empty()) return SpaceAction::Idle;
        return context.traits.grid_keys && !candidates.empty() ? SpaceAction::SelectFirst : SpaceAction::CommitRaw;
    }

    std::optional<SpaceAction> enter(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &) const override {
        if (context.options.mode != InputMode::English || composition.keys.empty()) return std::nullopt;
        return SpaceAction::CommitRaw;
    }

    bool query(const Query &query, std::vector<Candidate> &out) const override {
        if (query.options.mode != InputMode::English) return false;
        const std::string &raw = query.composition.keys;
        const int length = static_cast<int>(raw.size());
        const Dictionary *english = query.resources.english;
        if (query.traits.grid_keys) {
            query_grid(query, out);
            if (out.empty()) {
                Candidate row;
                row.text = raw;
                row.key = raw;
                row.source = Source::Raw;
                row.consumed_raw = length;
                out.push_back(std::move(row));
            }
        } else {
            const std::vector<Candidate> matched = phrases_for(query);
            if (english && english->loaded()) {
                const auto found = english->lookup_raw_prefix(raw, english->size());
                const std::string &typed = query.composition.literal();
                for (const WordItem *word : listable_words(found, recorded_words(query.resources.user, raw), typed,
                                                           ahead_of_words(matched, typed))) {
                    const auto &item = *word;
                    out.push_back(word_candidate(item.value, item.key, item.weight, length));
                    out.back().score = learned_weight(query.resources.user, out.back());
                }
            }
            if (query.resources.user) {
                for (const UserWord *word : learning::english_words(*query.resources.user, to_lower_ascii(raw))) {
                    out.push_back(word_candidate(word->value, word->key, 0, length));
                    out.back().score = learned_weight(query.resources.user, out.back());
                    out.back().is_user = true;
                }
            }
            out.insert(out.end(), matched.begin(), matched.end());
        }
        return true;
    }

  private:
    std::vector<Candidate> phrases_for(const Query &query) const {
        std::vector<Candidate> out;
        const Dictionary *english = query.resources.english;
        const EnglishPhrases *phrases = english ? english->phrases() : nullptr;
        if (!phrases) return out;
        const std::string &raw = query.composition.keys;
        for (auto &found : phrases->matching(to_lower_ascii(raw), kPhraseLimit)) {
            out.push_back(word_candidate(found.text, found.letters, 0, static_cast<int>(raw.size())));
            out.back().source = Source::EnglishPhrase;
        }
        return out;
    }

    std::vector<std::string> ahead_of_words(const std::vector<Candidate> &phrases, const std::string &typed) const {
        std::vector<std::string> out;
        const std::string lower = to_lower_ascii(typed);
        for (const Candidate &phrase : phrases) {
            if (english_segment(phrase, lower) == kExactEnglishPhrase) out.push_back(phrase.text);
        }
        return out;
    }

    void query_grid(const Query &query, std::vector<Candidate> &out) const {
        const Dictionary *english = query.resources.english;
        if (!english || !english->loaded()) return;
        const KeyGrid grid = query.options.grid;
        const GridInput input = grid_input(grid, query.composition.keys, query.composition.literal());
        const int length = static_cast<int>(input.codes.size());
        for (const auto *item : index_.matches(*english, grid, input, kGridLimit)) {
            double score = std::log10(static_cast<double>(item->weight) + 1.0);
            Candidate row;
            row.text = item->value;
            row.key = item->key;
            row.source = Source::English;
            row.score = score;
            row.consumed_raw = length;
            row.weight = item->weight;
            out.push_back(std::move(row));
        }
    }

    mutable T9Index index_;
};

} // namespace

std::unique_ptr<Mode> make_english_mode() {
    return std::make_unique<EnglishMode>();
}

} // namespace msime
