#include "msime/lookup/wubi.h"

#include <functional>
#include <unordered_set>

namespace msime {

namespace {

constexpr size_t kQueryLimit = 50;
constexpr size_t kCodeLength = 4;
constexpr double kTopScore = 30.0;
constexpr double kScoreStep = 0.01;

struct Word {
    std::string code;
    std::string text;
    int32_t weight;
};

std::vector<Word> words_of(const Dictionary &wubi, const std::string &code) {
    std::vector<Word> words;
    for (const auto *item : wubi.lookup(code)) words.push_back({code, item->value, item->weight});
    return words;
}

class Listing {
  public:
    explicit Listing(size_t consumed) : consumed_(static_cast<int>(consumed)) {}

    bool full() const { return candidates_.size() >= kQueryLimit; }

    void add(const Word &word) {
        if (full() || !seen_.insert(word.text).second) return;
        const double score = kTopScore - kScoreStep * static_cast<double>(candidates_.size());
        Candidate row;
        row.text = word.text;
        row.key = word.code;
        row.source = Source::Wubi;
        row.annotation = "五笔";
        row.score = score;
        row.consumed_raw = consumed_;
        row.weight = word.weight;
        candidates_.push_back(std::move(row));
    }

    std::vector<Candidate> take() { return std::move(candidates_); }

  private:
    int consumed_;
    std::vector<Candidate> candidates_;
    std::unordered_set<std::string> seen_;
};

class CodeWalk {
  public:
    CodeWalk(const Dictionary &wubi, const std::string &typed, bool wildcard)
        : wubi_(wubi), typed_(typed), wildcard_(wildcard) {}

    bool visit(size_t length, const std::function<bool(const std::string &)> &found) const {
        std::string code;
        return descend(code, length, found);
    }

  private:
    bool descend(std::string &code, size_t length, const std::function<bool(const std::string &)> &found) const {
        if (code.size() == length) return found(code);
        const size_t at = code.size();
        const bool any = at >= typed_.size() || (wildcard_ && typed_[at] == 'z');
        const char first = any ? 'a' : typed_[at];
        const char last = any ? 'z' : typed_[at];
        for (char letter = first; letter <= last; ++letter) {
            code.push_back(letter);
            const bool more = !wubi_.has_prefix(code) || descend(code, length, found);
            code.pop_back();
            if (!more) return false;
        }
        return true;
    }

    const Dictionary &wubi_;
    const std::string &typed_;
    bool wildcard_;
};

void add_by_rank(Listing &listing, const CodeWalk &walk, const Dictionary &wubi, size_t shortest) {
    std::vector<std::vector<Word>> codes;
    for (size_t length = shortest; length <= kCodeLength && !listing.full(); ++length) {
        walk.visit(length, [&](const std::string &code) {
            std::vector<Word> words = words_of(wubi, code);
            if (words.empty()) return true;
            listing.add(words.front());
            codes.push_back(std::move(words));
            return !listing.full();
        });
    }
    bool deeper = true;
    for (size_t rank = 1; deeper && !listing.full(); ++rank) {
        deeper = false;
        for (const auto &words : codes) {
            if (rank >= words.size()) continue;
            deeper = true;
            listing.add(words[rank]);
        }
    }
}

} // namespace

bool is_wubi_code(const std::string &text) {
    return !text.empty() && text.size() <= kCodeLength &&
           text.find_first_not_of("abcdefghijklmnopqrstuvwxyz") == std::string::npos;
}

DictionaryKind wubi_kind(const Dictionary &table) {
    if (table.name().rfind("wubi98", 0) == 0) return DictionaryKind::Wubi98;
    if (table.name().rfind("wubixsj", 0) == 0) return DictionaryKind::WubiNewCentury;
    return DictionaryKind::Wubi86;
}

std::vector<Candidate> decode_wubi(const std::string &code, const Dictionary &wubi, bool wildcard) {
    if (!wubi.loaded() || !is_wubi_code(code)) return {};
    Listing listing(code.size());
    const bool matches_any = wildcard && code.find('z') != std::string::npos;
    if (!matches_any) {
        for (const auto &word : words_of(wubi, code)) listing.add(word);
    }
    add_by_rank(listing, CodeWalk(wubi, code, matches_any), wubi, matches_any ? code.size() : code.size() + 1);
    return listing.take();
}

std::string wubi_full_code(const std::string &text, const Dictionary &wubi) {
    std::string full;
    for (const auto &item : wubi.lookup_text(text)) {
        if (item.key.size() > full.size() || (item.key.size() == full.size() && item.key < full)) full = item.key;
    }
    return full;
}

} // namespace msime
