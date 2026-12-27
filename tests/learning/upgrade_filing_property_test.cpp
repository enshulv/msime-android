#include "msime/learning/user_data.h"
#include "store_support.h"

#include <cstdio>
#include <random>
#include <set>

using namespace store_test;

namespace {

constexpr auto kPinyin = msime::DictionaryKind::Pinyin;
constexpr int kUsers = 2000;

EntryId filed(const std::string &key, const std::string &text) {
    if (key == "k4") return {msime::DictionaryKind::Zhuyin, "ㄅ", text};
    if (text == "t2") return {msime::DictionaryKind::Wubi86, key, text};
    if (key == "k5" && text == "t3") return {kPinyin, "k5x", text};
    return {kPinyin, key, text};
}

std::string typed_before(const std::string &key) {
    return key == "k4" ? "ㄅ" : key;
}

LegacyCatalog table(bool complete) {
    LegacyCatalog out;
    out.weight = [](msime::DictionaryKind kind, const std::string &key,
                    const std::string &text) -> std::optional<int64_t> {
        if (kind == kPinyin && (text == "t0" || text == "t1")) return 100 * (key.back() - '0' + 1) + (text == "t0");
        if (kind == msime::DictionaryKind::Wubi86 && text == "t2") return 7;
        return std::nullopt;
    };
    out.top = [](msime::DictionaryKind, const std::string &) -> int64_t { return 700; };
    out.pinyin_readings = [](const std::string &text) {
        std::vector<std::pair<std::string, int64_t>> readings;
        if (text == "t3") readings.emplace_back("k5x", 50);
        return readings;
    };
    out.now = [] { return 1800000000; };
    out.tables_complete = [complete] { return complete; };
    return out;
}

std::string key_of(std::mt19937 &random) {
    return "k" + std::to_string(2 + random() % 4);
}

std::string text_of(std::mt19937 &random) {
    return "t" + std::to_string(random() % 4);
}

Record action(std::mt19937 &random, const EntryId &id) {
    const auto weight = static_cast<int64_t>(1 + random() % 5000) * kWeightUnit;
    switch (random() % 4) {
    case 0: return EntryRecord{id, weight, 0, Origin::Learned, 1900000000};
    case 1:
        return EntryRecord{id,         (kPinWhileWaitingUnits + 1 + static_cast<int64_t>(random() % 50)) * kWeightUnit,
                           0,          Origin::Learned,
                           1900000000, msime::SentenceWeight::before_pin(1 + static_cast<int64_t>(random() % 9))};
    case 2: return DeleteRecord{id, 1900000000};
    default: return RemoveRecord{id};
    }
}

std::string standing(const UserState &state) {
    std::string out;
    for (const char *key : {"k2", "k3", "k4", "k5"}) {
        for (const char *text : {"t0", "t1", "t2", "t3"}) {
            const EntryId id = filed(key, text);
            out += id.key + '/' + id.text;
            if (state.deleted(id)) out += " deleted";
            if (const EntryRecord *entry = state.entry(id)) {
                out += ' ' + std::to_string(entry->weight) + (entry->sentence.pinned() ? " pinned" : "");
            }
            out += ';';
        }
    }
    return out;
}

void filing_elsewhere_keeps_what_was_done_while_waiting() {
    int wrong = 0;
    for (int seed = 0; seed < kUsers; ++seed) {
        std::mt19937 random(static_cast<unsigned>(seed) + 77u);
        auto files = memory();
        std::string journal = line("H\tmsime-userdata\t1\tjournal");
        for (int i = 1; i <= 10; ++i) {
            const std::string key = key_of(random);
            const std::string text = text_of(random);
            const int count = random() % 3 ? 1 + static_cast<int>(random() % 9) : 10000000;
            journal += line(std::to_string(i) + "\tentry\tpinyin\t" + typed_before(key) + '\t' + text + '\t' +
                            std::to_string(count) + "\t0\tadded\t0");
        }
        files->set("u/journal.tsv", journal);
        auto reference = copy_of(*files);
        auto expected = UserData::open("u", reference, table(true));
        std::set<std::string> touched;
        const int sessions = 1 + static_cast<int>(random() % 4);
        for (int session = 0; session < sessions; ++session) {
            const auto way = random() % 4;
            files->set_torn_percent(static_cast<int>(random() % 101));
            if (way == 1) {
                files->reset_mutations();
                files->set_crash_at(static_cast<int>(random() % 14));
            }
            if (way == 2) files->set_full(true);
            {
                auto data = UserData::open("u", files, table(way != 3));
                files->set_full(false);
                files->set_crash_at(-1);
                const int steps = files->crashed() ? 0 : static_cast<int>(random() % 6);
                for (int i = 0; i < steps; ++i) {
                    const std::string key = key_of(random);
                    const std::string text = text_of(random);
                    const EntryId id = filed(key, text);
                    Record done = action(random, id);
                    Record seen = done;
                    const bool taking_out = !std::holds_alternative<EntryRecord>(done);
                    if (way == 3 && taking_out && data->words().find(kPinyin, typed_before(key), text) &&
                        !touched.count(id.key + '/' + id.text) && random() % 2) {
                        const EntryId before{kPinyin, typed_before(key), text};
                        if (auto *deletion = std::get_if<DeleteRecord>(&done)) deletion->id = before;
                        if (auto *removal = std::get_if<RemoveRecord>(&done)) removal->id = before;
                    }
                    touched.insert(id.key + '/' + id.text);
                    data->words().commit({done});
                    expected->words().commit({seen});
                }
            }
            files = copy_of(*files);
        }
        UserData::open("u", files, table(true));
        const UserStore got("u", copy_of(*files));
        const UserStore want("u", copy_of(*reference));
        if (standing(got.state()) != standing(want.state()) && ++wrong <= 3) {
            std::printf("seed %d\n  got  %s\n  want %s\n", seed, standing(got.state()).c_str(),
                        standing(want.state()).c_str());
        }
    }
    std::printf("wrong %d\n", wrong);
    CHECK(wrong == 0);
}

} // namespace

int main() {
    filing_elsewhere_keeps_what_was_done_while_waiting();
    return report();
}
