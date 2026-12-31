#include "language_support.h"

#include "msime/lookup/lattice.h"
#include "msime/lookup/nine_key.h"
#include "msime/lookup/sentence.h"
#include "msime/resources/language_model.h"
#include "msime/utf8.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <iterator>

using namespace msime;

namespace {

struct Decoder {
    Dictionary dict;
    LanguageModel model;
    DecodeOptions options;

    Decoder(const std::vector<DictionaryEntry> &entries, const ModelWords &words) {
        write_dictionary("sentence.dict", entries);
        CHECK(dict.load("sentence.dict"));
        const std::string path = build_model("sentence", words);
        CHECK(model.load(path));
        std::remove("sentence.dict");
        std::remove(path.c_str());
        options.jianpin_enabled = false;
    }

    std::vector<Candidate> decode(const std::string &input, bool with_model) {
        DecodeOptions used = options;
        used.model = with_model ? &model : nullptr;
        return decode_quanpin(input, dict, used);
    }
};

std::vector<Candidate> sentences(const std::vector<Candidate> &all) {
    std::vector<Candidate> out;
    std::copy_if(all.begin(), all.end(), std::back_inserter(out),
                 [](const Candidate &c) { return c.source == std::string(source::kSentence); });
    return out;
}

std::string only_sentence(const std::vector<Candidate> &all) {
    const auto found = sentences(all);
    if (found.size() == 1) return found.front().text;
    return "sentence rows: " + std::to_string(found.size());
}

bool same(const std::vector<Candidate> &a, const std::vector<Candidate> &b) {
    if (a.size() != b.size()) return false;
    for (size_t i = 0; i < a.size(); ++i) {
        if (a[i].text != b[i].text || a[i].score != b[i].score || a[i].weight != b[i].weight ||
            a[i].source != b[i].source || a[i].annotation != b[i].annotation || a[i].key != b[i].key)
            return false;
    }
    return true;
}

std::chrono::steady_clock::time_point stalled_clock() {
    static int ticks = 0;
    return std::chrono::steady_clock::time_point(std::chrono::seconds(++ticks));
}

std::chrono::steady_clock::time_point frozen_clock() {
    return std::chrono::steady_clock::time_point(std::chrono::seconds(1));
}

const std::vector<DictionaryEntry> kWords = {
    {"wo", "我", 900000},    {"wo", "窝", 100000}, {"xiang", "想", 800000}, {"xiang", "向", 300000},
    {"xiang", "象", 200000}, {"ni", "你", 900000}, {"ni", "泥", 100000},
};

const ModelWords kModel = {
    {{"我", -1.0}, {"窝", -3.0}, {"想", -2.0}, {"向", -2.0}, {"象", -2.0}, {"你", -1.0}, {"泥", -3.0}},
    {{"<s> 窝", -0.1}, {"窝 象", -0.1}, {"象 泥", -0.1}}};

void the_model_chooses_the_words() {
    Decoder decoder(kWords, kModel);
    CHECK(only_sentence(decoder.decode("woxiangni", false)) == "我想你");
    CHECK(only_sentence(decoder.decode("woxiangni", true)) == "窝象泥");
}

void the_model_leaves_the_position_of_the_sentence_alone() {
    Decoder decoder(kWords, kModel);
    const auto without = decoder.decode("woxiangni", false);
    const auto with = decoder.decode("woxiangni", true);
    CHECK(sentences(without).size() == 1 && sentences(with).size() == 1);
    if (sentences(without).size() == 1 && sentences(with).size() == 1) {
        CHECK(sentences(without).front().score == sentences(with).front().score);
        CHECK(sentences(with).front().consumed_raw == 9);
        CHECK(sentences(with).front().whole);
        CHECK(sentences(with).front().key == "wo'xiang'ni");
    }
}

void dictionary_weight_only_breaks_ties() {
    const ModelWords flat = {{{"我", -2.0}, {"窝", -2.0}, {"想", -2.0}, {"向", -2.0}, {"象", -2.0}}, {}};
    Decoder decoder(kWords, flat);
    CHECK(only_sentence(decoder.decode("woxiang", true)) == "我想");
}

void rare_readings_are_held_back() {
    const std::vector<DictionaryEntry> words = {{"gun", "滚", 1000000}, {"gun", "卷", 10}, {"qi", "七", 500000}};
    const ModelWords model = {{{"滚", -3.0}, {"卷", -2.0}, {"七", -2.0}}, {{"<s> 卷", -1.5}}};
    Decoder decoder(words, model);
    CHECK(only_sentence(decoder.decode("gunqi", true)) == "滚七");
}

void one_row_covers_every_segmentation() {
    const std::vector<DictionaryEntry> words = {{"fan", "反", 500000},
                                                {"gan", "感", 500000},
                                                {"fang", "方", 500000},
                                                {"an", "案", 500000},
                                                {"ba", "吧", 500000}};
    const ModelWords model = {{{"反", -2.0}, {"感", -2.0}, {"方", -2.0}, {"案", -2.0}, {"吧", -2.0}},
                              {{"反 感", -0.1}}};
    Decoder decoder(words, model);
    CHECK(sentences(decoder.decode("fanganba", false)).size() == 1);
    CHECK(only_sentence(decoder.decode("fanganba", true)) == "反感吧");
    CHECK(only_sentence(decoder.decode("fang'anba", true)) == "方案吧");
}

void a_sentence_that_repeats_a_listed_word_gives_no_row() {
    std::vector<DictionaryEntry> words = kWords;
    words.push_back({"wo'xiang", "我想", 50000});
    const ModelWords model = {{{"我想", -0.5}, {"我", -2.0}, {"想", -2.0}, {"窝", -3.0}, {"向", -2.5}}, {}};
    Decoder decoder(words, model);
    CHECK(sentences(decoder.decode("woxiang", true)).empty());

    decoder.options.sentence_show_next = true;
    CHECK(only_sentence(decoder.decode("woxiang", true)) == "我向");
}

void the_next_sentence_is_shown_without_a_model_too() {
    std::vector<DictionaryEntry> words = kWords;
    words.push_back({"wo'xiang", "我想", 5});
    Decoder decoder(words, kModel);
    CHECK(sentences(decoder.decode("woxiang", false)).empty());

    decoder.options.sentence_show_next = true;
    CHECK(only_sentence(decoder.decode("woxiang", false)) == "我向");
}

void the_badge_marks_sentence_rows_only() {
    Decoder decoder(kWords, kModel);
    for (bool with_model : {false, true}) {
        decoder.options.sentence_badge = false;
        for (const auto &candidate : decoder.decode("woxiangni", with_model))
            CHECK(candidate.annotation != "〔Trigram〕");
        decoder.options.sentence_badge = true;
        for (const auto &candidate : decoder.decode("woxiangni", with_model)) {
            CHECK((candidate.annotation == "〔Trigram〕") == (candidate.source == std::string(source::kSentence)));
        }
    }
}

void a_slow_model_leaves_the_result_as_without_a_model() {
    Decoder decoder(kWords, kModel);
    decoder.options.clock = stalled_clock;
    CHECK(same(decoder.decode("woxiangni", true), decoder.decode("woxiangni", false)));
    decoder.options.clock = frozen_clock;
    CHECK(only_sentence(decoder.decode("woxiangni", true)) == "窝象泥");
}

std::chrono::steady_clock::time_point creeping_clock() {
    static int ticks = 0;
    return std::chrono::steady_clock::time_point(std::chrono::milliseconds(++ticks / 8));
}

void a_slow_machine_gives_the_same_rows_as_an_idle_one() {
    Decoder decoder(kWords, kModel);
    for (const char *input : {"woxiangni", "woxiangniwoxiangniwoxiangni"}) {
        decoder.options.clock = frozen_clock;
        const auto idle = decoder.decode(input, true);
        decoder.options.clock = creeping_clock;
        CHECK(same(decoder.decode(input, true), idle));
    }
}

void work_past_the_limit_still_lets_the_model_choose() {
    Decoder decoder(kWords, kModel);
    decoder.options.clock = frozen_clock;
    for (size_t limit : {0, 1, 5, 20}) {
        decoder.options.sentence_work_limit = limit;
        const auto limited = decoder.decode("woxiangni", true);
        CHECK(sentences(limited).size() == 1);
        CHECK(only_sentence(limited) == "窝象泥");
        CHECK(same(decoder.decode("woxiangni", true), limited));
    }
}

int guard_reports = 0;

void the_time_guard_is_reported_and_an_idle_search_never_trips_it() {
    Decoder decoder(kWords, kModel);
    decoder.model.on_guard([] { ++guard_reports; });
    decoder.options.clock = frozen_clock;
    decoder.decode("woxiangni", true);
    CHECK(guard_reports == 0);
    decoder.options.clock = stalled_clock;
    decoder.decode("woxiangni", true);
    CHECK(guard_reports > 0);
}

void an_unloaded_model_changes_nothing() {
    Decoder decoder(kWords, kModel);
    LanguageModel empty;
    DecodeOptions used = decoder.options;
    used.model = &empty;
    CHECK(same(decode_quanpin("woxiangni", decoder.dict, used), decoder.decode("woxiangni", false)));
}

void sentences_still_need_two_complete_syllables() {
    Decoder decoder(kWords, kModel);
    CHECK(sentences(decoder.decode("wo", true)).empty());
    CHECK(sentences(decoder.decode("wxn", true)).empty());
    CHECK(sentences(decoder.decode("woxia", true)).empty() == sentences(decoder.decode("woxia", false)).empty());
    decoder.options.sentence_enabled = false;
    CHECK(sentences(decoder.decode("woxiangni", true)).empty());
}

void long_input_stays_within_bounds() {
    Decoder decoder(kWords, kModel);
    decoder.options.clock = frozen_clock;
    std::string input;
    for (int i = 0; i < 16; ++i) input += "woxiangni";
    const size_t rows = sentences(decoder.decode(input, true)).size();
    CHECK(rows >= 1 && rows <= 3);
}

const std::vector<DictionaryEntry> kHomophones = {
    {"wo", "我", 900000}, {"wo", "窝", 800000}, {"xiang", "想", 800000}, {"xiang", "向", 300000},
    {"ni", "你", 900000}, {"ni", "泥", 800000}, {"men", "们", 900000},   {"men", "门", 800000}};

size_t differing_characters(const std::string &first, const std::string &second) {
    const std::u32string a = utf8_to_utf32(first);
    const std::u32string b = utf8_to_utf32(second);
    if (a.size() != b.size()) return std::max(a.size(), b.size());
    size_t different = 0;
    for (size_t i = 0; i < a.size(); ++i) different += a[i] != b[i];
    return different;
}

void a_common_word_outweighs_a_slight_preference_of_the_model() {
    const std::vector<DictionaryEntry> words = {{"wo", "我", 900000}, {"wo", "窝", 5000}, {"xiang", "想", 800000}};
    const ModelWords slight = {{{"我", -2.0}, {"窝", -1.8}, {"想", -2.0}}, {}};
    CHECK(only_sentence(Decoder(words, slight).decode("woxiang", true)) == "我想");

    const ModelWords strong = {{{"我", -4.0}, {"窝", -0.1}, {"想", -2.0}}, {}};
    CHECK(only_sentence(Decoder(words, strong).decode("woxiang", true)) == "窝想");
}

void a_bigram_model_leans_on_the_dictionary_more_than_a_trigram_model() {
    const std::vector<DictionaryEntry> words = {{"wo", "我", 900000}, {"wo", "窝", 5000}, {"xiang", "想", 800000}};
    ModelWords model = {{{"我", -3.3}, {"窝", -2.0}, {"想", -2.0}, {"他", -2.0}}, {{"他 他", -0.5}}};
    CHECK(only_sentence(Decoder(words, model).decode("woxiang", true)) == "我想");

    model.trigrams = {{"他 他 他", -0.5}};
    CHECK(only_sentence(Decoder(words, model).decode("woxiang", true)) == "窝想");
}

LikelySentence composed(Decoder &decoder, bool with_model) {
    DecodeOptions used = decoder.options;
    used.model = with_model ? &decoder.model : nullptr;
    SentenceSearch search(decoder.dict, used);
    const auto found = search.compose(2, [](size_t first, size_t count) {
        std::vector<SpanWord> words;
        if (count != 1) return words;
        if (first == 0) return std::vector<SpanWord>{{"我", "wo", 900000}, {"窝", "wo", 5000}};
        return std::vector<SpanWord>{{"想", "xiang", 800000}};
    });
    CHECK(found.has_value());
    return found.value_or(LikelySentence{});
}

void a_small_model_words_a_composed_reading_and_a_trigram_model_also_scores_it() {
    ModelWords words = {{{"我", -4.0}, {"窝", -0.1}, {"想", -2.0}, {"他", -2.0}}, {{"他 他", -0.5}}};
    Decoder bigram(kWords, words);
    CHECK(composed(bigram, false).text == "我想");
    CHECK(composed(bigram, true).text == "窝想");
    CHECK(composed(bigram, true).score == composed(bigram, false).score);

    const ModelWords slight = {{{"我", -2.0}, {"窝", -1.8}, {"想", -2.0}, {"他", -2.0}}, {{"他 他", -0.5}}};
    Decoder barely(kWords, slight);
    CHECK(composed(barely, true).text == "我想");

    words.trigrams = {{"他 他 他", -0.5}};
    Decoder trigram(kWords, words);
    CHECK(composed(trigram, true).text == "窝想");
    ModelWords surer = words;
    surer.unigrams[1].second += 0.05;
    Decoder confident(kWords, surer);
    CHECK(composed(confident, true).text == "窝想");
    CHECK(std::abs(composed(confident, true).score - composed(trigram, true).score - 0.05) < 1e-4);
}

void a_close_homophone_sentence_follows_the_first_one() {
    const ModelWords model = {
        {{"我", -1.0}, {"想", -2.0}, {"向", -2.2}, {"你", -1.0}, {"泥", -6.0}, {"们", -1.0}, {"门", -6.0}}, {}};
    Decoder decoder(kHomophones, model);
    const auto found = sentences(decoder.decode("woxiangnimen", true));
    CHECK(found.size() == 2);
    CHECK(found.size() == 2 && found[0].text == "我想你们" && found[1].text == "我向你们");
    CHECK(found.size() == 2 && found[0].score > found[1].score);

    CHECK(sentences(decoder.decode("woxiangnimen", false)).size() == 1);
    CHECK(sentences(decoder.decode("woxiangni", true)).size() == 1);
}

void offered_sentences_differ_in_at_most_two_characters() {
    const ModelWords flat = {{{"我", -2.0},
                              {"窝", -2.0},
                              {"想", -2.0},
                              {"向", -2.0},
                              {"你", -2.0},
                              {"泥", -2.0},
                              {"们", -2.0},
                              {"门", -2.0}},
                             {}};
    Decoder decoder(kHomophones, flat);
    const auto found = sentences(decoder.decode("woxiangnimen", true));
    CHECK(found.size() == 3);
    for (size_t i = 1; i < found.size(); ++i) {
        CHECK(differing_characters(found.front().text, found[i].text) <= 2);
        CHECK(found[i].text != found.front().text);
        CHECK(found[i].score < found[i - 1].score);
    }
}

void the_nine_key_grid_offers_the_close_homophone_after_the_first_one() {
    const ModelWords model = {
        {{"我", -1.0}, {"想", -2.0}, {"向", -2.2}, {"你", -1.0}, {"泥", -6.0}, {"们", -1.0}, {"门", -6.0}}, {}};
    Decoder decoder(kHomophones, model);
    GridReading reading;
    reading.codes = "969426464636";
    reading.precise = std::string(reading.codes.size(), '\0');
    for (size_t raw = 0; raw <= reading.codes.size(); ++raw) reading.consumed_raw.push_back(raw);
    reading.typed_length = reading.codes.size();
    reading.paths = {{{"wo", "xiang", "ni", "men"}, true}};
    std::vector<std::string> offered;
    for (const auto &row : grid_rows(reading, SessionOptions{}, decoder.dict, &decoder.model)) {
        if (row.kind == GridRowKind::Sentence) offered.push_back(row.candidate.text);
    }
    CHECK((offered == std::vector<std::string>{"我想你们", "我向你们"}));
}

} // namespace

int main() {
    the_model_chooses_the_words();
    the_model_leaves_the_position_of_the_sentence_alone();
    dictionary_weight_only_breaks_ties();
    rare_readings_are_held_back();
    one_row_covers_every_segmentation();
    a_sentence_that_repeats_a_listed_word_gives_no_row();
    the_next_sentence_is_shown_without_a_model_too();
    the_badge_marks_sentence_rows_only();
    a_slow_model_leaves_the_result_as_without_a_model();
    a_slow_machine_gives_the_same_rows_as_an_idle_one();
    work_past_the_limit_still_lets_the_model_choose();
    the_time_guard_is_reported_and_an_idle_search_never_trips_it();
    an_unloaded_model_changes_nothing();
    sentences_still_need_two_complete_syllables();
    long_input_stays_within_bounds();
    a_common_word_outweighs_a_slight_preference_of_the_model();
    a_bigram_model_leans_on_the_dictionary_more_than_a_trigram_model();
    a_small_model_words_a_composed_reading_and_a_trigram_model_also_scores_it();
    a_close_homophone_sentence_follows_the_first_one();
    offered_sentences_differ_in_at_most_two_characters();
    the_nine_key_grid_offers_the_close_homophone_after_the_first_one();
    return report();
}
