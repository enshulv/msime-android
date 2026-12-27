#include "learning/selection.h"
#include "msime/learning/user_data.h"
#include "store_support.h"

using namespace store_test;

namespace {

void picking_keeps_a_pin_and_lets_a_counted_character_into_sentences() {
    auto files = memory();
    auto data = UserData::open("u", files, {});
    const msime::learning::EntryId pinned{msime::DictionaryKind::Zhuyin, "ㄧˋ", "易"};
    const msime::learning::EntryId counted{msime::DictionaryKind::Zhuyin, "ㄧˋ", "亦"};
    CHECK(data->words().commit(
        {EntryRecord{pinned, 90 * kWeightUnit, 0, Origin::Learned, 1, msime::SentenceWeight::before_pin(7)}}));
    CHECK(data->words().commit({EntryRecord{counted, 40 * kWeightUnit, 30 * kWeightUnit, Origin::Learned, 1,
                                            msime::SentenceWeight::from_dictionary()}}));
    std::vector<msime::Candidate> shown(3);
    const char *texts[] = {"益", "易", "亦"};
    for (size_t i = 0; i < shown.size(); ++i) {
        shown[i].text = texts[i];
        shown[i].key = "ㄧˋ";
        shown[i].source = msime::source::kQuanpin;
        shown[i].consumed_raw = 2;
        shown[i].weight = 100;
        shown[i].kind = msime::DictionaryKind::Zhuyin;
    }
    for (const size_t index : {size_t{1}, size_t{2}}) {
        record_selection(*msime::LearningPermit::when(true), data->words(), Shown{shown, "u4", 2}, index, Policy{}, 0);
    }
    const msime::UserWord *first = data->words().find(pinned.kind, pinned.key, pinned.text);
    const msime::UserWord *second = data->words().find(counted.kind, counted.key, counted.text);
    CHECK(first && first->sentence == msime::SentenceWeight::before_pin(7));
    CHECK(second && second->sentence == msime::SentenceWeight{});
}

} // namespace

int main() {
    picking_keeps_a_pin_and_lets_a_counted_character_into_sentences();
    return report();
}
