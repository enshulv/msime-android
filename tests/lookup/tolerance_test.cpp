#include "language_support.h"

#include "msime/lookup/lattice.h"
#include "msime/resources/language_model.h"

#include <chrono>

#include <algorithm>

using namespace msime;

namespace {

std::chrono::steady_clock::time_point frozen_clock() {
    return std::chrono::steady_clock::time_point(std::chrono::seconds(1));
}

struct Decoder {
    Dictionary dict;
    LanguageModel model;
    DecodeOptions options;

    Decoder(const std::vector<DictionaryEntry> &entries, const ModelWords &words) {
        write_dictionary("tolerance.dict", entries);
        CHECK(dict.load("tolerance.dict"));
        const std::string path = build_model("tolerance", words);
        CHECK(model.load(path));
        std::remove("tolerance.dict");
        std::remove(path.c_str());
        options.correction.transposition = true;
        options.correction.insertion = true;
        options.clock = frozen_clock;
    }

    std::vector<Candidate> decode(const std::string &input, bool with_model = true) {
        DecodeOptions used = options;
        used.model = with_model ? &model : nullptr;
        std::vector<Candidate> out = decode_quanpin(input, dict, used);
        std::stable_sort(out.begin(), out.end(), [](const Candidate &a, const Candidate &b) {
            if (a.whole != b.whole) return a.whole > b.whole;
            return a.score > b.score;
        });
        return out;
    }
};

int position(const std::vector<Candidate> &all, const std::string &text) {
    for (size_t i = 0; i < all.size(); ++i) {
        if (all[i].text == text) return static_cast<int>(i);
    }
    return -1;
}

const Candidate *find(const std::vector<Candidate> &all, const std::string &text) {
    const int at = position(all, text);
    return at < 0 ? nullptr : &all[static_cast<size_t>(at)];
}

bool same(const std::vector<Candidate> &a, const std::vector<Candidate> &b) {
    if (a.size() != b.size()) return false;
    for (size_t i = 0; i < a.size(); ++i) {
        if (a[i].text != b[i].text || a[i].score != b[i].score || a[i].source != b[i].source) return false;
    }
    return true;
}

std::chrono::steady_clock::time_point stalled_clock() {
    static int ticks = 0;
    return std::chrono::steady_clock::time_point(std::chrono::seconds(++ticks));
}

const std::vector<DictionaryEntry> kLegal = {
    {"ni", "你", 900000}, {"hai", "还", 800000}, {"o", "哦", 700000}, {"ni'hai", "你还", 600000}};

const ModelWords kPrefersCorrection = {{{"你", -1.0}, {"还", -1.0}, {"哦", -6.0}, {"你还", -1.0}}, {}};

void a_much_likelier_correction_of_legal_input_leads() {
    Decoder decoder(kLegal, kPrefersCorrection);
    const auto with = decoder.decode("nihaio");
    CHECK(position(with, "你还") == 1);
    const Candidate *row = find(with, "你还");
    CHECK(row && row->marked && row->whole && row->consumed_raw == 6);
    CHECK(row && std::string(row->source) == source::kCorrection && row->key == "ni'hai");
    CHECK(position(with, "你还哦") == 0);
}

void a_dictionary_word_for_the_typed_letters_stays_first() {
    auto words = kLegal;
    words.push_back({"ni'hai'o", "你嗨哦", 5});
    Decoder decoder(words, kPrefersCorrection);
    const auto with = decoder.decode("nihaio");
    CHECK(position(with, "你嗨哦") == 0);
    CHECK(position(with, "你还") == 1);
}

void a_slightly_likelier_correction_is_not_offered() {
    const ModelWords close = {{{"你", -1.0}, {"还", -1.0}, {"哦", -1.0}, {"你还", -4.0}}, {}};
    Decoder decoder(kLegal, close);
    CHECK(position(decoder.decode("nihaio"), "你还") != 0);
    const auto offered = decoder.decode("nihaio");
    const Candidate *row = find(offered, "你还");
    CHECK(!row || std::string(row->source) != source::kCorrection);
}

void legal_input_is_left_alone_unless_a_model_and_a_switch_allow_it() {
    Decoder decoder(kLegal, kPrefersCorrection);
    const auto baseline = decoder.decode("nihaio", false);
    CHECK(position(baseline, "你还哦") == 0);
    CHECK(!find(baseline, "你还") || !find(baseline, "你还")->whole);

    decoder.options.correction = {};
    CHECK(same(decoder.decode("nihaio"), baseline));
    decoder.options.correction.neighbor = true;
    CHECK(same(decoder.decode("nihaio"), baseline));
    decoder.options.correction.insertion = true;
    decoder.options.sentence_enabled = false;
    CHECK(same(decoder.decode("nihaio"), decoder.decode("nihaio", false)));
    decoder.options.sentence_enabled = true;
    decoder.options.clock = stalled_clock;
    CHECK(same(decoder.decode("nihaio"), baseline));
}

void an_apostrophe_keeps_the_input_as_typed() {
    Decoder decoder(kLegal, kPrefersCorrection);
    CHECK(same(decoder.decode("ni'haio"), decoder.decode("ni'haio", false)));
}

const std::vector<DictionaryEntry> kLong = {
    {"zhong", "中", 900000}, {"shang", "上", 800000}, {"tian", "天", 700000}, {"ming", "明", 600000}};

const ModelWords kLongModel = {{{"中", -1.0}, {"上", -1.0}, {"天", -1.0}, {"明", -1.0}}, {}};

void a_long_sentence_with_too_many_typos_is_read_by_the_model() {
    Decoder decoder(kLong, kLongModel);
    const std::string input = "zhognsahngtainmignsahng";
    const auto with = decoder.decode(input);
    const Candidate *row = find(with, "中上天明上");
    CHECK(row && row->whole && row->marked && row->consumed_raw == static_cast<int>(input.size()));
    CHECK(!find(decoder.decode(input, false), "中上天明上"));
    CHECK(!find(decoder.decode("zhognsahngtainmign"), "中上天明"));

    decoder.options.correction = {};
    CHECK(!find(decoder.decode(input), "中上天明上"));
}

void a_long_sentence_may_abbreviate_syllables() {
    Decoder decoder(kLong, kLongModel);
    const std::string input = "zhongshangtmshang";
    const Candidate *row = nullptr;
    const auto with = decoder.decode(input);
    row = find(with, "中上天明上");
    CHECK(row && row->whole && row->consumed_raw == static_cast<int>(input.size()));
    CHECK(row && row->key == "zhong'shang'tian'ming'shang");
    CHECK(find(decoder.decode(input, false), "中上天明上"));
}

} // namespace

const std::vector<DictionaryEntry> kShortReading = {{"ji", "记", 900000},        {"de", "得", 800000},
                                                    {"dai", "带", 700000},       {"ji'de", "记得", 600000},
                                                    {"jie'dai", "接待", 500000}, {"ni'hao", "你好", 500000}};

const ModelWords kPrefersTheDroppedLetter = {{{"记", -6.0}, {"得", -6.0}, {"带", -6.0}, {"记得", -6.0}, {"接待", -1.0}},
                                             {}};

void a_word_needing_a_dropped_letter_waits_behind_the_complete_reading() {
    Decoder decoder(kShortReading, kPrefersTheDroppedLetter);
    const auto with = decoder.decode("jidedai");
    CHECK(position(with, "记得带") == 0);
    CHECK(position(with, "接待") == 1);
}

void letters_kept_as_typed_are_never_dropped() {
    Decoder decoder(kShortReading, {});
    CHECK(position(decoder.decode("nihaoo", false), "你好") >= 0);
    decoder.options.compose = false;
    CHECK(position(decoder.decode("nihaoo", false), "你好") < 0 ||
          !find(decoder.decode("nihaoo", false), "你好")->respaced);
}

int main() {
    a_word_needing_a_dropped_letter_waits_behind_the_complete_reading();
    letters_kept_as_typed_are_never_dropped();
    a_much_likelier_correction_of_legal_input_leads();
    a_dictionary_word_for_the_typed_letters_stays_first();
    a_slightly_likelier_correction_is_not_offered();
    legal_input_is_left_alone_unless_a_model_and_a_switch_allow_it();
    an_apostrophe_keeps_the_input_as_typed();
    a_long_sentence_with_too_many_typos_is_read_by_the_model();
    a_long_sentence_may_abbreviate_syllables();
    return report();
}
