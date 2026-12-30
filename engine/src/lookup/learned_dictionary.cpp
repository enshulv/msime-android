#include "lookup/learned_dictionary.h"

#include <algorithm>
#include <unordered_set>

namespace msime {

namespace {

bool heavier(const WordItem *a, const WordItem *b) {
    if (a->score_weight() != b->score_weight()) return a->score_weight() > b->score_weight();
    return a->value < b->value;
}

std::string spelled(const std::string &key, const std::string &text) {
    return key + '\t' + text;
}

bool spells_a_letter_word(const std::string &text) {
    const auto letter = [](char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); };
    const auto wide = [](char c) { return static_cast<unsigned char>(c) >= 0x80; };
    return std::any_of(text.begin(), text.end(), letter) && std::any_of(text.begin(), text.end(), wide);
}

bool remembered_without_an_entry(const UserWord &word) {
    return word.learned() && !word.offered_alone() && spells_a_letter_word(word.value);
}

bool offered_without_an_entry(const UserWord &word) {
    return word.offered_alone() || remembered_without_an_entry(word);
}

} // namespace

const Dictionary &LearnedDictionary::bind(const Dictionary &base, const UserDictionary *user, DictionaryKind kind) {
    if (!user) return base;
    if (base_ != &base || user_ != user || kind_ != kind || user_revision_ != user->revision() ||
        base_revision_ != base.revision()) {
        by_key_.clear();
        by_jp_.clear();
        by_prefix_.clear();
        items_.clear();
        base_ = &base;
        user_ = user;
        kind_ = kind;
        user_revision_ = user->revision();
        base_revision_ = base.revision();
    }
    return *this;
}

std::vector<const WordItem *>
LearnedDictionary::with_seeds(const std::vector<const WordItem *> &shipped,
                              const std::vector<const learning::SeedWord *> &seeds) const {
    std::vector<const WordItem *> out = shipped;
    if (seeds.empty()) return out;
    std::unordered_set<std::string> present;
    for (const WordItem *item : shipped) present.insert(spelled(item->key, item->value));
    for (const learning::SeedWord *seed : seeds) {
        if (present.count(spelled(seed->key, seed->text)) || user_->owns(kind_, seed->key, seed->text)) continue;
        items_.push_back(WordItem{seed->key, seed->jp, seed->text, seed->weight});
        items_.back().seeded = true;
        out.push_back(&items_.back());
    }
    std::sort(out.begin(), out.end(), heavier);
    return out;
}

std::vector<const WordItem *> LearnedDictionary::merge(const std::vector<const WordItem *> &base,
                                                       const std::vector<const UserWord *> &words) const {
    std::unordered_map<std::string, const UserWord *> pending;
    for (const UserWord *word : words) pending.emplace(spelled(word->key, word->value), word);
    std::vector<const WordItem *> out;
    out.reserve(base.size() + words.size());
    for (const WordItem *item : base) {
        const auto found = pending.find(spelled(item->key, item->value));
        if (found == pending.end()) {
            out.push_back(item);
            continue;
        }
        if (!found->second->deleted) {
            items_.push_back(*item);
            items_.back().effective = effective_weight(*found->second, item->total_weight());
            items_.back().sentence = found->second->sentence;
            out.push_back(&items_.back());
        }
        pending.erase(found);
    }
    for (const auto &item : pending) {
        const UserWord &word = *item.second;
        if (word.deleted || !offered_without_an_entry(word)) continue;
        items_.push_back(WordItem{word.key, word.jp, word.value, 0, 0, word.weight});
        if (remembered_without_an_entry(word)) {
            items_.back().weight = static_cast<int32_t>(word.dictionary_weight / learning::kWeightUnit);
            items_.back().effective = effective_weight(word, items_.back().weight);
        }
        items_.back().added = word.added() || word.sentence.pinned();
        items_.back().sentence = word.sentence;
        out.push_back(&items_.back());
    }
    std::sort(out.begin(), out.end(), heavier);
    return out;
}

const std::vector<const WordItem *> &LearnedDictionary::cached(Cache &cache, const std::string &key,
                                                               const std::vector<const WordItem *> &base,
                                                               const std::vector<const learning::SeedWord *> &seeds,
                                                               const std::vector<const UserWord *> &words) const {
    if (words.empty() && seeds.empty()) return base;
    const auto found = cache.find(key);
    if (found != cache.end()) return found->second;
    return cache.emplace(key, merge(with_seeds(base, seeds), words)).first->second;
}

const std::vector<const WordItem *> &LearnedDictionary::lookup(const std::string &key) const {
    return cached(by_key_, key, base_->lookup(key), user_->seeds().at_key(kind_, key),
                  user_->records_at_key(kind_, key));
}

const std::vector<const WordItem *> &LearnedDictionary::lookup_jp(const std::string &jp) const {
    return cached(by_jp_, jp, base_->lookup_jp(jp), user_->seeds().at_jp(kind_, jp), user_->records_at_jp(kind_, jp));
}

const std::vector<const WordItem *> &LearnedDictionary::heaviest_jp(const std::string &jp) const {
    if (user_->records_at_jp(kind_, jp).empty() && user_->seeds().at_jp(kind_, jp).empty()) {
        return base_->heaviest_jp(jp);
    }
    return lookup_jp(jp);
}

std::vector<const WordItem *>
LearnedDictionary::merge_prefix(const std::string &prefix, size_t limit,
                                std::vector<const WordItem *> (Dictionary::*find)(const std::string &, size_t) const,
                                const std::string &wanted) const {
    const std::vector<const UserWord *> words = user_->records_with_prefix(kind_, wanted);
    if (words.empty() && !user_->seeds().has_prefix(kind_, wanted)) return (base_->*find)(prefix, limit);
    const std::string slot = std::to_string(limit) + (wanted == prefix ? 'r' : 's') + prefix;
    const auto found = by_prefix_.find(slot);
    if (found != by_prefix_.end()) return found->second;
    const size_t deletions = static_cast<size_t>(
        std::count_if(words.begin(), words.end(), [](const UserWord *word) { return word->deleted; }));
    const size_t reach = limit + deletions;
    std::vector<const WordItem *> out =
        merge(with_seeds((base_->*find)(prefix, reach), user_->seeds().with_prefix(kind_, wanted, reach)), words);
    for (size_t i = out.size(); i > limit; --i) {
        if (!out[i - 1]->added) out.erase(out.begin() + static_cast<std::ptrdiff_t>(i - 1));
    }
    by_prefix_.emplace(slot, out);
    return out;
}

bool LearnedDictionary::has_prefix(const std::string &prefix) const {
    if (base_->has_prefix(prefix) || user_->seeds().has_prefix(kind_, prefix)) return true;
    const std::vector<const UserWord *> words = user_->with_prefix(kind_, prefix);
    return std::any_of(words.begin(), words.end(),
                       [](const UserWord *word) { return offered_without_an_entry(*word); });
}

std::vector<const WordItem *> LearnedDictionary::lookup_prefix(const std::string &key, size_t limit) const {
    if (key.empty()) return {};
    return merge_prefix(key, limit, &Dictionary::lookup_prefix, key + "'");
}

std::vector<const WordItem *> LearnedDictionary::lookup_raw_prefix(const std::string &prefix, size_t limit) const {
    return merge_prefix(prefix, limit, &Dictionary::lookup_raw_prefix, prefix);
}

} // namespace msime
