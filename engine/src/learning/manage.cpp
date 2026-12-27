#include "learning/manage.h"

#include "msime/kana.h"
#include "msime/utf8.h"

#include <algorithm>
#include <limits>
#include <map>
#include <set>

namespace msime {
namespace learning {

namespace {

constexpr int64_t kDefaultWeight = 10;
constexpr int64_t kJapaneseDefaultWeight = 10000;
constexpr size_t kExportedPinyinCharacters = 2;

struct Found {
    WordRow row;
    int64_t time = 0;
    bool exact = false;
};

bool is_wubi(DictionaryKind kind) {
    return kind == DictionaryKind::Wubi86 || kind == DictionaryKind::Wubi98 || kind == DictionaryKind::WubiNewCentury;
}

std::vector<DictionaryKind> listed_kinds(DictionaryKind kind) {
    if (kind == DictionaryKind::Pinyin) return {DictionaryKind::Pinyin, DictionaryKind::Zhuyin};
    return {kind};
}

std::string search_form(DictionaryKind kind, const std::string &key) {
    if (kind != DictionaryKind::Latin) return key;
    std::string letters;
    std::copy_if(key.begin(), key.end(), std::back_inserter(letters), [](char ch) { return ch != '\''; });
    return letters;
}

int64_t whole_units(int64_t weight) {
    return std::min<int64_t>(weight / kWeightUnit, std::numeric_limits<int32_t>::max());
}

std::optional<BuiltinEntry> builtin_entry(const Builtin &builtin, const EntryId &id) {
    for (BuiltinEntry &entry : builtin.at_key(id.kind, id.key)) {
        if (entry.text == id.text) return std::move(entry);
    }
    return std::nullopt;
}

bool left_by_a_seed_word(const UserDictionary &user, const UserWord &word) {
    return word.origin == Origin::Learned && user.has_seed_sources() &&
           (!word.sentence.pinned() || user.holds_seed(word.kind, word.key, word.value));
}

bool present(const UserDictionary &user, const Builtin &builtin, const EntryId &id) {
    const UserWord *word = user.find(id.kind, id.key, id.text);
    if (word && (word->deleted || word->origin == Origin::Temporary)) return false;
    if (word && !left_by_a_seed_word(user, *word)) return true;
    return builtin_entry(builtin, id).has_value();
}

std::vector<Found> user_listed(const UserDictionary &user, DictionaryKind kind) {
    std::vector<Found> found;
    for (const DictionaryKind each : listed_kinds(kind)) {
        for (const UserWord *word : user.with_prefix(each, "")) {
            if (word->deleted || (word->origin != Origin::Added && word->origin != Origin::Edited)) continue;
            found.push_back({{each, word->key, word->value, whole_units(word->weight)}, word->time, false});
        }
    }
    std::sort(found.begin(), found.end(), [](const Found &a, const Found &b) {
        if (a.time != b.time) return a.time > b.time;
        return a.row.text < b.row.text;
    });
    return found;
}

std::vector<Found> matches(const UserDictionary &user, const Builtin &builtin, DictionaryKind kind,
                           const std::string &wanted, bool whole_key) {
    std::map<std::pair<std::string, std::string>, Found> found;
    const auto accepts = [&](const std::string &key) {
        const std::string form = search_form(kind, key);
        return whole_key ? form == wanted : starts_with(form, wanted);
    };
    const auto take = [&](const std::string &key, const std::string &text, int64_t weight) {
        const std::string form = search_form(kind, key);
        found[{key, text}] = Found{{kind, key, text, weight}, 0, form == wanted};
    };
    const auto take_builtin = [&](const BuiltinEntry &entry) {
        if (user.deleted(kind, entry.key, entry.text)) return;
        take(entry.key, entry.text,
             whole_units(user.effective(kind, entry.key, entry.text, std::max(entry.weight, 0))));
    };
    if (whole_key) {
        for (const BuiltinEntry &entry : builtin.at_key(kind, wanted)) take_builtin(entry);
    } else {
        builtin.each_with_prefix(kind, wanted, take_builtin);
    }
    for (const UserWord *word : user.with_prefix(kind, kind == DictionaryKind::Latin ? std::string() : wanted)) {
        if (word->deleted || word->origin == Origin::Temporary || !accepts(word->key)) continue;
        if (left_by_a_seed_word(user, *word)) continue;
        if (!found.count({word->key, word->value})) take(word->key, word->value, whole_units(word->weight));
    }
    std::vector<Found> out;
    out.reserve(found.size());
    for (auto &item : found) out.push_back(std::move(item.second));
    return out;
}

std::vector<Found> user_listed_under(const UserDictionary &user, const std::vector<std::string> &prefixes) {
    std::vector<Found> found = user_listed(user, DictionaryKind::Japanese);
    const auto outside = [&prefixes](const Found &each) {
        return std::none_of(prefixes.begin(), prefixes.end(),
                            [&each](const std::string &prefix) { return starts_with(each.row.key, prefix); });
    };
    found.erase(std::remove_if(found.begin(), found.end(), outside), found.end());
    return found;
}

int64_t default_weight(DictionaryKind kind) {
    return kind == DictionaryKind::Japanese ? kJapaneseDefaultWeight : kDefaultWeight;
}

bool comes_first(DictionaryKind kind, const Found &a, const Found &b) {
    const bool exact_first = kind == DictionaryKind::English || kind == DictionaryKind::Latin;
    if (exact_first && a.exact != b.exact) return a.exact;
    if (a.row.weight != b.row.weight) return a.row.weight > b.row.weight;
    if (kind == DictionaryKind::Pinyin) return a.row.text < b.row.text;
    if (kind == DictionaryKind::English && a.row.key.size() != b.row.key.size()) {
        return a.row.key.size() < b.row.key.size();
    }
    if (a.row.key != b.row.key) return a.row.key < b.row.key;
    return a.row.text < b.row.text;
}

int64_t weight_above_code(const UserDictionary &user, const Builtin &builtin, DictionaryKind kind,
                          const std::string &code) {
    int64_t top = 0;
    for (const Found &found : matches(user, builtin, kind, code, true)) top = std::max(top, found.row.weight);
    return top + 1;
}

int64_t weight_for_new(const UserDictionary &user, const Builtin &builtin, DictionaryKind kind,
                       const WordDraft &draft) {
    if (draft.weight) return *draft.weight;
    return is_wubi(kind) ? weight_above_code(user, builtin, kind, draft.key) : default_weight(kind);
}

EntryRecord record_of(const Builtin &builtin, const EntryId &id, int64_t weight, Origin origin, int64_t now) {
    const auto shipped = builtin_entry(builtin, id);
    return {id, weight * kWeightUnit, shipped ? static_cast<int64_t>(shipped->weight) * kWeightUnit : 0, origin, now};
}

EntryError stored(UserDictionary &user, const std::vector<Record> &records) {
    if (!user.commit(records, UnsavedChange::Discard)) return EntryError::WriteFailed;
    user.save();
    return EntryError::None;
}

bool holds(const QuickPhrases &phrases, const std::string &code, const std::string &text) {
    return std::any_of(phrases.phrases().begin(), phrases.phrases().end(),
                       [&](const QuickPhrase &phrase) { return phrase.code == code && phrase.text == text; });
}

bool taken_by_another(const QuickPhrases &phrases, const QuickPhrase &draft, const std::optional<PhraseKey> &old) {
    const std::string code = to_lower_ascii(draft.code);
    return std::any_of(phrases.phrases().begin(), phrases.phrases().end(), [&](const QuickPhrase &phrase) {
        const bool itself = old && phrase.code == old->code && phrase.text == old->text;
        return !itself && to_lower_ascii(phrase.code) == code && phrase.text == draft.text;
    });
}

} // namespace

PhrasePage browse_phrases(const QuickPhrases &phrases, const std::string &query, bool whole_code, size_t offset,
                          size_t limit) {
    PhrasePage page;
    const std::string wanted = to_lower_ascii(query);
    if (!std::all_of(wanted.begin(), wanted.end(), is_ascii_letter)) {
        page.rejection = EntryError::Phrase;
        return page;
    }
    std::vector<QuickPhrase> found;
    for (const QuickPhrase &phrase : phrases.phrases()) {
        const std::string code = to_lower_ascii(phrase.code);
        const bool match = wanted.empty() || (whole_code ? code == wanted : starts_with(code, wanted));
        if (match) found.push_back(phrase);
    }
    std::sort(found.begin(), found.end(), [](const QuickPhrase &a, const QuickPhrase &b) {
        if (a.weight != b.weight) return a.weight > b.weight;
        if (a.code != b.code) return a.code < b.code;
        return a.text < b.text;
    });
    page.total = found.size();
    for (size_t i = offset; i < found.size() && page.rows.size() < limit; ++i) page.rows.push_back(found[i]);
    return page;
}

EntryError save_phrase(QuickPhrases &phrases, const std::optional<PhraseKey> &old, const QuickPhrase &draft,
                       int64_t now) {
    if (old && !holds(phrases, old->code, old->text)) return EntryError::Missing;
    const bool moved = !old || old->code != draft.code || old->text != draft.text;
    if (moved && taken_by_another(phrases, draft, old)) return old ? EntryError::ChangedExists : EntryError::Exists;
    std::vector<Record> records;
    if (old && moved) records.emplace_back(PhraseRemoveRecord{old->code, old->text, now});
    records.emplace_back(PhraseRecord{draft.code, draft.text, draft.weight, now});
    return phrases.commit(records, UnsavedChange::Discard) ? EntryError::None : EntryError::WriteFailed;
}

EntryError delete_phrase(QuickPhrases &phrases, const PhraseKey &key, int64_t now) {
    if (!holds(phrases, key.code, key.text)) return EntryError::Missing;
    return phrases.commit({PhraseRemoveRecord{key.code, key.text, now}}, UnsavedChange::Discard)
               ? EntryError::None
               : EntryError::WriteFailed;
}

ImportOutcome import_phrases(QuickPhrases &phrases, const std::vector<QuickPhrase> &drafts, int64_t now) {
    ImportOutcome outcome;
    std::vector<Record> records;
    std::set<std::pair<std::string, std::string>> taken;
    for (const QuickPhrase &draft : drafts) {
        if (!taken.insert({draft.code, draft.text}).second || taken_by_another(phrases, draft, std::nullopt)) {
            ++outcome.skipped;
            continue;
        }
        records.emplace_back(PhraseRecord{draft.code, draft.text, draft.weight, now});
        ++outcome.imported;
    }
    if (!phrases.commit(records, UnsavedChange::Discard)) return {false, 0, 0};
    return outcome;
}

WordPage browse_words(const UserDictionary &user, const Builtin &builtin, DictionaryKind kind, const std::string &query,
                      size_t offset, size_t limit) {
    WordPage page;
    std::vector<Found> found;
    if (query.empty()) {
        found = user_listed(user, kind);
    } else if (kind == DictionaryKind::Japanese) {
        const std::vector<std::string> prefixes = hiragana_prefixes(query);
        if (prefixes.empty()) {
            page.rejection = EntryError::JapaneseReading;
            return page;
        }
        found = user_listed_under(user, prefixes);
        std::sort(found.begin(), found.end(), [&](const Found &a, const Found &b) { return comes_first(kind, a, b); });
    } else {
        std::string wanted;
        if (kind == DictionaryKind::Pinyin) {
            std::set<std::string> keys;
            page.rejection = read_query_keys(query, keys);
            if (page.rejection != EntryError::None) return page;
            for (const std::string &key : keys) {
                for (Found &each : matches(user, builtin, kind, key, true)) found.push_back(std::move(each));
            }
        } else {
            if (is_wubi(kind)) {
                page.rejection = read_wubi_code(query, wanted);
            } else {
                page.rejection = read_english_word(query, wanted);
                wanted = search_form(kind, wanted);
            }
            if (page.rejection != EntryError::None) return page;
            found = matches(user, builtin, kind, wanted, false);
        }
        std::sort(found.begin(), found.end(), [&](const Found &a, const Found &b) { return comes_first(kind, a, b); });
    }
    page.total = found.size();
    for (size_t i = offset; i < found.size() && page.rows.size() < limit; ++i) {
        page.rows.push_back(std::move(found[i].row));
    }
    return page;
}

EntryError add_entry(UserDictionary &user, const Builtin &builtin, DictionaryKind kind, const WordDraft &draft,
                     int64_t now) {
    const EntryId id{kind, draft.key, draft.text};
    if (present(user, builtin, id)) return EntryError::Exists;
    const int64_t weight = weight_for_new(user, builtin, kind, draft);
    return stored(user, {record_of(builtin, id, weight, Origin::Added, now)});
}

EntryError edit_entry(UserDictionary &user, const Builtin &builtin, const EntryId &old, const WordDraft &draft,
                      int64_t now) {
    if (!present(user, builtin, old)) return EntryError::Missing;
    const EntryId id{old.kind, draft.key, draft.text};
    const UserWord *word = user.find(old.kind, old.key, old.text);
    const bool added_by_user = word && word->origin == Origin::Added;
    const int64_t current =
        word ? whole_units(word->weight) : static_cast<int64_t>(builtin_entry(builtin, old)->weight);
    const int64_t weight = draft.weight.value_or(current);
    if (id.key == old.key && id.text == old.text) {
        const Origin origin = added_by_user ? Origin::Added : Origin::Edited;
        return stored(user, {record_of(builtin, id, weight, origin, now)});
    }
    if (present(user, builtin, id)) return EntryError::ChangedExists;
    return stored(user, {DeleteRecord{old, now}, record_of(builtin, id, weight, Origin::Added, now)});
}

EntryError delete_entry(UserDictionary &user, const EntryId &id, int64_t now) {
    return stored(user, {DeleteRecord{id, now}});
}

ImportOutcome import_entries(UserDictionary &user, const Builtin &builtin, DictionaryKind kind,
                             const std::vector<WordDraft> &drafts, int64_t now) {
    ImportOutcome outcome;
    std::vector<Record> records;
    std::set<std::pair<std::string, std::string>> taken;
    std::map<std::string, int64_t> next_in_code;
    for (const WordDraft &draft : drafts) {
        const EntryId id{kind, draft.key, draft.text};
        if (!taken.insert({draft.key, draft.text}).second || present(user, builtin, id)) {
            ++outcome.skipped;
            continue;
        }
        int64_t weight = draft.weight.value_or(default_weight(kind));
        if (is_wubi(kind)) {
            auto found = next_in_code.find(draft.key);
            if (found == next_in_code.end()) {
                found = next_in_code.emplace(draft.key, weight_above_code(user, builtin, kind, draft.key)).first;
            }
            weight = draft.weight.value_or(found->second);
            found->second = std::max(found->second, weight + 1);
        }
        records.push_back(record_of(builtin, id, weight, Origin::Added, now));
        ++outcome.imported;
    }
    if (records.empty()) return outcome;
    if (stored(user, records) != EntryError::None) return {false, 0, 0};
    return outcome;
}

std::vector<WordRow> exported_words(const UserDictionary &user, const Builtin &builtin, DictionaryKind kind) {
    const bool adjusted_too = kind == DictionaryKind::Pinyin;
    std::vector<WordRow> rows;
    for (const UserWord *word : user.with_prefix(kind, "")) {
        if (word->deleted || word->origin == Origin::Temporary) continue;
        if (!adjusted_too && word->origin != Origin::Added) continue;
        if (kind == DictionaryKind::Pinyin && utf8_char_count(word->value) < kExportedPinyinCharacters) continue;
        const EntryId id{kind, word->key, word->value};
        const auto shipped = builtin_entry(builtin, id);
        if (!shipped && left_by_a_seed_word(user, *word)) continue;
        const int64_t weight = user.effective(kind, id.key, id.text, shipped ? shipped->weight : 0);
        rows.push_back({kind, word->key, word->value, whole_units(weight)});
    }
    return rows;
}

} // namespace learning
} // namespace msime
