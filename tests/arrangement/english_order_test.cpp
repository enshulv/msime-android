#include "arrangement/english.h"
#include "query/english_listing.h"
#include "support.h"

#include <initializer_list>
#include <utility>
#include <vector>

using msime::Candidate;

namespace {

std::vector<Candidate> words(std::initializer_list<std::pair<const char *, int>> list) {
    std::vector<Candidate> out;
    for (const auto &[text, weight] : list) {
        Candidate candidate;
        candidate.text = text;
        candidate.source = msime::source::kEnglish;
        candidate.weight = weight;
        out.push_back(candidate);
    }
    return out;
}

std::string texts(const std::vector<Candidate> &list) {
    std::string out;
    for (const auto &candidate : list) out += (out.empty() ? "" : "|") + candidate.text;
    return out;
}

std::string ordered(std::vector<Candidate> list, const std::string &typed) {
    msime::arrangement::arrange_english(list, typed);
    return texts(list);
}

std::string cased(const char *word, const std::string &typed) {
    return ordered(words({{word, 1}}), typed);
}

} // namespace

std::vector<msime::WordItem> numbered(size_t count) {
    std::vector<msime::WordItem> out;
    for (size_t i = 0; i < count; ++i) {
        out.push_back({"zz" + std::to_string(i), "", "zz" + std::to_string(i), static_cast<int32_t>(100000 - i)});
    }
    return out;
}

std::string listed_from(const std::vector<msime::WordItem> &items, const msime::RecordedWords &recorded,
                        const std::string &typed, const std::vector<std::string> &ahead = {}) {
    std::vector<const msime::WordItem *> found;
    for (const auto &item : items) found.push_back(&item);
    const auto kept = msime::listable_words(found, recorded, typed, ahead);
    std::string tail;
    for (size_t i = msime::kEnglishLimit; i < kept.size(); ++i) tail += kept[i]->value + '|';
    return std::to_string(kept.size()) + ':' + tail;
}

void words_past_the_limit_are_left_out_unless_they_can_still_be_listed() {
    constexpr size_t limit = msime::kEnglishLimit;
    std::vector<msime::WordItem> items = numbered(limit + 5);
    CHECK(listed_from(items, {}, "zz") == "1000:");

    items[limit].weight = items[limit - 1].weight;
    CHECK(listed_from(items, {}, "zz") == "1001:zz1000|");

    items.push_back({"zz", "", "zz", 1});
    items.push_back({"zzq", "", "zzq", 1});
    CHECK(listed_from(items, {}, "zz") == "1002:zz1000|zz|");
    CHECK(listed_from(items, {{"zzq", "zzq"}}, "zz") == "1003:zz1000|zz|zzq|");

    items = numbered(limit + 2);
    items[1].value = "ZZ0";
    CHECK(listed_from(items, {}, "zz") == "1000:");
    CHECK(listed_from(items, {}, "ZZ") == "1001:zz1000|");

    items = numbered(limit + 2);
    CHECK(listed_from(items, {}, "zz", {"zz0"}) == "1001:zz1000|");
}

int main() {
    words_past_the_limit_are_left_out_unless_they_can_still_be_listed();
    CHECK(ordered(words({{"held", 80}, {"he", 5}, {"help", 90}}), "he") == "he|help|held");
    CHECK(ordered(words({{"abcd", 5}, {"abc", 5}, {"abb", 5}, {"ab", 1}}), "a") == "abb|abc|abcd|ab");
    CHECK(ordered(words({{"Wiki", 1}, {"wikis", 100}, {"wiki", 9}}), "WiKi") == "WiKi|WiKis");

    CHECK(cased("Wikipedia", "wiki") == "Wikipedia");
    CHECK(cased("Nashville", "NAS") == "NASHVILLE");
    CHECK(cased("name", "NA") == "NAME");
    CHECK(cased("test", "Tes") == "Test");
    CHECK(cased("McDonald", "McD") == "McDonald");
    CHECK(cased("mcdonald", "McD") == "McDonald");
    CHECK(cased("to", "T") == "To");
    CHECK(cased("according to", "Accordingt") == "According to");
    CHECK(cased("2-dimensional", "Dimensional") == "2-Dimensional");
    CHECK(cased("courage", "Kerrage") == "Courage");
    CHECK(cased("courage", "kerrage") == "courage");
    CHECK(cased("Kresge", "kerrage") == "Kresge");
    CHECK(cased("iPhone", "iph") == "iPhone");

    CHECK(ordered(words({{"copyright", 9}, {"Copyright", 5}}), "COPY") == "COPYRIGHT");

    std::vector<Candidate> kept = words({{"Nashville", 1}});
    msime::arrangement::arrange_english(kept, "NAS");
    CHECK(kept.size() == 1 && kept[0].word == "Nashville");

    std::vector<Candidate> none;
    msime::arrangement::arrange_english(none, "Qzxv");
    CHECK(none.size() == 1 && none[0].text == "Qzxv" && none[0].source == msime::source::kRaw &&
          none[0].consumed_raw == 4);

    std::vector<Candidate> corrections = words({{"courage", 1}, {"carriage", 99}});
    msime::arrangement::arrange_corrections(corrections, "Kerrage", true);
    CHECK(texts(corrections) == "Kerrage|Courage|Carriage");
    CHECK(corrections[0].source == msime::source::kRaw && !corrections[0].marked);
    CHECK(corrections[1].source == msime::source::kEnglishCorrection && corrections[1].marked);
    CHECK(corrections[1].word == "courage" && corrections[1].consumed_raw == 7);

    std::vector<Candidate> unmarked = words({{"courage", 1}});
    msime::arrangement::arrange_corrections(unmarked, "Kerrage", false);
    CHECK(unmarked.size() == 2 && unmarked[1].source == msime::source::kEnglishCorrection && !unmarked[1].marked);

    std::vector<Candidate> many;
    for (int i = 0; i < 1200; ++i) {
        Candidate candidate;
        candidate.text = "a" + std::to_string(i);
        many.push_back(candidate);
    }
    msime::arrangement::arrange_english(many, "a");
    CHECK(many.size() == 1000);
    return report();
}
