#include "capi/handle.h"
#include "composition/composition.h"
#include "helpcode_support.h"

#include "msime/capi/english.h"
#include "msime/capi/helpcode.h"
#include "msime/capi/zhuyin.h"
#include "msime/neural/neural.h"
#include "msime/output.h"
#include "pipeline/english.h"
#include "pipeline/finish_composition.h"
#include "pipeline/helpcode_candidates.h"
#include "pipeline/learning_ops.h"
#include "query/japanese_input.h"
#include "schemes/traits_under_test.h"
#include <functional>
#include <iostream>

using namespace msime;

namespace {

constexpr InputScheme kSchemes[] = {InputScheme::Quanpin, InputScheme::Shuangpin, InputScheme::NineKey,
                                    InputScheme::Wubi, InputScheme::Zhuyin};

struct Row {
    const char *name;
    std::string traits;
    bool japanese_guide;
    bool spaces_words;
    bool learns_entered_letters;
    bool counts_pick;
    bool counts_temporary_word;
    bool counts_sentence;
    bool counts_joined_pieces;
    const char *finished;
    bool shuangpin_table;
    const char *annotation;
    bool pages_into_helpcodes;
    int bare_u_position;
    bool takes_semicolon;
    bool zhuyin_active;
    bool reranks_words;
    bool english_digit;
};

const Row kRows[] = {
    {"quanpin", "110111101", true, true, true, true, false, false, true, "A", false, "(AA)", false, 0, false, false,
     true, false},
    {"shuangpin", "110111011", true, true, true, true, false, false, true, "A", true, "(bB)", true, 24, true, false,
     true, false},
    {"ninekey", "001011000", true, true, false, true, true, true, true, "ni", false, "", false, -1, false, false, true,
     true},
    {"wubi", "000010000", false, true, false, false, false, false, false, "A", false, "", false, 0, false, false, false,
     false},
    {"zhuyin", "000100000", false, false, false, false, false, false, false, "N'I", false, "", false, -1, false, true,
     false, false},
};

static_assert(std::size(kSchemes) == kInputSchemeCount, "a new scheme needs its own expectations here");
static_assert(std::size(kRows) == kInputSchemeCount, "a new scheme needs its own expectations here");

std::string bits(const SchemeTraits &traits) {
    std::string out;
    for (const bool on : published(traits)) out.push_back(on ? '1' : '0');
    return out;
}

SessionOptions options_for(InputScheme scheme) {
    SessionOptions options;
    options.scheme = scheme;
    return options;
}

const LocalDateTime kNow{2026, 1, 2, 3, 4, 5, 5};

bool japanese_guide(InputScheme scheme) {
    const std::string keys = "Rka";
    const std::vector<FixedSpan> fixed;
    const CompositionView view{keys, keys, kCaretAtEnd, fixed};
    SessionOptions options = options_for(scheme);
    options.r_mode = true;
    return japanese_prefix(options, view).has_value();
}

bool spaces_words(InputScheme scheme) {
    OutputRules rules;
    rules.scheme = scheme;
    rules.spacing = true;
    rules.spacing_within_word = true;
    Candidate word;
    word.text = "用PC";
    word.key = "yong";
    word.source = Source::Quanpin;
    word.consumed_raw = 4;
    return display_text(word, rules) != word.text;
}

bool learns_entered_letters(InputScheme scheme) {
    UserDictionary user;
    pipeline::learn_entered(&user, options_for(scheme), nullptr, CompositionReading{}, "zzyzx", "zzyzx", 1000);
    return user.find(DictionaryKind::English, "zzyzx", "zzyzx") != nullptr;
}

Candidate picked(const std::string &text, const std::string &key, Source from, int consumed, bool whole) {
    Candidate candidate;
    candidate.text = text;
    candidate.key = key;
    candidate.source = from;
    candidate.consumed_raw = consumed;
    candidate.whole = whole;
    candidate.weight = 100;
    return candidate;
}

void pick(pipeline::Learner &learner, InputScheme scheme, const Resources &resources, const Candidate &candidate,
          const std::string &input) {
    const std::vector<Candidate> shown{candidate};
    learner.learn(options_for(scheme), resources, learning::Shown{shown, input, 1000}, 0, false);
}

bool counts_pick(InputScheme scheme, const Resources &resources) {
    UserDictionary user;
    pipeline::Learner learner{&user, {}};
    pick(learner, scheme, resources, picked("你好", "ni'hao", Source::Quanpin, 5, true), "nihao");
    return user.personal_count("你好") > 0;
}

bool counts_temporary_word(InputScheme scheme, const Resources &resources) {
    UserDictionary user;
    user.commit({learning::EntryRecord{
        {DictionaryKind::Pinyin, "ni'hao'a", "你好啊"}, 1000, 0, learning::Origin::Temporary, 1000}});
    pipeline::Learner learner{&user, {}};
    pick(learner, scheme, resources, picked("你好啊", "ni'hao'a", Source::User, 6, true), "nihaoa");
    return user.personal_count("你好啊") > 0;
}

bool counts_sentence(InputScheme scheme, const Resources &resources) {
    UserDictionary user;
    pipeline::Learner learner{&user, {}};
    pick(learner, scheme, resources, picked("我想你", "wo'xiang'ni", Source::Sentence, 9, true), "woxiangni");
    return user.personal_count("我想你") > 0;
}

bool counts_joined_pieces(InputScheme scheme, const Resources &resources) {
    UserDictionary user;
    pipeline::Learner learner{&user, {}};
    pick(learner, scheme, resources, picked("你", "ni", Source::Quanpin, 2, false), "nihao");
    pick(learner, scheme, resources, picked("好", "hao", Source::Quanpin, 3, true), "hao");
    return user.personal_count("你好") > 0;
}

Candidate scripted_row() {
    Candidate row;
    row.text = "x";
    row.key = "x";
    row.source = Source::Raw;
    return row;
}

struct ScriptedTyping {
    SessionOptions chosen;
    Composition typed;
    ShownText shown;
    std::vector<Candidate> offered{scripted_row()};
    bool pending = true;

    template <class T> T &state() { return shown; }
    const SessionOptions &options() const { return chosen; }
    const Composition &composition() const { return typed; }
    const std::vector<Candidate> &candidates() const { return offered; }
    bool composing() const { return pending; }
    uint64_t composition_version() const { return 1; }
    std::string select(size_t) {
        pending = false;
        return "A";
    }
    std::string space() { return select(0); }
    std::string commit_raw() {
        pending = false;
        return "N'I";
    }
    void clear_composition() { pending = false; }
    bool edit(const std::function<bool(Composition &)> &change) { return change(typed); }
};

std::string finished(InputScheme scheme) {
    ScriptedTyping typing;
    typing.chosen = options_for(scheme);
    typing.shown.relist(typing.offered, typing.chosen, nullptr);
    return pipeline::finish_composition(typing);
}

struct Tables {
    HelpcodeTable quanpin;
    HelpcodeTable shuangpin;
};

Query query_for(const CompositionView &view, const SessionOptions &options, const Resources &resources) {
    return {view, options, traits_under_test(options.scheme), resources, kNow};
}

bool shuangpin_table(InputScheme scheme, const Resources &resources) {
    const std::string keys;
    const std::vector<FixedSpan> fixed;
    const SessionOptions options = options_for(scheme);
    const CompositionView view{keys, keys, kCaretAtEnd, fixed};
    return helpcode_table(query_for(view, options, resources)) == resources.helpcode.shuangpin;
}

std::string annotation(InputScheme scheme, const Resources &resources) {
    const std::string keys = "ni";
    const std::vector<FixedSpan> fixed;
    SessionOptions options = options_for(scheme);
    options.quanpin_helpcode = true;
    options.show_quanpin_helpcode = true;
    options.shuangpin_helpcode = true;
    const CompositionView view{keys, keys, kCaretAtEnd, fixed};
    Candidate annotated = picked("你", "ni", Source::Quanpin, 2, true);
    annotated.weight = 0;
    std::vector<Candidate> words{annotated};
    pipeline::show_helpcodes(query_for(view, options, resources), words);
    return words.front().annotation;
}

bool pages_into_helpcodes(InputScheme scheme, const Resources &resources) {
    const std::string keys = "nir";
    const std::vector<FixedSpan> fixed;
    SessionOptions options = options_for(scheme);
    options.shuangpin_helpcode = true;
    CompositionView view{keys, keys, kCaretAtEnd, fixed};
    view.paged = 1;
    static const SchemeSet schemes;
    return pipeline::split_helpcode(query_for(view, options, resources), schemes.of(scheme)).active();
}

int bare_u_position(MsimeSession *s, InputScheme scheme) {
    msime_set_mode(s, 0);
    msime_set_scheme(s, static_cast<int>(scheme));
    msime_set_option_by_key(s, "input.wubi_mixed_pinyin", 0);
    msime_clear(s);
    msime_input_letter(s, 'u');
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_text(s, i)) == "u" && std::string(msime_candidate_source(s, i)) == "raw")
            return i;
    }
    return -1;
}

bool takes_semicolon(MsimeSession *s, InputScheme scheme) {
    msime_set_mode(s, 0);
    msime_set_scheme(s, static_cast<int>(scheme));
    msime_set_shuangpin(s, static_cast<int>(ShuangpinScheme::Microsoft));
    const bool takes = msime_shuangpin_takes_semicolon(s) == 1;
    msime_set_shuangpin(s, static_cast<int>(ShuangpinScheme::Xiaohe));
    return takes;
}

bool zhuyin_active(MsimeSession *s, InputScheme scheme) {
    msime_set_mode(s, 0);
    msime_set_scheme(s, static_cast<int>(scheme));
    return msime_zhuyin_active(s) == 1;
}

bool reranks_words(MsimeSession *s, InputScheme scheme) {
    msime_set_mode(s, 0);
    if (scheme == InputScheme::Wubi || scheme == InputScheme::Zhuyin)
        s->session.use_scheme(scheme, make_quanpin_scheme());
    msime_set_scheme(s, static_cast<int>(scheme));
    msime_clear(s);
    if (scheme == InputScheme::NineKey)
        type_digits(s, "744");
    else
        type_letters(s, scheme == InputScheme::Shuangpin ? "ui" : "shi");
    MsimeNeuralJob *job = msime_neural_prepare(s, 0, 1);
    msime_neural_job_free(job);
    return job != nullptr;
}

bool english_digit(MsimeSession *s, InputScheme scheme) {
    msime_set_mode(s, 1);
    msime_set_scheme(s, static_cast<int>(scheme));
    msime_clear(s);
    const bool accepted = msime_input_digit(s, '2') == 1;
    msime_set_mode(s, 0);
    return accepted;
}

template <class T> void expect(const char *scheme, const char *column, const T &actual, const T &expected) {
    if (actual == expected) return;
    std::cout << "FAIL " << scheme << " " << column << ": got " << actual << " expected " << expected << "\n";
    ++g_failures;
}

void check_rows(MsimeSession *s, const Resources &resources) {
    for (size_t i = 0; i < std::size(kSchemes); ++i) {
        const InputScheme scheme = kSchemes[i];
        const Row &row = kRows[i];
        const char *name = row.name;
        expect(name, "traits", bits(traits_under_test(scheme)), row.traits);
        expect(name, "japanese_guide", japanese_guide(scheme), row.japanese_guide);
        expect(name, "spaces_words", spaces_words(scheme), row.spaces_words);
        expect(name, "learns_entered_letters", learns_entered_letters(scheme), row.learns_entered_letters);
        expect(name, "counts_pick", counts_pick(scheme, resources), row.counts_pick);
        expect(name, "counts_temporary_word", counts_temporary_word(scheme, resources), row.counts_temporary_word);
        expect(name, "counts_sentence", counts_sentence(scheme, resources), row.counts_sentence);
        expect(name, "counts_joined_pieces", counts_joined_pieces(scheme, resources), row.counts_joined_pieces);
        expect(name, "finished", finished(scheme), std::string(row.finished));
        expect(name, "shuangpin_table", shuangpin_table(scheme, resources), row.shuangpin_table);
        expect(name, "annotation", annotation(scheme, resources), std::string(row.annotation));
        expect(name, "pages_into_helpcodes", pages_into_helpcodes(scheme, resources), row.pages_into_helpcodes);
        expect(name, "bare_u_position", bare_u_position(s, scheme), row.bare_u_position);
        expect(name, "takes_semicolon", takes_semicolon(s, scheme), row.takes_semicolon);
        expect(name, "zhuyin_active", zhuyin_active(s, scheme), row.zhuyin_active);
        expect(name, "english_digit", english_digit(s, scheme), row.english_digit);
    }
    for (size_t i = 0; i < std::size(kSchemes); ++i) {
        expect(kRows[i].name, "reranks_words", reranks_words(s, kSchemes[i]), kRows[i].reranks_words);
    }
}

void check_unknown_value() {
    const auto unknown = static_cast<InputScheme>(9);
    const SchemeSet schemes;
    const std::string keys;
    const std::vector<FixedSpan> fixed;
    const CompositionView view{keys, keys, kCaretAtEnd, fixed};
    CHECK(schemes.of(InputScheme::NineKey).digit(view, '2') == KeyAction::Accept);
    CHECK(schemes.of(unknown).digit(view, '2') == KeyAction::Reject);
    CHECK(schemes.of(unknown).letter(view, SessionOptions{}, 'a') ==
          schemes.of(InputScheme::NineKey).letter(view, SessionOptions{}, 'a'));
    CHECK(bits(traits_under_test(unknown)) == bits(traits_under_test(InputScheme::NineKey)));
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "capability_contrast");
    Tables tables;
    CHECK(tables.quanpin.load(write_table("contrast_quanpin", "你=aa\n")));
    CHECK(tables.shuangpin.load(write_table("contrast_shuangpin", "你=bb\n")));
    Dictionary pinyin;
    CHECK(pinyin.load(fixture.dict_dir + "/pinyin.msd"));
    Resources resources;
    resources.dictionary = &pinyin;
    resources.helpcode = {&tables.quanpin, &tables.shuangpin};
    check_rows(fixture.s, resources);
    check_unknown_value();
    return report();
}
