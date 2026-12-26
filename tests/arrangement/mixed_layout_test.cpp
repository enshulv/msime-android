#include "arrangement/mixed.h"
#include "support.h"

#include <string>
#include <vector>

using namespace msime;
using arrangement::arrange;
using arrangement::MixedContext;
using arrangement::MixedSources;

namespace {

std::vector<Candidate> list(const std::string &spaced, const char *from) {
    std::vector<Candidate> out;
    std::string word;
    for (char ch : spaced + " ") {
        if (ch != ' ') {
            word += ch;
        } else if (!word.empty()) {
            Candidate candidate;
            candidate.text = word;
            candidate.key = word;
            candidate.source = from;
            out.push_back(candidate);
            word.clear();
        }
    }
    return out;
}

std::vector<Candidate> ordinary(const std::string &spaced) {
    return list(spaced, source::kQuanpin);
}

std::string shown(const std::vector<Candidate> &candidates) {
    std::string out;
    for (const auto &candidate : candidates) {
        if (!out.empty()) out += ' ';
        out += candidate.text;
    }
    return out;
}

void expect_at(int line, const std::vector<Candidate> &actual, const std::string &expected) {
    if (shown(actual) == expected) return;
    std::printf("FAIL line %d\n  want %s\n  got  %s\n", line, expected.c_str(), shown(actual).c_str());
    ++g_failures;
}

#define EXPECT(sources, context, expected) expect_at(__LINE__, arrange(sources, context), expected)

MixedContext typed(const std::string &input, bool readable = true, bool complete = false) {
    MixedContext context;
    context.input = input;
    context.readable = readable;
    context.complete_pinyin = complete;
    return context;
}

MixedSources full(const std::string &english) {
    MixedSources in;
    in.ordinary = ordinary("C1 C2 C3 C4 C5 C6 C7 C8");
    in.latin = list("L1 L2", "latin");
    in.english = list(english, source::kEnglish);
    in.emoji = list("J1 J2", source::kEmoji);
    in.kaomoji = list("K1", source::kKaomoji);
    in.symbols = list("S1 S2", source::kSymbol);
    in.cloud = list("云", "cloud");
    in.page_end = list("AI", "ai");
    return in;
}

void all_sources() {
    EXPECT(full("e0 E2"), typed("e0"), "C1 云 e0 AI L1 J1 C2 L2 S1 C3 C4 C5 C6 C7 C8 E2 J2 K1 S2");

    MixedSources second = full("e0 E2");
    second.second = std::move(second.page_end);
    second.page_end.clear();
    EXPECT(second, typed("e0"), "C1 云 AI e0 L1 J1 L2 S1 C2 C3 C4 C5 C6 C7 C8 E2 J2 K1 S2");

    EXPECT(full("E1 E2"), typed("e"), "C1 云 AI L1 E1 J1 C2 L2 S1 C3 C4 C5 C6 C7 C8 E2 J2 K1 S2");

    MixedSources phrased = full("e0 E2");
    phrased.phrases = list("Q1 Q2", source::kQuickPhrase);
    EXPECT(phrased, typed("e0"), "Q1 Q2 C1 云 e0 J1 AI L1 L2 S1 C2 C3 C4 C5 C6 C7 C8 E2 J2 K1 S2");
}

std::string front_page(MixedSources in, const MixedContext &context) {
    auto out = arrange(std::move(in), context);
    out.resize(6);
    return shown(out);
}

void one_source_removed() {
    struct Row {
        std::vector<Candidate> MixedSources::*removed;
        const char *exact;
        const char *completion;
    };
    const Row rows[] = {
        {&MixedSources::cloud, "C1 e0 C2 AI L1 J1", "C1 C2 AI L1 E1 J1"},
        {&MixedSources::english, "C1 云 C2 AI L1 J1", "C1 云 C2 AI L1 J1"},
        {&MixedSources::page_end, "C1 云 e0 C2 L1 J1", "C1 云 C2 L1 E1 J1"},
        {&MixedSources::latin, "C1 云 e0 AI S1 J1", "C1 云 AI S1 E1 J1"},
        {&MixedSources::emoji, "C1 云 e0 C2 AI L1", "C1 云 C2 AI L1 E1"},
    };
    for (const Row &row : rows) {
        MixedSources exact = full("e0 E2");
        (exact.*row.removed).clear();
        CHECK(front_page(exact, typed("e0")) == row.exact);
        MixedSources completion = full("E1 E2");
        (completion.*row.removed).clear();
        CHECK(front_page(completion, typed("e")) == row.completion);
    }
}

MixedSources shijian() {
    MixedSources in;
    in.ordinary = ordinary("时间 事件 实践 是件 世间 十件 尸检");
    in.dates = list("14:05 14:05:09 1405", source::kDateTime);
    in.emoji = list("⌚", source::kEmoji);
    return in;
}

void keyword_examples() {
    MixedSources in = shijian();
    in.phrases = list("营业", source::kQuickPhrase);
    in.date_menu = list("🕒时间", source::kDateTime).front();
    in.cloud = list("云", "cloud");
    in.page_end = list("AI", "ai");
    EXPECT(in, typed("shijian", true, true),
           "营业 时间 14:05 🕒时间 云 ⌚ 事件 实践 是件 世间 十件 尸检 14:05:09 1405 AI");

    MixedSources fixed = shijian();
    fixed.ordinary[2].fixed_position = 2;
    EXPECT(fixed, typed("shijian", true, true), "时间 14:05 实践 事件 是件 ⌚ 世间 十件 尸检 14:05:09 1405");

    MixedSources alpha;
    alpha.ordinary = ordinary("阿尔法 C2 C3 C4 C5 C6 C7");
    alpha.english = list("alpha alphabetical alphabetically", source::kEnglish);
    alpha.emoji = list("🦁", source::kEmoji);
    alpha.symbols = list("α", source::kSymbol);
    alpha.cloud = list("云", "cloud");
    EXPECT(alpha, typed("alpha"), "阿尔法 云 alpha C2 α 🦁 C3 C4 C5 C6 C7 alphabetical alphabetically");

    MixedSources xiaolian;
    xiaolian.ordinary = ordinary("笑脸 小脸 C3 C4 C5 C6 C7");
    xiaolian.emoji = list("😀", source::kEmoji);
    xiaolian.kaomoji = list("K1 K2", source::kKaomoji);
    xiaolian.page_end = list("AI", "ai");
    EXPECT(xiaolian, typed("xiaolian", true, true), "笑脸 小脸 C3 C4 AI 😀 C5 C6 C7 K1 K2");

    MixedSources riqi;
    riqi.ordinary = ordinary("日期 日企 日起 日气");
    riqi.dates = list("长日期 短日期 斜日期", source::kDateTime);
    riqi.date_menu = list("📅日期", source::kDateTime).front();
    riqi.page_end = list("AI", "ai");
    EXPECT(riqi, typed("riqi", true, true), "日期 长日期 📅日期 日企 日起 日气 短日期 斜日期 AI");
}

void literal_line_and_english_count() {
    MixedSources upper;
    upper.ordinary = ordinary("你好 你号 拟好 泥蒿 C5 C6");
    upper.english = list("E1", source::kEnglish);
    upper.emoji = list("👋", source::kEmoji);
    upper.page_end = list("AI", "ai");
    upper.literal = list("NiHao", source::kRaw).front();
    EXPECT(upper, typed("nihao", true, true), "NiHao 你好 你号 AI E1 👋 拟好 泥蒿 C5 C6");

    MixedSources hai;
    hai.ordinary = ordinary("还 海 孩 害 嗨 亥 咳");
    hai.english = list("hair hairy haiti", source::kEnglish);
    hai.latin = list("L1 L2", "latin");
    hai.page_end = list("AI", "ai");
    MixedContext context = typed("hai", true, true);
    context.english_first_page_count = 3;
    EXPECT(hai, context, "还 AI L1 hair hairy haiti 海 L2 孩 害 嗨 亥 咳");
}

void short_lists_and_small_pages() {
    MixedSources latin;
    latin.ordinary = ordinary("C1 C2");
    latin.latin = list("L1", "latin");
    EXPECT(latin, typed("xy"), "C1 L1 C2");

    MixedSources faces;
    faces.ordinary = ordinary("C1 C2");
    faces.emoji = list("J1 J2", source::kEmoji);
    faces.kaomoji = list("K1", source::kKaomoji);
    EXPECT(faces, typed("xy"), "C1 C2 J2 K1 J1");

    MixedSources small;
    small.ordinary = ordinary("C1 C2 C3 C4");
    small.english = list("e0", source::kEnglish);
    small.emoji = list("J1", source::kEmoji);
    small.latin = list("L1", "latin");
    MixedContext three = typed("e0");
    three.page_size = 3;
    EXPECT(small, three, "C1 e0 J1 L1 C2 C3 C4");

    MixedSources unreadable;
    unreadable.ordinary = ordinary("C1 C2 C3 C4 C5 C6 C7");
    unreadable.english = list("iphone iphones", source::kEnglish);
    EXPECT(unreadable, typed("ipho", false), "C1 iphone C2 C3 C4 C5 C6 C7 iphones");

    MixedSources only;
    only.latin = list("L1", "latin");
    EXPECT(only, typed("xy"), "L1");

    EXPECT(MixedSources{}, typed("xy"), "");
}

void duplicates_keep_the_higher_source() {
    MixedSources in;
    in.phrases = list("同 甲", source::kQuickPhrase);
    in.ordinary = ordinary("甲 乙");
    in.cloud = list("乙", "cloud");
    in.page_end = list("乙", "ai");
    EXPECT(in, typed("xy"), "同 甲 乙");
    CHECK(arrange(in, typed("xy"))[1].source == source::kQuickPhrase);

    MixedSources shared;
    shared.ordinary = ordinary("甲");
    shared.cloud = list("丙", "cloud");
    shared.page_end = list("丙", "ai");
    const auto merged = arrange(shared, typed("xy"));
    CHECK(shown(merged) == "甲 丙");
    CHECK(merged.back().source == "cloud");

    MixedSources sentence;
    sentence.ordinary = ordinary("甲 T恤");
    sentence.ordinary[1].source = source::kSentence;
    sentence.latin = list("T恤", "latin");
    const auto kept = arrange(sentence, typed("txu"));
    CHECK(shown(kept) == "甲 T恤");
    CHECK(kept.back().source == "latin");
}

void guessed_sentence_gives_way_to_an_exact_english_word() {
    MixedSources in;
    in.ordinary = ordinary("整句 词");
    in.ordinary[0].source = source::kSentence;
    in.english = list("hello", source::kEnglish);
    EXPECT(in, typed("hello"), "词 hello");
    EXPECT(in, typed("hello", true, true), "整句 hello 词");
    in.ordinary[0].fixed_position = 1;
    EXPECT(in, typed("hello"), "整句 hello 词");
}

void single_letter_keeps_twenty_four_words() {
    MixedSources in;
    for (int i = 0; i < 40; ++i) in.ordinary.push_back(ordinary("W" + std::to_string(i)).front());
    CHECK(arrange(in, typed("w")).size() == 24);
    CHECK(arrange(in, typed("wo")).size() == 40);
    in.ordinary.back().fixed_position = 2;
    const auto kept = arrange(in, typed("w"));
    CHECK(kept.size() == 24);
    CHECK(kept[1].text == "W39");
}

void fixed_positions() {
    MixedSources beyond;
    beyond.ordinary = ordinary("甲 乙 丙");
    beyond.ordinary[0].fixed_position = 9;
    EXPECT(beyond, typed("xy"), "乙 丙 甲");

    MixedSources first;
    first.ordinary = ordinary("甲 乙");
    first.ordinary[1].fixed_position = 1;
    first.phrases = list("短", source::kQuickPhrase);
    EXPECT(first, typed("xy"), "乙 短 甲");

    MixedSources pinned;
    pinned.ordinary = ordinary("C1 C2 C3 C4 C5 C6 C7");
    pinned.english = list("abc abcd", source::kEnglish);
    pinned.english[1].fixed_position = 2;
    MixedContext context = typed("abc");
    context.learned_english_position = 3;
    EXPECT(pinned, context, "C1 abcd C2 C3 abc C4 C5 C6 C7");

    pinned.literal = list("Abc", source::kRaw).front();
    CHECK(arrange(pinned, context)[2].text == "abcd");
}

void learned_positions() {
    MixedSources in;
    in.ordinary = ordinary("C1 C2 C3 C4 C5 C6 C7");
    in.english = list("abc", source::kEnglish);
    MixedContext context = typed("abc");
    context.learned_english_position = 0;
    EXPECT(in, context, "abc C1 C2 C3 C4 C5 C6 C7");
    context.learned_english_position = 3;
    EXPECT(in, context, "C1 C2 C3 abc C4 C5 C6 C7");
    context.learned_english_position = 40;
    EXPECT(in, context, "C1 C2 C3 C4 C5 abc C6 C7");
    in.phrases = list("Q", source::kQuickPhrase);
    context.learned_english_position = 0;
    EXPECT(in, context, "Q abc C1 C2 C3 C4 C5 C6 C7");

    MixedSources phrases;
    phrases.ordinary = ordinary("甲 乙 丙");
    phrases.ordinary[0].fixed_position = 1;
    phrases.phrases = list("短", source::kQuickPhrase);
    MixedContext stepped = typed("yx");
    stepped.phrase_step = 1;
    EXPECT(phrases, stepped, "甲 乙 短 丙");
    stepped.phrase_step = 9;
    EXPECT(phrases, stepped, "甲 乙 丙 短");
}

void removing_a_source_keeps_the_order_of_the_rest() {
    MixedSources in = full("e0 E2");
    const auto with = arrange(in, typed("e0"));
    std::string expected;
    for (const auto &candidate : with) {
        if (candidate.source == source::kKaomoji) continue;
        expected += (expected.empty() ? "" : " ") + candidate.text;
    }
    in.kaomoji.clear();
    EXPECT(in, typed("e0"), expected);
}

} // namespace

void short_exact_words_make_way_for_chinese() {
    MixedContext whole = typed("tong", true, true);
    whole.shortest_completion = 5;
    MixedSources same;
    same.ordinary = ordinary("同 通 痛 童 铜 桶 统");
    same.english = list("tong", source::kEnglish);
    EXPECT(same, whole, "同 通 痛 童 铜 tong 桶 统");
    same.emoji = list("🚇", source::kEmoji);
    EXPECT(same, whole, "同 通 痛 童 tong 🚇 铜 桶 统");
    same.phrase_hints = list("甲 乙", source::kQuickPhrase);
    EXPECT(same, whole, "同 通 痛 tong 🚇 甲 乙 童 铜 桶 统");
    same.english.clear();
    same.emoji.clear();
    EXPECT(same, whole, "同 通 痛 童 铜 甲 乙 桶 统");

    MixedSources sparse;
    sparse.ordinary = ordinary("同 通");
    sparse.english = list("tong", source::kEnglish);
    EXPECT(sparse, whole, "同 通 tong");

    MixedSources chosen;
    chosen.ordinary = ordinary("同 通 痛");
    chosen.english = list("tong", source::kEnglish);
    chosen.english.front().is_user = true;
    EXPECT(chosen, whole, "同 tong 通 痛");

    MixedContext trigger = typed("date", true, true);
    trigger.date_leads = true;
    MixedSources dated;
    dated.ordinary = ordinary("大头儿 大");
    dated.dates = list("2026-03-07", source::kDateTime);
    EXPECT(dated, trigger, "2026-03-07 大头儿 大");

    dated.ordinary[1].fixed_position = 1;
    EXPECT(dated, trigger, "大 2026-03-07 大头儿");

    dated.phrases = list("短语", source::kQuickPhrase);
    EXPECT(dated, trigger, "大 短语 2026-03-07 大头儿");
}

void a_held_word_stays_right_after_the_words_of_a_short_list() {
    MixedContext context = typed("me", true, true);
    context.shortest_completion = 5;
    MixedSources in;
    in.ordinary = ordinary("么 没");
    in.english = list("me", source::kEnglish);
    in.kaomoji = list("K1 K2 K3 K4 K5", source::kKaomoji);
    EXPECT(in, context, "么 没 me K1 K2 K3 K4 K5");
}

int main() {
    short_exact_words_make_way_for_chinese();
    all_sources();
    one_source_removed();
    keyword_examples();
    literal_line_and_english_count();
    short_lists_and_small_pages();
    duplicates_keep_the_higher_source();
    guessed_sentence_gives_way_to_an_exact_english_word();
    single_letter_keeps_twenty_four_words();
    fixed_positions();
    learned_positions();
    a_held_word_stays_right_after_the_words_of_a_short_list();
    removing_a_source_keeps_the_order_of_the_rest();
    return report();
}
