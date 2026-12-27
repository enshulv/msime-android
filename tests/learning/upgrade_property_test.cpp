#include "learning/manage.h"
#include "learning/selection.h"
#include "msime/learning/user_data.h"
#include "store_support.h"

#include <algorithm>
#include <cstdio>
#include <random>
#include <set>

using namespace store_test;

namespace {

constexpr auto kPinyin = msime::DictionaryKind::Pinyin;
constexpr int kUsers = 1500;
constexpr int kPinnedByMain = 10000000;

struct Spelled {
    const char *key;
    const char *text;
    int32_t shipped;
};

const Spelled kWords[] = {{"shi'jie", "世界", 1000}, {"shi'jie", "师姐", 10}, {"shi'jie", "视界", 0},
                          {"shi'jie", "诗界", 0},    {"shi", "是", 500},      {"shi", "时", 100},
                          {"shi", "鍦", 0}};

int32_t shipped_weight(const std::string &key, const std::string &text) {
    for (const Spelled &each : kWords) {
        if (key == each.key && text == each.text) return each.shipped;
    }
    return 0;
}

LegacyCatalog catalog(bool complete) {
    LegacyCatalog out;
    out.weight = [](msime::DictionaryKind kind, const std::string &key,
                    const std::string &text) -> std::optional<int64_t> {
        const int32_t found = kind == kPinyin ? shipped_weight(key, text) : 0;
        return found > 0 ? std::optional<int64_t>(found) : std::nullopt;
    };
    out.top = [](msime::DictionaryKind, const std::string &) -> int64_t { return 1000; };
    out.pinyin_readings = [](const std::string &) { return std::vector<std::pair<std::string, int64_t>>(); };
    out.now = [] { return 1800000000; };
    out.tables_complete = [complete] { return complete; };
    return out;
}

Builtin builtin() {
    Builtin out;
    out.at_key = [](msime::DictionaryKind kind, const std::string &key) {
        std::vector<BuiltinEntry> found;
        for (const Spelled &each : kWords) {
            if (kind == kPinyin && key == each.key && each.shipped > 0) {
                found.push_back({each.key, each.text, each.shipped});
            }
        }
        return found;
    };
    out.each_with_prefix = [](msime::DictionaryKind, const std::string &,
                              const std::function<void(const BuiltinEntry &)> &) {};
    return out;
}

std::vector<msime::Candidate> candidates(const msime::UserDictionary &user, const std::string &key) {
    std::vector<std::pair<int64_t, msime::Candidate>> ranked;
    for (const Spelled &each : kWords) {
        if (key != each.key || user.deleted(kPinyin, key, each.text)) continue;
        if (each.shipped == 0 && !user.find(kPinyin, key, each.text)) continue;
        msime::Candidate candidate;
        candidate.text = each.text;
        candidate.key = key;
        candidate.source = msime::source::kQuanpin;
        candidate.consumed_raw = static_cast<int>(key.size());
        candidate.weight = each.shipped;
        candidate.is_user = each.shipped == 0;
        ranked.emplace_back(user.effective(kPinyin, key, each.text, each.shipped), candidate);
    }
    std::sort(ranked.begin(), ranked.end(), [](const auto &a, const auto &b) {
        return a.first != b.first ? a.first > b.first : a.second.text < b.second.text;
    });
    std::vector<msime::Candidate> out;
    for (auto &item : ranked) out.push_back(std::move(item.second));
    return out;
}

enum class Act { Pin, Pick, Delete, Add, Edit };

struct Step {
    Act act;
    size_t word;
    int64_t number;
};

void perform(msime::UserDictionary &user, const Step &step) {
    const Spelled &target = kWords[step.word];
    const std::string key = target.key;
    const auto shown_candidates = candidates(user, key);
    Shown shown{shown_candidates, key, 1900000000 + step.number};
    const auto at = std::find_if(shown_candidates.begin(), shown_candidates.end(),
                                 [&](const msime::Candidate &each) { return each.text == target.text; });
    const bool listed = at != shown_candidates.end();
    switch (step.act) {
    case Act::Pin:
        if (listed) pin_listed(user, shown, target.text);
        break;
    case Act::Pick:
        if (listed) {
            record_selection(*msime::LearningPermit::when(true), user, shown,
                             static_cast<size_t>(at - shown_candidates.begin()), Policy{}, 0);
        }
        break;
    case Act::Delete:
        if (listed) delete_listed(user, shown, target.text);
        break;
    case Act::Add: add_word(user, key, target.text, shown.now); break;
    case Act::Edit:
        edit_entry(user, builtin(), {kPinyin, key, target.text}, {key, target.text, 20 + step.number}, shown.now);
        break;
    }
}

std::shared_ptr<MemoryFiles> written_by_an_old_version(std::mt19937 &random) {
    auto files = memory();
    std::string journal = line("H\tmsime-userdata\t1\tjournal");
    int sequence = 0;
    for (const Spelled &each : kWords) {
        const auto roll = random() % 4;
        if (roll == 0) continue;
        const int weight = roll == 3 ? kPinnedByMain : 1 + static_cast<int>(random() % 9);
        journal += line(std::to_string(++sequence) + "\tentry\tpinyin\t" + each.key + '\t' + each.text + '\t' +
                        std::to_string(weight) + "\t0\tadded\t0");
    }
    files->set("u/journal.tsv", journal);
    return files;
}

std::string shown(const msime::UserDictionary &user, size_t word) {
    std::string out;
    for (const msime::Candidate &each : candidates(user, kWords[word].key)) out += each.text + ' ';
    return out;
}

std::string outcome(const msime::UserDictionary &user, const std::set<size_t> &edited, bool listing) {
    std::string out;
    for (size_t i = 0; i < std::size(kWords); ++i) {
        const Spelled &each = kWords[i];
        const msime::UserWord *word = user.find(kPinyin, each.key, each.text);
        const bool live = word && !word->deleted;
        out += each.text;
        if (user.deleted(kPinyin, each.key, each.text)) out += " deleted";
        if (live && word->sentence.pinned()) out += " pinned";
        if (listing && live && (word->origin == Origin::Added || word->origin == Origin::Edited)) out += " listed";
        if (listing) out += " [" + shown(user, i) + ']';
        if (live && edited.count(i)) out += " =" + std::to_string(word->weight / kWeightUnit);
        out += ';';
    }
    return out;
}

std::string pin_order(const msime::UserDictionary &user) {
    std::vector<std::pair<int64_t, std::string>> pins;
    for (const Spelled &each : kWords) {
        const msime::UserWord *word = user.find(kPinyin, each.key, each.text);
        if (word && !word->deleted && word->sentence.pinned()) {
            pins.emplace_back(-word->weight, std::string(each.key) + '/' + each.text);
        }
    }
    std::sort(pins.begin(), pins.end(), [](const auto &a, const auto &b) {
        const auto key_a = a.second.substr(0, a.second.find('/'));
        const auto key_b = b.second.substr(0, b.second.find('/'));
        return key_a != key_b ? key_a < key_b : a < b;
    });
    std::string out;
    for (const auto &pin : pins) out += pin.second + ' ';
    return out;
}

void acting_while_waiting_ends_like_acting_after_the_upgrade() {
    int lost_words = 0;
    int reordered = 0;
    int acted_without_dictionaries = 0;
    for (int seed = 0; seed < kUsers; ++seed) {
        std::mt19937 random(static_cast<unsigned>(seed) + 1u);
        auto subject = written_by_an_old_version(random);
        auto reference = copy_of(*subject);
        auto expected = UserData::open("u", reference, catalog(true));
        std::set<size_t> edited;
        bool lacked_dictionaries = false;
        bool picked_a_pin = false;
        const int sessions = 1 + static_cast<int>(random() % 4);
        for (int session = 0; session < sessions; ++session) {
            const auto way = random() % 5;
            subject->set_torn_percent(static_cast<int>(random() % 101));
            if (way == 1) {
                subject->reset_mutations();
                subject->set_crash_at(static_cast<int>(random() % 14));
            }
            if (way == 2) subject->set_full(true);
            {
                auto data = UserData::open("u", subject, catalog(way != 3));
                subject->set_full(false);
                subject->set_crash_at(-1);
                const int steps = subject->crashed() ? 0 : static_cast<int>(random() % 5);
                if (way == 3 && steps > 0) lacked_dictionaries = true;
                const int fills_at = way == 4 ? static_cast<int>(random() % 5) : steps;
                for (int i = 0; i < steps; ++i) {
                    const Step step{static_cast<Act>(random() % 5), random() % std::size(kWords), session * 10 + i};
                    const msime::UserWord *before =
                        expected->words().find(kPinyin, kWords[step.word].key, kWords[step.word].text);
                    const bool live = before && !before->deleted;
                    if (step.act == Act::Add && live) continue;
                    const bool depends_on_the_list = step.act == Act::Pin || step.act == Act::Pick;
                    if (depends_on_the_list && shown(expected->words(), step.word) != shown(data->words(), step.word)) {
                        continue;
                    }
                    if (way == 3 && depends_on_the_list) ++acted_without_dictionaries;
                    if (step.act == Act::Edit && !live && kWords[step.word].shipped == 0) continue;
                    if (step.act == Act::Pick && live && before->sentence.pinned()) picked_a_pin = true;
                    if (i >= fills_at) {
                        subject->set_full(true);
                        subject->set_torn_percent(0);
                        perform(data->words(), step);
                        continue;
                    }
                    if (step.act == Act::Edit) edited.insert(step.word);
                    if (step.act != Act::Edit) edited.erase(step.word);
                    perform(expected->words(), step);
                    perform(data->words(), step);
                }
            }
            subject->set_full(false);
            subject = copy_of(*subject);
        }
        auto data = UserData::open("u", subject, catalog(true));
        const std::string got = outcome(data->words(), edited, !lacked_dictionaries);
        const std::string want = outcome(expected->words(), edited, !lacked_dictionaries);
        if (got != want && ++lost_words <= 3) {
            std::printf("seed %d%s\n  got  %s\n  want %s\n", seed, lacked_dictionaries ? " (no dictionaries)" : "",
                        got.c_str(), want.c_str());
        }
        if (got == want && (!lacked_dictionaries || !picked_a_pin) &&
            pin_order(data->words()) != pin_order(expected->words()) && ++reordered <= 3) {
            std::printf("seed %d%s order\n  got  %s\n  want %s\n", seed,
                        lacked_dictionaries ? " (no dictionaries)" : "", pin_order(data->words()).c_str(),
                        pin_order(expected->words()).c_str());
        }
    }
    std::printf("words differ %d, pin order differs %d, acted %d\n", lost_words, reordered, acted_without_dictionaries);
    CHECK(lost_words == 0);
    CHECK(reordered == 0);
    CHECK(acted_without_dictionaries > 100);
}

} // namespace

int main() {
    acting_while_waiting_ends_like_acting_after_the_upgrade();
    return report();
}
