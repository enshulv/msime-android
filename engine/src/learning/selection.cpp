#include "learning/selection.h"

#include "learning/japanese_order.h"
#include "learning/local_order.h"
#include "learning/pick_rules.h"

#include "learning/mix_memory.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <iterator>
#include <optional>

namespace msime {
namespace learning {

namespace {

bool learned_external(const Candidate &candidate) {
    return !candidate.key.empty() && candidate.source.traits().external_learning == ExternalLearning::Remembers;
}

const SourceTraits *ability_of(const CandidateSource &source) {
    return source.traits().producer == Producer::Engine ? &source.traits() : nullptr;
}

std::string key_of(const Candidate &candidate, const std::string &input) {
    return candidate.key.empty() ? input : candidate.key;
}

const std::string &spelling(const Candidate &candidate) {
    return candidate.word.empty() ? candidate.text : candidate.word;
}

DictionaryKind kind_of_reading(const std::string &key) {
    const std::u32string letters = utf8_to_utf32(key);
    const bool bopomofo =
        std::any_of(letters.begin(), letters.end(), [](char32_t cp) { return cp >= 0x3105 && cp <= 0x312F; });
    return bopomofo ? DictionaryKind::Zhuyin : DictionaryKind::Pinyin;
}

bool wubi(DictionaryKind kind) {
    return kind == DictionaryKind::Wubi86 || kind == DictionaryKind::Wubi98 || kind == DictionaryKind::WubiNewCentury;
}

struct Member {
    size_t index;
    EntryId id;
    int64_t weight;
    int32_t dictionary_weight;
};

Member member_of(const UserDictionary &user, const Shown &shown, size_t index) {
    const Candidate &candidate = shown.candidates[index];
    const EntryId id{dictionary_kind_of(candidate), key_of(candidate, shown.input), spelling(candidate)};
    const int32_t dictionary = std::max(candidate.weight, 0);
    return {index, id, user.effective(id.kind, id.key, id.text, dictionary), dictionary};
}

bool same_group(const Candidate &a, const Candidate &b, const std::string &input) {
    const SourceTraits *ability = ability_of(b.source);
    const DictionaryKind kind = dictionary_kind_of(a);
    const bool same_key_only = wubi(kind) || kind == DictionaryKind::Zhuyin;
    return ability && ranked(ability->memory) && kind == dictionary_kind_of(b) && a.consumed_raw == b.consumed_raw &&
           (!same_key_only || key_of(a, input) == key_of(b, input));
}

std::vector<Member> group_of(const UserDictionary &user, const Shown &shown, size_t chosen) {
    std::vector<Member> group;
    for (size_t i = 0; i < shown.candidates.size(); ++i) {
        if (i == chosen || same_group(shown.candidates[chosen], shown.candidates[i], shown.input)) {
            group.push_back(member_of(user, shown, i));
        }
    }
    std::stable_sort(group.begin(), group.end(), [](const Member &a, const Member &b) {
        if (a.weight != b.weight) return a.weight > b.weight;
        return a.id.text < b.id.text;
    });
    return group;
}

double weight_bonus(double score, int64_t weight) {
    return score - std::log10(static_cast<double>(std::max<int64_t>(weight, 0)) / kWeightUnit + 1.0);
}

int64_t weight_above_screen(const Shown &shown, const std::vector<Member> &group, const Member &chosen) {
    const Candidate &self = shown.candidates[chosen.index];
    double highest = self.score;
    for (const Member &member : group) highest = std::max(highest, shown.candidates[member.index].score);
    const double needed = std::pow(10.0, highest - weight_bonus(self.score, chosen.weight)) - 1.0;
    return static_cast<int64_t>(std::llround(std::min(needed, 1e12))) * kWeightUnit;
}

EntryRecord entry_of(const UserDictionary &user, const Member &member, int64_t weight, int64_t now) {
    const UserWord *word = user.find(member.id.kind, member.id.key, member.id.text);
    const Origin origin = word && !word->deleted ? word->origin : Origin::Learned;
    const SentenceWeight sentence =
        word && !word->deleted && word->sentence.pinned() ? word->sentence : SentenceWeight{};
    return {member.id, weight, static_cast<int64_t>(member.dictionary_weight) * kWeightUnit, origin, now, sentence};
}

std::vector<Record> moved(const UserDictionary &user, const Shown &shown, std::vector<Member> group, size_t from,
                          size_t to) {
    const Member chosen = group[from];
    group.erase(group.begin() + static_cast<std::ptrdiff_t>(from));
    std::vector<Record> records;
    if (to == 0) {
        const int64_t top = group.front().weight + kWeightUnit;
        const int64_t weight = std::max(top, weight_above_screen(shown, group, chosen) + kWeightUnit);
        records.emplace_back(entry_of(user, chosen, weight, shown.now));
        return records;
    }
    const int64_t above = group[to - 1].weight;
    const int64_t below = group[to].weight;
    if (above - below >= 2) {
        records.emplace_back(entry_of(user, chosen, below + (above - below) / 2, shown.now));
        return records;
    }
    int64_t last = above - 1;
    records.emplace_back(entry_of(user, chosen, last, shown.now));
    for (size_t i = to; i < group.size() && group[i].weight >= last; ++i) {
        records.emplace_back(entry_of(user, group[i], --last, shown.now));
    }
    return records;
}

std::optional<size_t> index_of(const std::vector<Candidate> &candidates, const std::string &text) {
    for (size_t i = 0; i < candidates.size(); ++i) {
        if (candidates[i].text == text && candidates[i].source != Source::Conversion) return i;
    }
    return std::nullopt;
}

bool outranked_on_screen(const Shown &shown, const std::vector<Member> &group, const Member &chosen) {
    return std::any_of(group.begin(), group.end(), [&](const Member &member) {
        return member.index < chosen.index &&
               shown.candidates[member.index].score > shown.candidates[chosen.index].score;
    });
}

std::string han_at_edge(const std::string &text, HanEdge edge) {
    std::u32string characters = utf8_to_utf32(text);
    if (edge == HanEdge::Last) std::reverse(characters.begin(), characters.end());
    const auto found = std::find_if(characters.begin(), characters.end(), [](char32_t cp) { return is_han(cp); });
    return found == characters.end() ? std::string() : utf32_to_utf8(std::u32string(1, *found));
}

constexpr int kFixedPlaces = 5;
constexpr int64_t kTemporaryWeight = 1000;
constexpr int64_t kConfirmedWeight = 10000;
constexpr size_t kSentenceSyllables = 7;

EntryId id_of(const Shown &shown, size_t index) {
    const Candidate &candidate = shown.candidates[index];
    return {dictionary_kind_of(candidate), key_of(candidate, shown.input), spelling(candidate)};
}

bool kana_form(const Candidate &candidate) {
    return candidate.source == Source::Japanese && !candidate.annotation.empty() && !candidate.is_user;
}

bool single_character(const EntryId &id) {
    return id.kind != DictionaryKind::English && utf8_char_count(id.text) < 2;
}

bool confirm_temporary(UserDictionary &user, const EntryId &id, int64_t now) {
    const UserWord *word = user.find(id.kind, id.key, id.text);
    if (!word || word->deleted || word->origin != Origin::Temporary) return false;
    user.commit({EntryRecord{id, kConfirmedWeight * kWeightUnit, 0, Origin::Added, now}});
    return true;
}

void remember_sentence(const LearningPermit &permit, UserDictionary &user, const EntryId &id, int64_t now) {
    if (id.kind != DictionaryKind::Pinyin) return;
    const Segments segments = split_key(id.key);
    if (segments.size() > kSentenceSyllables || segments.size() != utf8_char_count(id.text) ||
        !has_only_complete_syllables(segments)) {
        return;
    }
    user.remember_unless_seeded(permit, {id, kTemporaryWeight * kWeightUnit, 0, Origin::Temporary, now});
}

void remember_external(UserDictionary &user, const EntryId &id, int64_t now) {
    const UserWord *word = user.find(id.kind, id.key, id.text);
    const int64_t weight = word && !word->deleted ? word->weight + kWeightUnit : kWeightUnit;
    user.commit({EntryRecord{id, weight, 0, Origin::Added, now}});
}

void record_japanese(UserDictionary &user, const Shown &shown, size_t index, const Policy &policy) {
    const size_t from = japanese_place(shown.candidates, index);
    if (from == 0) return;
    const Context context{DictionaryKind::Japanese, shown.kana};
    const EntryId id = id_of(shown, index);
    const int64_t counted = user.count(context, id.key, id.text);
    if (counted + 1 < policy.trigger) {
        user.commit({CountRecord{context, id.key, id.text, counted + 1}});
        return;
    }
    const size_t to = adjusted_position(policy.mode, policy.step, from + 1) - 1;
    std::vector<Record> records{japanese_move(user, shown.candidates, index, shown.kana, to)};
    if (counted != 0) records.emplace_back(CountRecord{context, id.key, id.text, 0});
    user.commit(records);
}

bool recalls(const Shown &shown, const Candidate &candidate) {
    const bool word = candidate.source.traits().recall == Recall::Recalled;
    return word && !shown.grid_slot.empty() && candidate.consumed_raw >= static_cast<int>(shown.input.size());
}

void write_recent(UserDictionary &user, const Shown &shown, size_t index) {
    const EntryId id = id_of(shown, index);
    std::vector<Record> records{RecentRecord{{id.kind, shown.grid_slot}, id.key, id.text}};
    if (shown.grid_slot != shown.input) records.emplace_back(RecentRecord{{id.kind, shown.input}, id.key, id.text});
    user.commit(records);
}

void remember_choice(UserDictionary &user, const Shown &shown, size_t index) {
    if (index != 0 && recalls(shown, shown.candidates[index])) write_recent(user, shown, index);
}

bool dated(const Candidate &candidate) {
    return candidate.source == Source::DateTime && is_date_key(candidate.key);
}

bool can_fix(const SourceTraits *ability, DictionaryKind kind) {
    return ability && pins(ability->memory) && kind != DictionaryKind::Zhuyin && kind != DictionaryKind::Japanese;
}

} // namespace

Candidate picked_candidate(const std::vector<Candidate> &candidates, size_t index, std::optional<HanEdge> edge) {
    if (index >= candidates.size()) return {};
    Candidate picked = candidates[index];
    if (edge) picked.text = han_at_edge(picked.text, *edge);
    return picked;
}

bool is_builtin_source(const std::string &source) {
    return ability_of(CandidateSource(source)) != nullptr;
}

void record_selection(const LearningPermit &permit, UserDictionary &user, const Shown &shown, size_t index,
                      const Policy &policy, int64_t completion_ceiling) {
    const Candidate &candidate = shown.candidates[index];
    const SourceTraits *ability = ability_of(candidate.source);
    const EntryId id = id_of(shown, index);
    if (confirm_temporary(user, id, shown.now)) return;
    if (candidate.source == Source::Sentence) {
        remember_sentence(permit, user, id, shown.now);
        return;
    }
    if (dated(candidate)) return record_date(permit, user, candidate.key, policy);
    if (learned_external(candidate)) return remember_external(user, id, shown.now);
    if (!ability || !learns(ability->memory)) return;
    remember_choice(user, shown, index);
    if (policy.mode == FrequencyMode::Disabled) return;
    if (id.kind == DictionaryKind::Japanese) {
        record_japanese(user, shown, index, policy);
        return;
    }
    if (!ranked(ability->memory)) {
        const Member chosen = member_of(user, shown, index);
        if (chosen.weight > completion_ceiling) return;
        user.commit({entry_of(user, chosen, completion_ceiling + kWeightUnit, shown.now)});
        return;
    }

    const std::vector<Member> group = group_of(user, shown, index);
    const auto found =
        std::find_if(group.begin(), group.end(), [&](const Member &member) { return member.index == index; });
    const size_t from = static_cast<size_t>(found - group.begin());
    if (group.size() < 2) return;
    const Member chosen = *found;
    const Context context{chosen.id.kind, shown.slot()};
    if (user.fixed_position(context, chosen.id.key, chosen.id.text) != 0) return;

    const bool hidden_first = from == 0 && outranked_on_screen(shown, group, chosen);
    const size_t to = hidden_first ? 0 : adjusted_position(policy.mode, policy.step, from + 1) - 1;
    const int64_t counted = user.count(context, chosen.id.key, chosen.id.text);
    const CountRecord cleared{context, chosen.id.key, chosen.id.text, 0};
    if (from == 0 && !hidden_first) {
        if (counted != 0) user.commit({cleared});
        return;
    }
    if (counted + 1 < policy.trigger) {
        user.commit({CountRecord{context, chosen.id.key, chosen.id.text, counted + 1}});
        return;
    }
    std::vector<Record> records = moved(user, shown, group, from, to);
    if (counted != 0) records.emplace_back(cleared);
    user.commit(records);
}

void keep_composed_word(const LearningPermit &permit, UserDictionary &user, const std::string &key,
                        const std::string &text, int64_t now) {
    user.remember_unless_seeded(
        permit, {{DictionaryKind::Pinyin, key, text}, kPieceWeight * kWeightUnit, 0, Origin::Added, now});
}

void keep_as_user_word(const LearningPermit &, UserDictionary &user, const Shown &shown, size_t index) {
    const EntryId id = id_of(shown, index);
    const SourceTraits *ability = ability_of(shown.candidates[index].source);
    if (!ability || !learns(ability->memory) || user.find(id.kind, id.key, id.text)) return;
    const Member chosen = member_of(user, shown, index);
    user.commit({entry_of(user, chosen, chosen.weight, shown.now)});
}

bool pin_listed(UserDictionary &user, const Shown &shown, const std::string &text) {
    const auto index = index_of(shown.candidates, text);
    if (!index) return false;
    const SourceTraits *ability = ability_of(shown.candidates[*index].source);
    if (!ability || !pins(ability->memory) || fixed_position_of(user, shown, *index) != 0) return false;
    if (dictionary_kind_of(shown.candidates[*index]) == DictionaryKind::Japanese) {
        user.commit({japanese_move(user, shown.candidates, *index, shown.kana, 0)});
        user.save();
        return true;
    }
    if (!shown.grid_slot.empty()) {
        write_recent(user, shown, *index);
        user.save();
    }
    if (dictionary_kind_of(shown.candidates[*index]) == DictionaryKind::English) {
        if (const auto record = forgotten_english_position(user, shown.input)) user.commit({*record});
    }
    const std::vector<Member> group = group_of(user, shown, *index);
    const auto found =
        std::find_if(group.begin(), group.end(), [&](const Member &member) { return member.index == *index; });
    const size_t from = static_cast<size_t>(found - group.begin());
    if (group.size() < 2 || (from == 0 && !outranked_on_screen(shown, group, *found))) {
        if (found->id.kind == DictionaryKind::English) {
            user.commit({entry_of(user, *found, found->weight + kWeightUnit, shown.now)});
            user.save();
        }
        return true;
    }
    std::vector<Record> records = moved(user, shown, group, from, 0);
    auto &pin = std::get<EntryRecord>(records.front());
    if (!pin.sentence.pinned()) {
        const UserWord *before = user.find(pin.id.kind, pin.id.key, pin.id.text);
        const bool by_dictionary = before && before->sentence.basis() == SentenceWeight::Basis::DictionaryWeight;
        pin.sentence = SentenceWeight::before_pin(by_dictionary ? pin.dictionary_weight : found->weight);
    }
    if (user.holds_counted_entries()) pin.weight = std::max(pin.weight, (kPinWhileWaitingUnits + 1) * kWeightUnit);
    user.commit(records);
    user.save();
    return true;
}

bool delete_listed(UserDictionary &user, const Shown &shown, const std::string &text) {
    const auto index = index_of(shown.candidates, text);
    if (!index) return false;
    const Candidate &candidate = shown.candidates[*index];
    const SourceTraits *ability = ability_of(candidate.source);
    if (!ability || (!deletes(ability->memory) && !candidate.is_user) || kana_form(candidate)) return false;
    const EntryId id = id_of(shown, *index);
    if (id.kind != DictionaryKind::Japanese && single_character(id)) {
        const UserWord *word = user.find(id.kind, id.key, id.text);
        if (!word || word->deleted) return false;
        user.commit({RemoveRecord{id}});
    } else {
        user.commit({DeleteRecord{id, shown.now}});
    }
    user.save();
    return true;
}

bool fix_listed(UserDictionary &user, const Shown &shown, const std::string &text, int position) {
    const auto index = index_of(shown.candidates, text);
    if (!index || position < 0 || position > kFixedPlaces) return false;
    if (dated(shown.candidates[*index])) {
        if (!fix_date(user, shown.candidates[*index].key, position)) return false;
        user.save();
        return true;
    }
    const EntryId id = id_of(shown, *index);
    if (!can_fix(ability_of(shown.candidates[*index].source), id.kind)) return false;
    const Context context{id.kind, shown.slot()};
    if (position == 0 && user.fixed_position(context, id.key, id.text) == 0) return false;
    user.commit({FixRecord{context, id.key, id.text, position}});
    user.save();
    return true;
}

int actions_on(const UserDictionary &user, const Shown &shown, size_t index) {
    if (index >= shown.candidates.size()) return 0;
    const Candidate &candidate = shown.candidates[index];
    if (dated(candidate)) return kFix;
    const SourceTraits *ability = ability_of(candidate.source);
    const EntryId id = id_of(shown, index);
    int actions = 0;
    if (ability && pins(ability->memory) && fixed_position_of(user, shown, index) == 0) actions |= kPin;
    if (can_fix(ability, id.kind)) actions |= kFix;
    if (!ability || (!deletes(ability->memory) && !candidate.is_user) || kana_form(candidate)) return actions;
    if (id.kind == DictionaryKind::Japanese || !single_character(id)) return actions | kDelete;
    const UserWord *word = user.find(id.kind, id.key, id.text);
    if (word && !word->deleted) actions |= kForget;
    return actions;
}

int64_t fixed_position_of(const UserDictionary &user, const Shown &shown, size_t index) {
    if (index >= shown.candidates.size()) return 0;
    if (dated(shown.candidates[index])) return date_position(user, shown.candidates[index].key);
    const EntryId id = id_of(shown, index);
    return user.fixed_position({id.kind, shown.slot()}, id.key, id.text);
}

bool remove_word(UserDictionary &user, const std::string &text, int64_t now) {
    std::vector<Record> deletions;
    for (size_t i = 0; i < user.size(); ++i) {
        const UserWord &word = user.at(i);
        if (word.value == text) deletions.emplace_back(DeleteRecord{{word.kind, word.key, word.value}, now});
    }
    if (deletions.empty()) return false;
    user.commit(deletions);
    user.save();
    return true;
}

bool add_word(UserDictionary &user, const std::string &key, const std::string &text, int64_t now) {
    if (text.empty() || !is_plain_text(key) || !is_plain_text(text)) return false;
    user.commit({EntryRecord{
        {kind_of_reading(key), key, text}, UserDictionary::kAddedWeight * kWeightUnit, 0, Origin::Added, now}});
    user.save();
    return true;
}

} // namespace learning
} // namespace msime
