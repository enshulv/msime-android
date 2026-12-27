#include "learning/annotate.h"
#include "learning/transfer.h"
#include "msime/syllables.h"
#include "support.h"

#include <string>

using namespace msime::learning;

namespace {

std::string rows_of(const ImportFile &file) {
    std::string out;
    for (const ImportRow &row : file.rows) {
        out += std::to_string(row.line) + ":" + row.word + "|" + row.key + "|";
        out += row.weight ? std::to_string(*row.weight) : "-";
        if (row.letters) out += "|letters";
        out += ";";
    }
    return out;
}

std::string failures_of(const ImportFile &file) {
    std::string out;
    for (const ImportFailure &failure : file.failures) {
        out += std::to_string(failure.line) + ":" + std::to_string(static_cast<int>(failure.error)) + ";";
    }
    return out;
}

std::string failure(size_t line, EntryError error) {
    return std::to_string(line) + ":" + std::to_string(static_cast<int>(error)) + ";";
}

ImportFile pinyin(const std::string &content) {
    return parse_import(ImportTab::Pinyin, content);
}

void the_specified_pinyin_lines_give_the_specified_results() {
    const ImportFile file = pinyin("泥嚎\tni hao\n你好\tni'hao\n你好\tnh\n泥嚎\n");
    CHECK(rows_of(file) == "1:泥嚎|ni'hao|-;2:你好|ni'hao|-;");
    CHECK(failures_of(file) == failure(3, EntryError::IncompletePinyin) + failure(4, EntryError::Format));
}

void comments_headers_blank_lines_and_crlf_are_ignored_but_still_counted() {
    const ImportFile file = pinyin("\xEF\xBB\xBF# note\r\n---\r\nname: x\r\n...\r\n\r\n泥嚎\tnihao\t5\r\n");
    CHECK(rows_of(file) == "6:泥嚎|ni'hao|5;");
    CHECK(file.failures.empty());
}

void a_weight_column_that_is_empty_or_holds_an_equals_sign_counts_as_absent() {
    const ImportFile file = pinyin("泥嚎\tni'hao\t\n泥嚎\tni'hao\tc=1\n泥嚎\tni'hao\t-1\n泥嚎\tni'hao\t2147483648\n"
                                   "泥嚎\tni'hao\t2147483647\n泥嚎\tni'hao\t1.5\n");
    CHECK(rows_of(file) == "1:泥嚎|ni'hao|-;2:泥嚎|ni'hao|-;5:泥嚎|ni'hao|2147483647;");
    CHECK(failures_of(file) == failure(3, EntryError::WeightNotNumber) + failure(4, EntryError::WeightTooLarge) +
                                   failure(6, EntryError::WeightNotNumber));
}

void empty_columns_and_extra_columns_are_refused() {
    const ImportFile file = pinyin("\tni'hao\n泥嚎\t\n泥嚎\tni'hao\t1\tx\n");
    CHECK(file.rows.empty());
    CHECK(failures_of(file) ==
          failure(1, EntryError::EmptyField) + failure(2, EntryError::EmptyField) + failure(3, EntryError::Format));
}

void the_old_android_column_order_is_swapped_back() {
    const ImportFile file = pinyin("ni'hao\t泥嚎\t3\n");
    CHECK(rows_of(file) == "1:泥嚎|ni'hao|3;");
    const ImportFile wubi = parse_import(ImportTab::Wubi, "iise\t水杉\n");
    CHECK(rows_of(wubi) == "1:水杉|iise|-;");
}

void readings_are_cut_to_one_syllable_per_han_character() {
    CHECK(read_pinyin("西安", "xian").key == "xi'an");
    CHECK(read_pinyin("先", "xian").key == "xian");
    CHECK(read_pinyin("西安人", "xi an ren").key == "xi'an'ren");
    CHECK(read_pinyin("西安人", "xi'anren").key == "xi'an'ren");
    CHECK(read_pinyin("句略", "jvlue").key == "ju'lve");
    CHECK(read_pinyin("你好", "NiHao").key == "ni'hao");
    CHECK(read_pinyin("阿凡·提", "a'fan'ti").key == "a'fan'ti");
    const PinyinReading short_reading = read_pinyin("你好吗", "ni'hao");
    CHECK(short_reading.error == EntryError::SyllableCount);
    CHECK(short_reading.characters == 3);
    CHECK(short_reading.syllables == 2);
    CHECK(read_pinyin("你好", "nh").error == EntryError::IncompletePinyin);
    CHECK(read_pinyin("你好", "ni3hao").error == EntryError::IncompletePinyin);
    CHECK(read_pinyin("你好", "").error == EntryError::IncompletePinyin);
    CHECK(read_pinyin("。", "ni").error == EntryError::SyllableCount);
}

void a_word_with_latin_letters_in_a_pinyin_file_is_handed_to_the_letter_words() {
    const ImportFile file = pinyin("T恤衫\tt xu shan\t9\n");
    CHECK(rows_of(file) == "1:T恤衫|t xu shan|9|letters;");
}

void wubi_codes_are_one_to_four_letters() {
    const ImportFile file = parse_import(ImportTab::Wubi, "水杉\tIISE\n水杉\tiiseq\n水杉\ti1\n");
    CHECK(rows_of(file) == "1:水杉|iise|-;");
    CHECK(failures_of(file) == failure(2, EntryError::WubiCode) + failure(3, EntryError::WubiCode));
}

void english_words_keep_the_shown_text_and_lowercase_the_word() {
    const ImportFile file = parse_import(ImportTab::English, "IPhone\tiPhone\t4\no'neil-x\tO'Neil X\nab1\tab\nab\t\n");
    CHECK(rows_of(file) == "1:iPhone|iphone|4;2:O'Neil X|o'neil-x|-;");
    CHECK(failures_of(file) == failure(3, EntryError::English) + failure(4, EntryError::English));
}

void phrase_bodies_are_unescaped_and_hash_lines_are_ordinary_lines() {
    const ImportFile file = parse_import(ImportTab::Phrases, "DZ\t第一行\\n第二行\ndz\tC:\\path\ndz\ta\\tb\\\\n\n"
                                                             "d1\tx\ndz\t  \n#x\ty\n---\n");
    CHECK(rows_of(file) == "1:第一行\n第二行|dz|-;2:C:\\path|dz|-;3:a\tb\\n|dz|-;");
    CHECK(failures_of(file) == failure(4, EntryError::Phrase) + failure(5, EntryError::Phrase) +
                                   failure(6, EntryError::Phrase) + failure(7, EntryError::Format));
}

void phrase_weights_may_be_negative_and_an_unusable_one_fails_alone() {
    const ImportFile file = parse_import(ImportTab::Phrases, "a\tx\t-1\nb\tx\t-100000\nc\tx\t0\nd\tx\t2147483647\n"
                                                             "e\tx\t-2147483648\nf\tx\t2147483648\n"
                                                             "g\tx\t-2147483649\nh\tx\t-\ni\tx\t--1\nj\tx\t1-2\n"
                                                             "k\tx\t+1\nl\tx\t-1.5\nm\tx\t-3\n");
    CHECK(rows_of(file) == "1:x|a|-1;2:x|b|-100000;3:x|c|0;4:x|d|2147483647;5:x|e|-2147483648;13:x|m|-3;");
    CHECK(failures_of(file) == failure(6, EntryError::WeightTooLarge) + failure(7, EntryError::WeightTooLarge) +
                                   failure(8, EntryError::WeightNotNumber) + failure(9, EntryError::WeightNotNumber) +
                                   failure(10, EntryError::WeightNotNumber) + failure(11, EntryError::WeightNotNumber) +
                                   failure(12, EntryError::WeightNotNumber));
    CHECK(failures_of(parse_import(ImportTab::Japanese, "東京\ttoukyou\t-1\n")) ==
          failure(1, EntryError::WeightNotNumber));
}

void a_phrase_is_limited_to_4096_utf16_units() {
    std::string wide;
    for (int i = 0; i < 2048; ++i) wide += "\xF0\xA0\x80\x80";
    CHECK(parse_import(ImportTab::Phrases, "a\t" + wide + "\n").rows.size() == 1);
    const ImportFile over = parse_import(ImportTab::Phrases, "a\t" + wide + "x\n");
    CHECK(failures_of(over) == failure(1, EntryError::PhraseTooLong));
}

void a_failure_keeps_the_original_line() {
    const ImportFile file = pinyin("你好\tnh\r\n");
    CHECK(file.failures.size() == 1 && file.failures[0].raw == "你好\tnh");
}

void exported_lines_read_back_as_the_same_entries() {
    CHECK(export_line("a\tb\nc", "ni'hao", 7) == "a b c\tni'hao\t7\n");
    const std::string body = "第一行\n第二行\tx\\n";
    const std::string line = export_phrase_line("dz", body, 10);
    CHECK(line == "dz\t第一行\\n第二行\\tx\\\\n\t10\n");
    const ImportFile back = parse_import(ImportTab::Phrases, line);
    CHECK(back.rows.size() == 1 && back.rows[0].word == body);
}

void rime_seed_lines_take_word_reading_and_weight() {
    const ImportFile file = parse_seed("# c\n---\nname: x\n...\n水杉\tshui shan\t7\n水杉\t12\n水杉\nT恤\tt xu\n");
    CHECK(rows_of(file) == "5:水杉|shui shan|7;6:水杉||12;7:水杉||-;8:T恤|t xu|-|letters;");
    CHECK(file.failures.empty());
}

void libime_seed_lines_are_split_on_blanks_and_quoted_fields_are_unescaped() {
    const ImportFile file = parse_seed("水杉 shui'shan 3\n\"水 杉\" \"shui shan\"\n\"a\\\"b\\\\\" x 1\n");
    CHECK(rows_of(file) == "1:水杉|shui'shan|3;2:水 杉|shui shan|-;3:a\"b\\|x|1|letters;");
}

void a_seed_line_with_a_bad_weight_or_too_many_fields_fails_alone() {
    const ImportFile file = parse_seed("水杉\tshui shan\tx\n水杉 shui shan 3\n\"水杉 x\n水杉\tshui shan\n");
    CHECK(rows_of(file) == "4:水杉|shui shan|-;");
    CHECK(failures_of(file) ==
          failure(1, EntryError::WeightNotNumber) + failure(2, EntryError::Format) + failure(3, EntryError::Format));
}

void japanese_lines_are_word_reading_and_an_optional_weight() {
    const ImportFile file = parse_import(ImportTab::Japanese, "東京\ttoukyou\nコーヒー\tコーヒー\t500\n甲\tq1\n");
    CHECK(file.rows.size() == 2);
    if (file.rows.size() == 2) {
        CHECK(file.rows[0].word == "東京");
        CHECK(file.rows[0].key == "とうきょう");
        CHECK(!file.rows[0].weight);
        CHECK(file.rows[1].key == "こーひー");
        CHECK(file.rows[1].weight == 500);
    }
    CHECK(file.failures.size() == 1);
    if (!file.failures.empty()) {
        CHECK(file.failures[0].line == 3);
        CHECK(file.failures[0].error == EntryError::JapaneseReading);
    }
}

void a_line_holding_control_characters_is_refused_in_a_word_file() {
    const ImportFile words = parse_import(ImportTab::Pinyin, "ce'shi\t测试\n"
                                                             "ce'shi\t坏\x01词\n");
    CHECK(words.rows.size() == 1);
    CHECK(words.failures.size() == 1 && words.failures[0].line == 2 && words.failures[0].error == EntryError::Format);
    CHECK(parse_import(ImportTab::English, "bad\tsh\x7fown\n").rows.empty());
}

void a_reading_longer_than_any_word_is_refused_without_being_cut() {
    std::string word, reading;
    for (int i = 0; i < 126; ++i) {
        word += "啊";
        reading += "a'";
    }
    CHECK(read_pinyin(word, reading).error == EntryError::IncompletePinyin);
    CHECK(read_pinyin("水", std::string(200000, 'a')).error == EntryError::IncompletePinyin);
    const auto graph = msime::build_syllable_graph(std::string(200000, 'a'));
    CHECK(msime::enumerate_complete_segmentations(graph, 1).size() == 1);
    std::string endless;
    for (int i = 0; i < 251; ++i) endless += "啊";
    const auto one = [](const std::string &text) {
        std::vector<std::pair<std::string, int64_t>> readings;
        if (text == "啊") readings.emplace_back("a", 1);
        return readings;
    };
    CHECK(!annotate_pinyin(endless, one));
}

} // namespace

int main() {
    phrase_weights_may_be_negative_and_an_unusable_one_fails_alone();
    a_reading_longer_than_any_word_is_refused_without_being_cut();
    a_line_holding_control_characters_is_refused_in_a_word_file();
    rime_seed_lines_take_word_reading_and_weight();
    libime_seed_lines_are_split_on_blanks_and_quoted_fields_are_unescaped();
    a_seed_line_with_a_bad_weight_or_too_many_fields_fails_alone();
    the_specified_pinyin_lines_give_the_specified_results();
    comments_headers_blank_lines_and_crlf_are_ignored_but_still_counted();
    a_weight_column_that_is_empty_or_holds_an_equals_sign_counts_as_absent();
    empty_columns_and_extra_columns_are_refused();
    the_old_android_column_order_is_swapped_back();
    readings_are_cut_to_one_syllable_per_han_character();
    a_word_with_latin_letters_in_a_pinyin_file_is_handed_to_the_letter_words();
    wubi_codes_are_one_to_four_letters();
    english_words_keep_the_shown_text_and_lowercase_the_word();
    phrase_bodies_are_unescaped_and_hash_lines_are_ordinary_lines();
    a_phrase_is_limited_to_4096_utf16_units();
    a_failure_keeps_the_original_line();
    exported_lines_read_back_as_the_same_entries();
    japanese_lines_are_word_reading_and_an_optional_weight();
    return report();
}
