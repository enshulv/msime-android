#include "msd_writer.h"
#include "support.h"

#include "arrangement/arrangement.h"
#include "arrangement/helpcode.h"
#include "arrangement/mixed.h"
#include "learning/mix_memory.h"
#include "learning/selection.h"
#include "lookup/completion.h"
#include "msime/output.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "pipeline/learning_ops.h"
#include "schemes/scheme.h"

#include <algorithm>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

using namespace msime;

namespace {

constexpr const char *kSources[] = {"quanpin",
                                    "wubi",
                                    "jianpin",
                                    "fuzzy",
                                    "sentence",
                                    "prefix",
                                    "user",
                                    "english",
                                    "english_phrase",
                                    "english_correction",
                                    "completion",
                                    "raw",
                                    "ninekey",
                                    "gridfiltered",
                                    "symbol",
                                    "emoji",
                                    "kaomoji",
                                    "datetime",
                                    "datemenu",
                                    "phrase",
                                    "vmode",
                                    "japanese",
                                    "radical",
                                    "superjianpin",
                                    "conversion",
                                    "correction",
                                    "latin",
                                    "cloud",
                                    "ai",
                                    "sense",
                                    "panel",
                                    "translated",
                                    ""};

Candidate from(const std::string &source, const std::string &text, const std::string &key = "ce'shi") {
    Candidate candidate;
    candidate.text = text;
    candidate.key = key;
    candidate.source = source;
    return candidate;
}

char yes(bool value) {
    return value ? '1' : '0';
}

std::string learning_cells(const std::string &source) {
    std::string cells;
    cells += yes(learning::is_builtin_source(source));
    {
        UserDictionary user;
        const std::vector<Candidate> list{from(source, "测试")};
        const learning::Shown shown{list, "ceshi"};
        cells += std::to_string(learning::actions_on(user, shown, 0));
        learning::keep_as_user_word(*msime::LearningPermit::when(true), user, shown, 0);
        cells += yes(user.find(dictionary_kind_of(list[0]), "ce'shi", "测试") != nullptr);
    }
    {
        UserDictionary user;
        const std::vector<Candidate> list{from(source, "侧室"), from(source, "测试")};
        const learning::Shown shown{list, "ceshi"};
        learning::record_selection(*msime::LearningPermit::when(true), user, shown, 1, {FrequencyMode::Promote, 1, 1},
                                   100);
        const UserWord *chosen = user.find(dictionary_kind_of(list[1]), "ce'shi", "测试");
        const UserWord *other = user.find(dictionary_kind_of(list[0]), "ce'shi", "侧室");
        cells += ' ' + (chosen ? std::to_string(chosen->weight) : std::string("-"));
        cells += '/' + (other ? std::to_string(other->weight) : std::string("-")) + ' ';
    }
    {
        UserDictionary user;
        std::vector<Candidate> list{from(source, "侧室"), from(source, "测试")};
        list[1].consumed_raw = 5;
        learning::Shown shown{list, "ceshi"};
        shown.grid_slot = "23744";
        learning::record_selection(*msime::LearningPermit::when(true), user, shown, 1, {FrequencyMode::Promote, 1, 1},
                                   100);
        cells += yes(user.recent({dictionary_kind_of(list[1]), "23744"}) != nullptr);
    }
    return cells;
}

std::string output_cells(const std::string &source, const ShownText &shown) {
    std::string cells;
    OutputRules rules;
    rules.converter = &shown.converter;
    rules.traditional = true;
    cells += yes(display_text(from(source, "头发"), rules) == "頭髮");
    rules = OutputRules{};
    rules.spacing = true;
    rules.spacing_within_word = true;
    cells += yes(display_text(from(source, "卡拉OK"), rules) == "卡拉 OK");
    rules = OutputRules{};
    rules.full_width = true;
    cells += yes(display_text(from(source, "a"), rules) == "ａ");
    SessionOptions options;
    options.traditional = true;
    cells += std::to_string(
        shown.listing({from(source, "发")}, options, [](const Candidate &) { return std::string(); }).size());
    return cells;
}

std::string mixing_cells(const std::string &source, const HelpcodeTable &codes) {
    std::string cells;
    {
        std::vector<Candidate> list{from(source, "测试")};
        arrangement::annotate_helpcode(list, codes, false);
        cells += yes(!list[0].annotation.empty());
    }
    const learning::MixLearning mix{{FrequencyMode::Pin, 1}, 1, true};
    {
        UserDictionary user;
        const std::vector<Candidate> list{from("phrase", "短语"), from(source, "词甲")};
        learning::learn_positions(*msime::LearningPermit::when(true), user, {list, "ab"}, 1, mix);
        cells += std::to_string(learning::phrase_step_of(user, "ab"));
    }
    {
        UserDictionary user;
        const std::vector<Candidate> list{from("english", "en"), from(source, "词甲")};
        learning::learn_positions(*msime::LearningPermit::when(true), user, {list, "ab"}, 1, mix);
        cells += yes(learning::english_position_of(user, "ab").has_value());
    }
    {
        UserDictionary user;
        std::vector<Candidate> list{from(source, "测试")};
        user.commit({learning::EntryRecord{
            {dictionary_kind_of(list[0]), "ce'shi", "测试"}, 1000, 0, learning::Origin::Added, 0}});
        arrangement::apply_learned(list, &user);
        cells += yes(list[0].source == std::string("user"));
    }
    {
        arrangement::MixedSources sources;
        sources.ordinary.push_back(from(source, "字"));
        sources.latin.push_back(from("latin", "字"));
        arrangement::MixedContext context;
        context.input = "zi";
        const auto mixed = arrangement::arrange(std::move(sources), context);
        cells += yes(std::any_of(mixed.begin(), mixed.end(),
                                 [&](const Candidate &c) { return c.source == std::string(source); }));
    }
    return cells;
}

std::string pipeline_cells(const std::string &source, const Dictionary &dictionary) {
    std::string cells;
    {
        UserDictionary user;
        pipeline::Learner learner{&user, {}};
        std::vector<Candidate> list{from(source, "测", "ce")};
        list[0].consumed_raw = 2;
        list[0].weight = 5;
        learner.learn(SessionOptions{}, Resources{}, {list, "cece"}, 0, false);
        cells += yes(learner.pieces.parts.size() == 1 && !learner.pieces.spoiled);
    }
    for (const InputScheme scheme : {InputScheme::Quanpin, InputScheme::NineKey}) {
        UserDictionary user;
        pipeline::Learner learner{&user, {}};
        const std::vector<Candidate> list{from(source, "测试")};
        SessionOptions options;
        options.scheme = scheme;
        learner.learn(options, Resources{}, {list, "ceshi"}, 0, false);
        cells += yes(user.personal_count("测试") > 0);
    }
    Candidate first = from(source, "中华人民共和", "zhong'hua'ren'min'gong'he");
    first.whole = true;
    cells += yes(complete_long_word(first, dictionary, 4, nullptr).has_value());
    cells += yes(reads_as_typed(first));
    return cells;
}

const char *const kExpected = "quanpin: 171 1000000/- 0 1112 11111 11110\n"
                              "wubi: 171 1000000/- 0 1112 01111 00000\n"
                              "jianpin: 171 1000000/- 0 1112 11110 11100\n"
                              "fuzzy: 171 1000000/- 1 1112 11111 11110\n"
                              "sentence: 101 1000000000/- 0 1111 11100 00111\n"
                              "prefix: 171 1000000/- 0 1112 11111 11100\n"
                              "user: 171 1000000/- 1 1112 11111 11111\n"
                              "english: 170 -/- 0 0011 00001 00000\n"
                              "english_phrase: 100 -/- 0 0011 00001 00000\n"
                              "english_correction: 100 -/- 0 0011 01111 00000\n"
                              "completion: 141 1000100/- 1 1112 11111 01100\n"
                              "raw: 100 -/- 0 0011 00111 00000\n"
                              "ninekey: 171 1000000/- 1 1112 01111 11111\n"
                              "gridfiltered: 100 -/- 0 1112 01111 00001\n"
                              "symbol: 100 -/- 0 0011 00011 00000\n"
                              "emoji: 100 -/- 0 0011 00011 00000\n"
                              "kaomoji: 100 -/- 0 0001 00011 00000\n"
                              "datetime: 100 -/- 0 1011 00111 00000\n"
                              "datemenu: 100 -/- 0 1111 00111 00000\n"
                              "phrase: 100 -/- 0 0001 00111 00000\n"
                              "vmode: 100 -/- 0 1011 01111 00000\n"
                              "japanese: 171 1000100/- 0 0011 01111 00000\n"
                              "radical: 100 -/- 0 0011 01111 00000\n"
                              "superjianpin: 171 1000000/- 0 1112 01111 00000\n"
                              "conversion: 100 -/- 0 1111 01111 00000\n"
                              "correction: 171 1000000/- 0 1112 01111 01100\n"
                              "latin: 100 -/- 0 1112 00111 00000\n"
                              "cloud: 000 1000000/- 0 1111 01111 00000\n"
                              "ai: 000 1000000/- 0 1111 01111 00000\n"
                              "sense: 000 -/- 0 1111 01111 00000\n"
                              "panel: 000 -/- 0 1111 01111 00000\n"
                              "translated: 000 -/- 0 1111 01111 00000\n"
                              ": 000 -/- 0 1111 01111 00000\n";

std::string column_cells() {
    std::string out;
    for (size_t i = 0; i < kSourceCount; ++i) {
        const SourceTraits &row = kSourceTraits[i];
        out += std::string(row.name) + ": ";
        out += yes(row.glyphs == Glyphs::Checked);
        out += yes(row.mixing == Mixing::Word);
        out += ' ';
        out += yes(row.recent == Recent::Recorded);
        out += yes(row.label == Label::Shortened);
        out += yes(row.menu == Menu::Generated);
        out += yes(row.translation == Translation::Untranslated);
        out += yes(row.rerank_pool == RerankPool::Pooled);
        out += yes(row.maker == Maker::App);
        out += '\n';
    }
    return out;
}

const char *const kExpectedColumns = "quanpin: 11 000010\n"
                                     "wubi: 11 000000\n"
                                     "jianpin: 11 000010\n"
                                     "fuzzy: 11 000010\n"
                                     "sentence: 11 000010\n"
                                     "prefix: 11 000010\n"
                                     "user: 11 000010\n"
                                     "english: 10 000000\n"
                                     "english_phrase: 10 000000\n"
                                     "english_correction: 11 000000\n"
                                     "completion: 11 000000\n"
                                     "raw: 10 000000\n"
                                     "ninekey: 11 000010\n"
                                     "gridfiltered: 11 000000\n"
                                     "symbol: 10 101100\n"
                                     "emoji: 10 101100\n"
                                     "kaomoji: 10 101100\n"
                                     "datetime: 10 001100\n"
                                     "datemenu: 10 000000\n"
                                     "phrase: 00 010000\n"
                                     "vmode: 11 001000\n"
                                     "japanese: 11 000000\n"
                                     "radical: 11 000000\n"
                                     "superjianpin: 11 000000\n"
                                     "conversion: 11 000000\n"
                                     "correction: 11 000000\n"
                                     "latin: 10 000000\n"
                                     "cloud: 11 000000\n"
                                     "ai: 11 000000\n"
                                     "sense: 11 000001\n"
                                     "panel: 11 000001\n"
                                     ": 11 000000\n";

static_assert(std::size(kSources) == kSourceCount + 1, "write the expected row for every source");

} // namespace

std::string blend_cells() {
    std::string out;
    for (const Blend blend : kBlends) {
        if (blend != Blend::None) out += std::string(traits_of(source_of(blend)).name) + ' ';
    }
    return out;
}

int main(int argc, char **argv) {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    const std::string dict_dir = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    const ShownText shown{Converter::load(dict_dir + "/../opencc"), Region::Taiwan};
    CHECK(msd_writer::write("source_traits.msd", {{"zhong'hua'ren'min'gong'he'guo", "中华人民共和国", 100, ""}}));
    Dictionary dictionary;
    CHECK(dictionary.load("source_traits.msd"));
    std::ofstream("source_traits_codes.txt", std::ios::binary) << "测=ab\n试=cd\n";
    HelpcodeTable codes;
    CHECK(codes.load("source_traits_codes.txt"));

    std::string actual;
    for (const std::string source : kSources) {
        actual += source + ": " + learning_cells(source) + " " + output_cells(source, shown) + " " +
                  mixing_cells(source, codes) + " " + pipeline_cells(source, dictionary) + "\n";
    }
    CHECK(blend_cells() == "raw phrase latin datetime datemenu english emoji kaomoji symbol ");
    CHECK(column_cells() == kExpectedColumns);
    if (column_cells() != kExpectedColumns) std::printf("%s", column_cells().c_str());
    CHECK(actual == kExpected);
    if (actual != kExpected) std::printf("%s", actual.c_str());
    return g_failures == 0 ? 0 : 1;
}
