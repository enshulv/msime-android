#include "arrangement/mixed.h"

#include "arrangement/arrangement.h"

#include "msime/utf8.h"

#include "msime/syllables.h"

#include <algorithm>
#include <iterator>
#include <unordered_set>

namespace msime {
namespace arrangement {

namespace {

constexpr size_t kSingleLetterWords = 24;
constexpr const char *kTimeShortcut = "sj";
constexpr size_t kAbbreviatedDatePlace = 3;

enum class Role { Ordinary, Phrase, Latin, Date, DateMenu, English, Emoji, Kaomoji, Symbol, Cloud, Assisted };

struct Item {
    Candidate candidate;
    Role role;
};

using Items = std::vector<Item>;

bool is_fixed(const Item &item) {
    return item.candidate.fixed_position > 0;
}

bool is_unfixed_word(const Item &item) {
    return item.role == Role::Ordinary && !is_fixed(item);
}

Items tagged(std::vector<Candidate> candidates, Role role) {
    Items out;
    out.reserve(candidates.size());
    for (auto &candidate : candidates) out.push_back({std::move(candidate), role});
    return out;
}

Items::iterator position(Items &list, size_t at) {
    return list.begin() + static_cast<std::ptrdiff_t>(std::min(at, list.size()));
}

void append(Items &list, const Items &tail, size_t from = 0) {
    for (size_t i = from; i < tail.size(); ++i) list.push_back(tail[i]);
}

template <class Movable> void flow_in(Items &list, size_t at, Items incoming, Movable movable) {
    at = std::min(at, list.size());
    Items out(list.begin(), position(list, at));
    size_t next = 0;
    size_t tail = at;
    for (size_t i = at; i < list.size(); ++i) {
        if (!movable(list[i], i)) {
            out.push_back(std::move(list[i]));
            continue;
        }
        incoming.push_back(std::move(list[i]));
        out.push_back(std::move(incoming[next++]));
        tail = out.size();
    }
    out.insert(position(out, tail), std::make_move_iterator(incoming.begin() + static_cast<std::ptrdiff_t>(next)),
               std::make_move_iterator(incoming.end()));
    list = std::move(out);
}

void drop_texts(std::vector<Candidate> &candidates, std::unordered_set<std::string> &seen) {
    std::vector<Candidate> kept;
    kept.reserve(candidates.size());
    for (auto &candidate : candidates) {
        if (seen.insert(candidate.text).second) kept.push_back(std::move(candidate));
    }
    candidates = std::move(kept);
}

void drop_guesses(MixedSources &sources, const MixedContext &context) {
    std::unordered_set<std::string> latin;
    for (const auto &candidate : sources.latin) latin.insert(candidate.text);
    const bool english_word = !context.complete_pinyin &&
                              std::any_of(sources.english.begin(), sources.english.end(),
                                          [&](const Candidate &c) { return to_lower_ascii(c.text) == context.input; });
    auto &words = sources.ordinary;
    words.erase(std::remove_if(words.begin(), words.end(),
                               [&](const Candidate &c) {
                                   if (c.fixed_position > 0 || c.is_user) return false;
                                   if (c.composed && !sources.latin.empty()) return true;
                                   const bool sentence = c.source == Source::Sentence;
                                   if (sentence && english_word) return true;
                                   return c.source.traits().certainty == Certainty::Guessed && latin.count(c.text) > 0;
                               }),
                words.end());
}

void deduplicate(MixedSources &sources) {
    std::unordered_set<std::string> seen;
    if (sources.literal) seen.insert(sources.literal->text);
    for (auto *candidates :
         {&sources.phrases, &sources.ordinary, &sources.latin, &sources.dates, &sources.english, &sources.emoji,
          &sources.kaomoji, &sources.symbols, &sources.cloud, &sources.second, &sources.page_end}) {
        drop_texts(*candidates, seen);
    }
}

void insert_fixed(Items &list, Items items) {
    std::stable_sort(items.begin(), items.end(), [](const Item &a, const Item &b) {
        return a.candidate.fixed_position < b.candidate.fixed_position;
    });
    for (auto &item : items) {
        const size_t at = static_cast<size_t>(item.candidate.fixed_position - 1);
        list.insert(position(list, at), std::move(item));
    }
}

Items place_fixed_words(std::vector<Candidate> words) {
    Items list;
    Items fixed;
    for (auto &word : words) {
        Items &target = word.fixed_position > 0 ? fixed : list;
        target.push_back({std::move(word), Role::Ordinary});
    }
    insert_fixed(list, std::move(fixed));
    return list;
}

void place_phrases(Items &list, const Items &phrases, int step) {
    size_t at = 0;
    const auto counted = [step](const Item &item) {
        return is_unfixed_word(item) && (step == 0 || item.candidate.source.traits().mixing == Mixing::Word);
    };
    for (int passed = 0; at < list.size(); ++at) {
        if (counted(list[at]) && passed++ == step) break;
    }
    list.insert(position(list, at), phrases.begin(), phrases.end());
}

size_t leading_phrases(const Items &list, size_t from = 0) {
    while (from < list.size() && list[from].role == Role::Phrase) ++from;
    return from;
}

size_t after_pinned_head(const Items &list) {
    size_t at = 0;
    while (at < list.size() && (list[at].role == Role::Phrase || list[at].candidate.fixed_position == 1)) ++at;
    return at;
}

size_t anchor_of(const Items &list) {
    const size_t first = leading_phrases(list);
    return first < list.size() ? leading_phrases(list, first + 1) : first;
}

struct English {
    Items lead;
    Items rest;
    Items fixed;
    Items held;
};

English split_english(std::vector<Candidate> words, const MixedContext &context) {
    English english;
    for (auto &word : words) {
        Items &target = word.fixed_position > 0 ? english.fixed : english.rest;
        target.push_back({std::move(word), Role::English});
    }
    if (!context.learned_english_position && context.complete_pinyin &&
        context.input.size() < context.shortest_completion) {
        const auto held = std::stable_partition(english.rest.begin(), english.rest.end(), [&](const Item &item) {
            return item.candidate.is_user || to_lower_ascii(item.candidate.text) != context.input;
        });
        english.held.assign(std::make_move_iterator(held), std::make_move_iterator(english.rest.end()));
        english.rest.erase(held, english.rest.end());
    }
    if (english.rest.empty()) return english;
    auto first = english.rest.begin();
    if (context.readable) {
        const auto same = std::find_if(english.rest.begin(), english.rest.end(), [&](const Item &item) {
            return to_lower_ascii(item.candidate.text) == context.input;
        });
        if (same != english.rest.end()) first = same;
    }
    english.lead.push_back(std::move(*first));
    english.rest.erase(first);
    return english;
}

size_t fixed_within(const Items &items, size_t positions) {
    return static_cast<size_t>(std::count_if(items.begin(), items.end(), [&](const Item &item) {
        return static_cast<size_t>(item.candidate.fixed_position) <= positions;
    }));
}

void settle_english(Items &list, size_t at, English &english, const MixedContext &context, size_t page,
                    bool has_emoji) {
    const size_t reserved_emoji = has_emoji ? 1 : 0;
    const size_t fixed_home = fixed_within(english.fixed, page);
    const size_t wanted = static_cast<size_t>(std::max(context.english_first_page_count, 1));
    const size_t extra_wanted = wanted > fixed_home + 1 ? std::min(wanted - fixed_home - 1, english.rest.size()) : 0;
    const size_t taken = reserved_emoji + fixed_home + 1 + extra_wanted;
    const size_t lowest = page > taken ? page - taken : 0;

    const bool completion = to_lower_ascii(list[at].candidate.text) != context.input;
    size_t target = at;
    if (context.learned_english_position) {
        const size_t learned = static_cast<size_t>(std::max(*context.learned_english_position, 0));
        target = std::max(after_pinned_head(list), std::min(learned, lowest));
    } else if (completion && context.readable) {
        target = std::max(at, lowest);
    }
    if (target != at) {
        Item moved = std::move(list[at]);
        list.erase(position(list, at));
        at = std::min(target, list.size());
        list.insert(position(list, at), std::move(moved));
    }

    const size_t assistant = at + 1 < list.size() && list[at + 1].role == Role::Assisted ? 1 : 0;
    const size_t used = at + 1 + assistant + reserved_emoji + fixed_home;
    const size_t extra = std::min(extra_wanted, page > used ? page - used : 0);
    const auto group_end = english.rest.begin() + static_cast<std::ptrdiff_t>(extra);
    list.insert(position(list, at + 1), english.rest.begin(), group_end);
    english.rest.erase(english.rest.begin(), group_end);
}

void place_after_anchor(Items &list, MixedSources &sources, English &english, const MixedContext &context,
                        size_t page) {
    Items block;
    const bool abbreviated = context.input == kTimeShortcut;
    if (!sources.dates.empty() && !context.date_leads && !abbreviated) {
        block.push_back({sources.dates.front(), Role::Date});
    }
    if (sources.date_menu) block.push_back({*sources.date_menu, Role::DateMenu});
    const Items cloud = tagged(std::move(sources.cloud), Role::Cloud);
    const Items second = tagged(std::move(sources.second), Role::Assisted);
    append(block, cloud);
    if (!cloud.empty()) append(block, second);
    size_t anchor = anchor_of(list);
    if (!sources.dates.empty() && context.date_leads) {
        list.insert(position(list, after_pinned_head(list)), {sources.dates.front(), Role::Date});
        ++anchor;
    }
    const size_t offset = block.size();
    append(block, english.lead);
    if (cloud.empty()) append(block, second);
    list.insert(position(list, anchor), block.begin(), block.end());
    if (!sources.dates.empty() && !context.date_leads && abbreviated) {
        list.insert(position(list, std::max(anchor + block.size(), kAbbreviatedDatePlace)),
                    {sources.dates.front(), Role::Date});
    }
    if (!english.lead.empty()) settle_english(list, anchor + offset, english, context, page, !sources.emoji.empty());
}

size_t after_words(const Items &list) {
    const auto word = std::find_if(list.rbegin(), list.rend(), [](const Item &item) {
        return item.role == Role::Ordinary || item.role == Role::Phrase;
    });
    return static_cast<size_t>(list.rend() - word);
}

bool is_letter_variant(const std::string &text) {
    const std::u32string chars = utf8_to_utf32(text);
    if (chars.size() != 1) return false;
    const char32_t ch = chars.front();
    return (ch >= 0x2100 && ch <= 0x214F) || (ch >= 0x1D400 && ch <= 0x1D7FF);
}

void place_held_english(Items &list, const Items &held, size_t page, size_t reserved) {
    if (held.empty()) return;
    const size_t slot = page > reserved ? page - reserved : 0;
    list.insert(position(list, std::min(slot, after_words(list))), held.front());
}

void place_phrase_hints(Items &list, const Items &hints, size_t page) {
    size_t slot = page - 1;
    for (const auto &hint : hints) {
        const auto same = std::find_if(list.begin(), list.end(),
                                       [&](const Item &item) { return item.candidate.text == hint.candidate.text; });
        const bool listed = same != list.end();
        if (listed && static_cast<size_t>(same - list.begin()) <= slot) continue;
        if (listed) list.erase(same);
        list.insert(position(list, slot), hint);
        slot = std::max(slot + 1, page);
    }
}

bool keeps_its_rank(const Item &item) {
    return is_fixed(item) || item.role == Role::Cloud || item.role == Role::Assisted;
}

void place_numbered(Items &list, std::vector<std::pair<Candidate, int>> numbered, size_t page, size_t ahead) {
    if (numbered.empty()) return;
    for (auto &row : numbered) {
        if (row.second <= 0) row.second = static_cast<int>(page);
    }
    std::stable_sort(numbered.begin(), numbered.end(),
                     [](const auto &a, const auto &b) { return a.second < b.second; });
    Items incoming;
    std::vector<size_t> targets;
    std::vector<char> moved(list.size(), 0);
    for (auto &row : numbered) {
        Candidate &candidate = row.first;
        const int rank = row.second;
        const size_t target = static_cast<size_t>(rank) > ahead + 1 ? static_cast<size_t>(rank) - ahead - 1 : 0;
        const auto same = std::find_if(list.begin(), list.end(),
                                       [&](const Item &item) { return item.candidate.text == candidate.text; });
        if (same != list.end()) {
            const size_t at = static_cast<size_t>(same - list.begin());
            if (keeps_its_rank(*same) || at <= target) continue;
            moved[at] = 1;
        }
        incoming.push_back({std::move(candidate), Role::Phrase});
        targets.push_back(target);
    }
    Items movable;
    std::vector<std::pair<size_t, Item>> pinned;
    for (size_t i = 0; i < list.size(); ++i) {
        if (keeps_its_rank(list[i]))
            pinned.emplace_back(i, std::move(list[i]));
        else if (!moved[i])
            movable.push_back(std::move(list[i]));
    }
    Items out;
    size_t next = 0, word = 0, held = 0;
    while (next < incoming.size() || word < movable.size() || held < pinned.size()) {
        const size_t slot = out.size();
        if (held < pinned.size() && pinned[held].first <= slot)
            out.push_back(std::move(pinned[held++].second));
        else if (next < incoming.size() && targets[next] <= slot)
            out.push_back(std::move(incoming[next++]));
        else if (word < movable.size())
            out.push_back(std::move(movable[word++]));
        else if (next < incoming.size())
            out.push_back(std::move(incoming[next++]));
        else
            out.push_back(std::move(pinned[held++].second));
    }
    list = std::move(out);
}

size_t first_word_of(const Items &list) {
    const auto found =
        std::find_if(list.begin(), list.end(), [](const Item &item) { return item.role == Role::Ordinary; });
    return static_cast<size_t>(found - list.begin());
}

void place_latin_and_symbol(Items &list, Items group, size_t page) {
    if (group.empty()) return;
    const size_t first = first_word_of(list);
    size_t at = std::min(list.size(), page);
    for (size_t i = at; i-- > 0;) {
        if (i == first || !is_unfixed_word(list[i])) continue;
        at = i;
        break;
    }
    flow_in(list, at, std::move(group), [](const Item &item, size_t) { return is_unfixed_word(item); });
}

size_t earliest_assisted(const Items &list, const MixedContext &context) {
    const size_t first = first_word_of(list);
    size_t after = 0;
    for (size_t i = 0; i < list.size(); ++i) {
        const Item &item = list[i];
        const bool precedes = i == first || item.role == Role::Cloud || item.role == Role::Date ||
                              (item.role == Role::English && to_lower_ascii(item.candidate.text) == context.input);
        if (precedes) after = i + 1;
    }
    return after;
}

size_t latest_assisted(const Items &list, size_t earliest) {
    size_t i = list.size();
    while (i > 0 && list[i - 1].role != Role::Ordinary) --i;
    if (i == 0) return list.size();
    for (; i < list.size(); ++i) {
        if (list[i].role == Role::Emoji || list[i].role == Role::Kaomoji) return std::max(i, earliest);
    }
    return list.size();
}

void place_at_page_end(Items &list, Item assisted, const MixedContext &context, size_t page) {
    const size_t first = first_word_of(list);
    const auto symbol = static_cast<size_t>(
        std::find_if(list.begin(), list.end(), [](const Item &item) { return item.role == Role::Symbol; }) -
        list.begin());
    const auto movable = [&](const Item &item, size_t i) {
        if (is_fixed(item) || i == first) return false;
        if (i >= page) return true;
        switch (item.role) {
        case Role::Latin:
        case Role::English:
        case Role::Cloud:
        case Role::Date:
        case Role::DateMenu: return false;
        case Role::Symbol: return i != symbol;
        case Role::Emoji: return i != page - 1;
        default: return true;
        }
    };
    const size_t earliest = earliest_assisted(list, context);
    const size_t latest = latest_assisted(list, earliest);
    const auto legal = [&](size_t i) {
        if (i < earliest || i > latest) return false;
        if (i > 0 && i < list.size() && list[i - 1].role == Role::Phrase && list[i].role == Role::Phrase) return false;
        return i == list.size() || movable(list[i], i);
    };

    size_t at = list.size();
    bool found = false;
    for (size_t i = std::min(page, list.size() + 1); i-- > 0 && !found;) {
        found = legal(i);
        if (found) at = i;
    }
    for (size_t i = page; i <= list.size() && !found; ++i) {
        found = legal(i);
        if (found) at = i;
    }
    flow_in(list, at, {std::move(assisted)}, movable);
}

std::optional<Candidate> only_row(std::vector<Candidate> rows) {
    if (rows.empty()) return std::nullopt;
    return std::move(rows.front());
}

} // namespace

void put(MixedSources &sources, Blend blend, std::vector<Candidate> rows) {
    switch (blend) {
    case Blend::None: return;
    case Blend::Literal: sources.literal = only_row(std::move(rows)); return;
    case Blend::Phrase: sources.phrases = std::move(rows); return;
    case Blend::Latin: sources.latin = std::move(rows); return;
    case Blend::Date: sources.dates = std::move(rows); return;
    case Blend::DateMenu: sources.date_menu = only_row(std::move(rows)); return;
    case Blend::English: sources.english = std::move(rows); return;
    case Blend::Emoji: sources.emoji = std::move(rows); return;
    case Blend::Kaomoji: sources.kaomoji = std::move(rows); return;
    case Blend::Symbol: sources.symbols = std::move(rows); return;
    }
}

std::vector<Candidate> arrange(MixedSources sources, const MixedContext &context) {
    size_t page = static_cast<size_t>(std::max(context.page_size, 1));
    if (sources.literal && page > 1) --page;

    drop_guesses(sources, context);
    deduplicate(sources);
    if (context.input.size() == 1) limit_list(sources.ordinary, kSingleLetterWords);

    Items list = place_fixed_words(std::move(sources.ordinary));
    place_phrases(list, tagged(std::move(sources.phrases), Role::Phrase), context.phrase_step);
    English english = split_english(std::move(sources.english), context);
    place_after_anchor(list, sources, english, context, page);

    const Items emoji = tagged(std::move(sources.emoji), Role::Emoji);
    append(list, english.rest);
    append(list, english.held, 1);
    append(list, emoji, 1);
    append(list, tagged(std::move(sources.kaomoji), Role::Kaomoji));
    append(list, tagged(std::move(sources.dates), Role::Date), 1);
    const Items hints = tagged(std::move(sources.phrase_hints), Role::Phrase);
    const size_t hinted = hints.empty() ? 0 : 1;
    place_held_english(list, english.held, page, (emoji.empty() ? 1 : 2) + hinted);

    if (!emoji.empty()) {
        const size_t pinned = fixed_within(english.fixed, page - 1);
        const size_t after = pinned + hinted;
        list.insert(position(list, page - 1 > after ? page - 1 - after : 0), emoji.front());
    }
    place_phrase_hints(list, hints, page);
    insert_fixed(list, std::move(english.fixed));

    Items group = tagged(std::move(sources.latin), Role::Latin);
    const Items symbols = tagged(std::move(sources.symbols), Role::Symbol);
    const bool one_syllable = context.input.size() > 1 && is_complete_syllable(context.input);
    const bool held_back = !symbols.empty() && (one_syllable || is_letter_variant(symbols.front().candidate.text));
    if (!symbols.empty() && !held_back) group.push_back(symbols.front());
    place_latin_and_symbol(list, std::move(group), page);

    for (auto &candidate : sources.page_end)
        place_at_page_end(list, {std::move(candidate), Role::Assisted}, context, page);

    append(list, symbols, held_back ? 0 : 1);
    place_numbered(list, std::move(sources.numbered), page, sources.literal ? 1 : 0);

    std::vector<Candidate> out;
    out.reserve(list.size() + 1);
    if (sources.literal) out.push_back(std::move(*sources.literal));
    for (auto &item : list) out.push_back(std::move(item.candidate));
    limit_list(out, kListLimit);
    if (sources.trailing_literal && std::none_of(out.begin(), out.end(), [&](const Candidate &c) {
            return c.text == sources.trailing_literal->text;
        }))
        out.push_back(std::move(*sources.trailing_literal));
    return out;
}

} // namespace arrangement
} // namespace msime
