#include "arrangement/grid.h"
#include "arrangement/grid_personal.h"

#include "arrangement/arrangement.h"
#include "arrangement/mixed.h"

#include "msime/resources/helpcode.h"
#include "msime/resources/local_tables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <iterator>
#include <tuple>
#include <unordered_set>
#include <utility>

namespace msime {
namespace arrangement {

namespace {

constexpr size_t kGridListLimit = 128;
constexpr size_t kGridFirstPage = 6;
constexpr size_t kSentenceRows = 3;
constexpr size_t kFixedSyllableRows = 3;
constexpr size_t kFirstPageKeptForWords = 2;
constexpr size_t kCommonCharacterReach = 64;
constexpr double kCompleteRatio = 6.0;
constexpr double kEnglishScale = 0.25;

bool only_added(const UserWord &word) {
    return word.added() && word.weight <= UserDictionary::kAddedWeight * learning::kWeightUnit;
}

void boost_learned(GridRow &row, const UserDictionary *user) {
    if (!user || row.candidate.is_user) return;
    for (const auto *word : user->lookup(row.candidate.key)) {
        if (word->value != row.candidate.text) continue;
        row.candidate.is_user = true;
        if (only_added(*word)) return;
        row.mass = row.mass * 100.0 * std::pow(static_cast<double>(word->weight) + 1.0, 2.5);
        return;
    }
}

bool ranked_before(const GridRow &a, const GridRow &b, bool cuts) {
    if (a.covered != b.covered) return a.covered > b.covered;
    if (a.kind != b.kind) return a.kind < b.kind;
    if (cuts && a.complete != b.complete) return a.complete;
    if (a.fuzzy != b.fuzzy) return b.fuzzy;
    if (a.mass != b.mass) return a.mass > b.mass;
    if (a.candidate.weight != b.candidate.weight) return a.candidate.weight > b.candidate.weight;
    return a.candidate.text < b.candidate.text;
}

std::vector<GridRow> interleave_initials(std::vector<GridRow> syllables, std::vector<GridRow> initials, bool cuts,
                                         size_t whole) {
    std::vector<GridRow> merged;
    merged.reserve(syllables.size() + initials.size());
    auto syllable = std::make_move_iterator(syllables.begin());
    const auto syllables_end = std::make_move_iterator(syllables.end());
    auto initial = std::make_move_iterator(initials.begin());
    const auto initials_end = std::make_move_iterator(initials.end());
    if (!cuts) {
        for (size_t i = 0; i < kFixedSyllableRows && syllable != syllables_end; ++i) {
            if ((*syllable.base()).covered != whole) break;
            merged.push_back(*syllable++);
        }
    }
    while (syllable != syllables_end && initial != initials_end) {
        const GridRow &word = *syllable.base();
        const GridRow &spelled = *initial.base();
        const bool take_initial = cuts || std::tie(spelled.covered, spelled.mass) > std::tie(word.covered, word.mass);
        merged.push_back(take_initial ? *initial++ : *syllable++);
    }
    merged.insert(merged.end(), syllable, syllables_end);
    merged.insert(merged.end(), initial, initials_end);
    return merged;
}

std::vector<GridRow> take_sentences(std::vector<GridRow> &rows) {
    const auto first = std::stable_partition(rows.begin(), rows.end(),
                                             [](const GridRow &row) { return row.kind != GridRowKind::Sentence; });
    std::vector<GridRow> sentences(std::make_move_iterator(first), std::make_move_iterator(rows.end()));
    rows.erase(first, rows.end());
    return sentences;
}

void put_behind_words(std::vector<GridRow> &rows, std::vector<GridRow> sentences) {
    size_t at = 0;
    for (auto &sentence : sentences) {
        for (size_t i = at; i < rows.size(); ++i) {
            if (rows[i].kind != GridRowKind::Sentence && rows[i].covered >= sentence.covered) at = i + 1;
        }
        rows.insert(rows.begin() + static_cast<std::ptrdiff_t>(at), std::move(sentence));
        ++at;
    }
}

void drop_repeated_text(std::vector<GridRow> &rows) {
    std::unordered_set<std::string> seen;
    rows.erase(std::remove_if(rows.begin(), rows.end(),
                              [&](const GridRow &row) { return !seen.insert(row.candidate.text).second; }),
               rows.end());
}

bool shows_a_whole_word(const std::vector<GridRow> &rows, size_t whole) {
    const auto first_page_end = rows.begin() + static_cast<std::ptrdiff_t>(std::min(rows.size(), kGridFirstPage));
    return std::any_of(rows.begin(), first_page_end, [whole](const GridRow &row) {
        return row.kind == GridRowKind::Word && row.covered == whole && row.complete && row.syllables > 1;
    });
}

bool is_common_character(const Candidate &candidate, const Dictionary &dictionary) {
    const auto words = dictionary.lookup_prefix(candidate.key, kCommonCharacterReach);
    return std::any_of(words.begin(), words.end(),
                       [&](const WordItem *word) { return word->value.rfind(candidate.text, 0) == 0; });
}

void keep_words_on_first_page(std::vector<GridRow> &rows) {
    const auto word = [](const GridRow &row) { return utf8_char_count(row.candidate.text) > 1; };
    const auto page = static_cast<std::ptrdiff_t>(std::min(rows.size(), kGridFirstPage));
    auto on_page = static_cast<size_t>(std::count_if(rows.begin(), rows.begin() + page, word));
    for (; on_page < kFirstPageKeptForWords; ++on_page) {
        const auto next = std::find_if(rows.begin() + page, rows.end(), word);
        if (next == rows.end()) return;
        std::rotate(rows.begin() + page, next, next + 1);
        const auto single = std::find_if_not(std::make_reverse_iterator(rows.begin() + page), rows.rend(), word);
        const auto displaced = std::prev(single.base());
        std::rotate(displaced, displaced + 1, rows.begin() + page + 1);
    }
}

bool is_pinned(const GridRow &row, const UserDictionary *user) {
    const UserWord *word = user ? user->live(DictionaryKind::Pinyin, row.candidate.key, row.candidate.text) : nullptr;
    return word && word->sentence.pinned();
}

void lead_with_the_typed_syllable(std::vector<GridRow> &rows, size_t whole, const Dictionary &dictionary,
                                  const UserDictionary *user) {
    bool heaviest = true;
    const auto leads = [&](const GridRow &row) {
        const bool typed = row.kind == GridRowKind::Word && row.covered == whole && row.syllables == 1 &&
                           row.complete && !row.fuzzy && utf8_char_count(row.candidate.text) == 1;
        if (!typed) return false;
        return std::exchange(heaviest, false) || row.candidate.is_user ||
               is_common_character(row.candidate, dictionary);
    };
    std::vector<GridRow> led;
    std::vector<GridRow> others;
    for (auto &row : rows) {
        const bool pinned_on_top = others.empty() && is_pinned(row, user);
        (pinned_on_top || leads(row) ? led : others).push_back(std::move(row));
    }
    rows = std::move(led);
    std::move(others.begin(), others.end(), std::back_inserter(rows));
    keep_words_on_first_page(rows);
}

void favour_complete_words(std::vector<GridRow> &rows, size_t whole) {
    const size_t page = std::min(rows.size(), kGridFirstPage);
    const auto reorderable = [&](const GridRow &row) { return row.kind == GridRowKind::Word && row.covered == whole; };
    const auto favoured = [](const GridRow &row) { return row.complete ? row.mass * kCompleteRatio : row.mass; };
    const auto before = [&](const GridRow &a, const GridRow &b) {
        if (a.fuzzy != b.fuzzy) return b.fuzzy;
        if (favoured(a) != favoured(b)) return favoured(a) > favoured(b);
        return a.complete && !b.complete;
    };
    for (size_t from = 0; from < page;) {
        size_t to = from;
        while (to < page && reorderable(rows[to])) ++to;
        std::stable_sort(rows.begin() + static_cast<std::ptrdiff_t>(from),
                         rows.begin() + static_cast<std::ptrdiff_t>(to), before);
        from = to + 1;
    }
}

void keep_sensitive_off_first_page(std::vector<GridRow> &rows) {
    std::vector<GridRow> first;
    std::vector<GridRow> rest;
    for (auto &row : rows) {
        const bool hidden = !row.candidate.is_user && is_sensitive_word(row.candidate.text);
        (!hidden && first.size() < kGridFirstPage ? first : rest).push_back(std::move(row));
    }
    rows = std::move(first);
    std::move(rest.begin(), rest.end(), std::back_inserter(rows));
}

void seat_english(std::vector<Candidate> &candidates, const GridEnglish &english, const Query &query) {
    const int length = static_cast<int>(query.composition.keys.size());
    const bool beside_words = !candidates.empty();
    std::unordered_set<std::string> listed;
    for (const auto &candidate : candidates) listed.insert(candidate.text);
    size_t seat = 1;
    int seats = query.options.cn_en_mixed_input_first_page_count;
    for (const auto &offer : english.offers) {
        if (!listed.insert(offer.text).second) continue;
        Candidate candidate;
        candidate.text = offer.text;
        candidate.key = offer.key;
        candidate.source = Source::English;
        candidate.annotation = offer.annotation;
        candidate.score = kEnglishScale * offer.affinity;
        candidate.consumed_raw = length;
        candidate.weight = offer.weight;
        if (beside_words && seats > 0 && offer.weight >= english.common_weight && !is_sensitive_word(offer.text)) {
            const size_t at = std::min(seat++, candidates.size());
            candidates.insert(candidates.begin() + static_cast<std::ptrdiff_t>(at), std::move(candidate));
            --seats;
        } else {
            candidates.push_back(std::move(candidate));
        }
    }
}

bool holds(const std::string &letters, const std::string &code, size_t position) {
    return position < code.size() && letters.find(code[position]) != std::string::npos;
}

int helpcode_tier(const HelpcodeTable &table, const std::vector<std::string> &slots, const std::u32string &text) {
    const auto &first = table.codes_of(utf32_to_utf8(std::u32string(1, text.front())));
    const auto &last = table.codes_of(utf32_to_utf8(std::u32string(1, text.back())));
    const bool single = text.size() == 1;
    const auto any = [](const std::vector<std::string> &codes, const auto &fits) {
        return std::any_of(codes.begin(), codes.end(), fits);
    };
    const auto leads = [&](const std::string &code) { return holds(slots[0], code, 0); };
    const auto follows = [&](const std::string &code) { return holds(slots[0], code, single ? 1 : 0); };
    if (slots.size() > 1) {
        const bool fits =
            single ? any(first,
                         [&](const std::string &code) { return holds(slots[0], code, 0) && holds(slots[1], code, 1); })
                   : any(first, leads) && any(last, [&](const std::string &code) { return holds(slots[1], code, 0); });
        return fits ? 0 : 2;
    }
    if (any(first, leads)) return 0;
    return any(single ? first : last, follows) ? 1 : 2;
}

void filter_by_helpcode(std::vector<Candidate> &candidates, const HelpcodeTable &table,
                        const std::vector<std::string> &slots, bool strict) {
    const bool removes = strict || slots.size() > 1;
    std::vector<std::pair<int, Candidate>> kept;
    for (auto &candidate : candidates) {
        const std::u32string text = utf8_to_utf32(candidate.text);
        if (text.empty()) continue;
        const int tier = helpcode_tier(table, slots, text);
        if (tier == 2 && removes) continue;
        candidate.source.filter_by_grid();
        kept.emplace_back(removes ? 0 : tier, std::move(candidate));
    }
    std::stable_sort(kept.begin(), kept.end(), [](const auto &a, const auto &b) {
        if (a.second.consumed_raw != b.second.consumed_raw) return a.second.consumed_raw > b.second.consumed_raw;
        return a.first < b.first;
    });
    candidates.clear();
    for (auto &entry : kept) candidates.push_back(std::move(entry.second));
}

void keep_single_characters(std::vector<Candidate> &candidates) {
    candidates.erase(std::remove_if(candidates.begin(), candidates.end(),
                                    [](const Candidate &c) { return utf8_to_utf32(c.text).size() != 1; }),
                     candidates.end());
}

void follow_words_with_dates(std::vector<Candidate> &candidates, const std::vector<GridDates> &dates, int consumed) {
    for (const auto &date : dates) {
        const auto word =
            std::find_if(candidates.begin(), candidates.end(), [&](const Candidate &c) { return c.text == date.word; });
        if (word == candidates.end()) continue;
        std::vector<Candidate> added = to_candidates(date.offers, Source::DateTime, consumed);
        if (date.expandable && !added.empty()) added.push_back(date_menu_entry(added.front()));
        candidates.insert(word + 1, std::make_move_iterator(added.begin()), std::make_move_iterator(added.end()));
    }
}

Candidate *move_to(std::vector<Candidate> &candidates, const std::string &key, const std::string &text, size_t at) {
    const auto found = std::find_if(candidates.begin(), candidates.end(), [&](const Candidate &candidate) {
        return candidate.key == key && (candidate.word.empty() ? candidate.text : candidate.word) == text;
    });
    if (found == candidates.end()) return nullptr;
    Candidate moved = std::move(*found);
    candidates.erase(found);
    const size_t place = std::min(at, candidates.size());
    return &*candidates.insert(candidates.begin() + static_cast<std::ptrdiff_t>(place), std::move(moved));
}

} // namespace

void place_remembered(std::vector<Candidate> &candidates, const UserDictionary &user, const std::string &slot) {
    const learning::Context context{DictionaryKind::Pinyin, slot};
    if (const learning::RecentRecord *last = user.recent(context)) move_to(candidates, last->key, last->text, 0);
    std::vector<learning::FixRecord> fixed = user.fixed(context);
    std::sort(fixed.begin(), fixed.end(), [](const auto &a, const auto &b) { return a.position < b.position; });
    for (const auto &record : fixed) {
        if (record.position <= 0) continue;
        const size_t at = static_cast<size_t>(record.position - 1);
        if (Candidate *placed = move_to(candidates, record.key, record.text, at)) {
            placed->fixed_position = static_cast<int>(record.position);
        }
    }
}

std::vector<Candidate> mix_grid(std::vector<Candidate> candidates, const GridMixed &mixed, int consumed) {
    follow_words_with_dates(candidates, mixed.dates, consumed);
    if (mixed.phrase_completions.empty() &&
        std::all_of(mixed.offers.begin(), mixed.offers.end(), [](const auto &offers) { return offers.empty(); }))
        return candidates;
    MixedSources sources;
    sources.ordinary = std::move(candidates);
    for (const Blend blend : kBlends) {
        const std::vector<Offer> &offers = mixed.offers[static_cast<size_t>(blend)];
        if (!offers.empty()) put(sources, blend, to_candidates(offers, source_of(blend), consumed));
    }
    sources.phrase_hints = to_candidates(mixed.phrase_completions, Source::QuickPhrase, consumed);
    MixedContext context;
    context.phrase_step = mixed.phrase_step;
    return arrange(std::move(sources), context);
}

std::vector<Candidate> arrange_grid(std::vector<GridRow> rows, const GridEnglish &english, const Query &query,
                                    const GridReading &reading) {
    const bool cuts = !reading.cuts.empty();
    const bool as_typed_first = cuts || reading.spelled_only;
    std::vector<GridRow> syllables;
    std::vector<GridRow> initials;
    size_t whole = 0;
    for (auto &row : rows) {
        boost_learned(row, query.resources.user);
        whole = std::max(whole, row.covered);
        (row.kind == GridRowKind::Initials ? initials : syllables).push_back(std::move(row));
    }
    const auto before = [as_typed_first](const GridRow &a, const GridRow &b) {
        return ranked_before(a, b, as_typed_first);
    };
    std::sort(syllables.begin(), syllables.end(), before);
    std::sort(initials.begin(), initials.end(), before);
    drop_repeated_text(syllables);
    std::vector<GridRow> sentences = take_sentences(syllables);
    if (sentences.size() > kSentenceRows) sentences.resize(kSentenceRows);
    std::vector<GridRow> ordered = interleave_initials(std::move(syllables), std::move(initials), cuts, whole);
    put_behind_words(ordered, std::move(sentences));
    drop_repeated_text(ordered);
    if (query.resources.user) {
        move_used_initials(ordered, *query.resources.user, query.options, reading.codes.size(), cuts);
    }
    for (size_t i = ordered.size(); i > kGridListLimit; --i) {
        if (!ordered[i - 1].candidate.added) ordered.erase(ordered.begin() + static_cast<std::ptrdiff_t>(i - 1));
    }
    if (shows_a_whole_word(ordered, whole)) {
        if (!as_typed_first) favour_complete_words(ordered, whole);
    } else if (reading.codes.size() > 1 && query.resources.dictionary) {
        lead_with_the_typed_syllable(ordered, whole, *query.resources.dictionary, query.resources.user);
    }
    keep_sensitive_off_first_page(ordered);

    std::vector<Candidate> candidates;
    candidates.reserve(ordered.size() + english.offers.size());
    for (auto &row : ordered) candidates.push_back(std::move(row.candidate));
    const int length = static_cast<int>(query.composition.keys.size());
    const bool narrowed =
        !reading.locked.empty() || reading.initial || reading.single_only || !reading.helpcode.empty();
    if (!narrowed) seat_english(candidates, english, query);
    if (reading.single_only) keep_single_characters(candidates);
    const HelpcodeTable *table = query.resources.helpcode.quanpin;
    if (!reading.helpcode.empty() && table && table->loaded()) {
        filter_by_helpcode(candidates, *table, reading.helpcode, query.options.quanpin_helpcode_strict);
        return candidates;
    }
    if (candidates.empty()) {
        std::string literal = to_lower_ascii(query.composition.literal());
        literal.erase(std::remove(literal.begin(), literal.end(), '\''), literal.end());
        Candidate row;
        row.text = literal;
        row.key = query.composition.keys;
        row.source = Source::Raw;
        row.consumed_raw = length;
        candidates.push_back(std::move(row));
    }
    return candidates;
}

} // namespace arrangement
} // namespace msime
