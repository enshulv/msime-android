#include "arrangement/japanese.h"

#include "msime/kana.h"
#include "msime/utf8.h"

#include <algorithm>
#include <unordered_set>

namespace msime {
namespace arrangement {

namespace {

constexpr size_t kLimit = 96;
constexpr size_t kHiraganaSlot = 5;
constexpr size_t kKatakanaSlot = 6;
constexpr double kStep = 0.001;
constexpr double kTop = 100.0;
constexpr const char *kHiraganaNote = "平假名";
constexpr const char *kKatakanaNote = "片假名";

Candidate make(const JapaneseWord &word, const char *note = "") {
    Candidate out;
    out.text = word.text;
    out.key = word.reading;
    out.source = Source::Japanese;
    out.annotation = note;
    out.consumed_raw = word.consumed;
    out.kind = DictionaryKind::Japanese;
    return out;
}

class List {
  public:
    void add(Candidate candidate) {
        if (items_.size() < kLimit && seen_.insert(candidate.text).second) items_.push_back(std::move(candidate));
    }

    void add_all(const std::vector<JapaneseWord> &words) {
        for (const auto &word : words) add(make(word));
    }

    void show(const Candidate &kana, size_t slot) {
        const auto found =
            std::find_if(items_.begin(), items_.end(), [&](const Candidate &item) { return item.text == kana.text; });
        if (found != items_.end()) {
            found->annotation = kana.annotation;
            if (found - items_.begin() < static_cast<std::ptrdiff_t>(kHiraganaSlot)) return;
            items_.erase(found);
        }
        seen_.insert(kana.text);
        items_.insert(items_.begin() + static_cast<std::ptrdiff_t>(std::min(slot, items_.size())), kana);
    }

    std::vector<Candidate> take() {
        for (size_t i = 0; i < items_.size(); ++i) {
            items_[i].score = kTop - kStep * static_cast<double>(i);
            items_[i].whole = true;
        }
        return std::move(items_);
    }

  private:
    std::vector<Candidate> items_;
    std::unordered_set<std::string> seen_;
};

} // namespace

std::vector<Candidate> order_japanese(const JapaneseMatches &matches, const JapaneseReading &reading) {
    std::string kana;
    for (const auto &part : reading.kana) kana += part;
    const int formed = reading.ends.empty() ? 0 : reading.ends.back();
    const Candidate hiragana = make({kana, kana, formed}, kHiraganaNote);
    const Candidate katakana = make({hiragana_to_katakana(kana), kana, formed}, kKatakanaNote);

    List list;
    if (reading.keys == "-") {
        list.add(make({kana, kana, formed}));
        Candidate row;
        row.text = reading.keys;
        row.key = reading.keys;
        row.source = Source::Raw;
        row.consumed_raw = formed;
        list.add(std::move(row));
        return list.take();
    }

    const bool pending = !reading.expansions.empty();
    const bool single = utf8_char_count(kana) == 1;
    if (!pending && !kana.empty()) {
        if (single) {
            list.add(hiragana);
            list.add(katakana);
        } else if (matches.katakana_first) {
            list.add(katakana);
        }
    }
    list.add_all(matches.best);
    list.add_all(matches.completions);
    list.add_all(matches.exact);
    list.add_all(matches.alternatives);
    list.add_all(matches.longer);
    list.add_all(matches.others);
    if (!pending && !kana.empty() && !single) {
        list.show(hiragana, kHiraganaSlot);
        if (!matches.katakana_first) list.show(katakana, kKatakanaSlot);
    }
    list.add_all(matches.prefixes);
    if (pending && !kana.empty()) {
        list.add(hiragana);
        list.add(katakana);
    }
    return list.take();
}

} // namespace arrangement
} // namespace msime
