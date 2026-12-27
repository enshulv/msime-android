#include "learning/manage.h"
#include "msime/learning/user_data.h"
#include "store_support.h"

#include <map>
#include <string>
#include <vector>

using namespace msime::learning;
using namespace store_test;

namespace {

using Table = std::map<msime::DictionaryKind, std::vector<BuiltinEntry>>;
constexpr auto kPinyin = msime::DictionaryKind::Pinyin;
constexpr auto kEnglish = msime::DictionaryKind::English;
constexpr auto kWubi = msime::DictionaryKind::Wubi86;
constexpr auto kLatin = msime::DictionaryKind::Latin;

const Table kShipped = {
    {kPinyin,
     {{"ni'hao", "你好", 900},
      {"ni'hao", "拟好", 300},
      {"ni'hao", "泥蒿", 100},
      {"xi'an", "西安", 50},
      {"xian", "先", 80}}},
    {kEnglish, {{"app", "app", 5}, {"apple", "Apple", 50}, {"apply", "apply", 50}, {"apt", "apt", 90}}},
    {kWubi, {{"iise", "水杉", 3}, {"iise", "水柜", 8}, {"iiii", "水", 2}}},
};

Builtin shipped() {
    Builtin builtin;
    builtin.each_with_prefix = [](msime::DictionaryKind kind, const std::string &prefix,
                                  const std::function<void(const BuiltinEntry &)> &take) {
        const auto found = kShipped.find(kind);
        if (found == kShipped.end()) return;
        for (const BuiltinEntry &entry : found->second) {
            if (entry.key.compare(0, prefix.size(), prefix) == 0) take(entry);
        }
    };
    builtin.at_key = [](msime::DictionaryKind kind, const std::string &key) {
        std::vector<BuiltinEntry> out;
        const auto found = kShipped.find(kind);
        if (found == kShipped.end()) return out;
        for (const BuiltinEntry &entry : found->second) {
            if (entry.key == key) out.push_back(entry);
        }
        return out;
    };
    return builtin;
}

struct Books {
    std::shared_ptr<MemoryFiles> files = memory();
    std::shared_ptr<UserData> data = UserData::open("u", files, {});
    Builtin builtin = shipped();
    int64_t now = 100;

    EntryError add(msime::DictionaryKind kind, const std::string &key, const std::string &text,
                   std::optional<int64_t> weight = std::nullopt) {
        return add_entry(data->words(), builtin, kind, {key, text, weight}, ++now);
    }
    EntryError edit(const std::string &key, const std::string &text, const std::string &new_key,
                    const std::string &new_text, std::optional<int64_t> weight = std::nullopt) {
        return edit_entry(data->words(), builtin, {kPinyin, key, text}, {new_key, new_text, weight}, ++now);
    }
    EntryError remove(msime::DictionaryKind kind, const std::string &key, const std::string &text) {
        return delete_entry(data->words(), {kind, key, text}, ++now);
    }
    std::string listed(msime::DictionaryKind kind, const std::string &query, size_t offset = 0, size_t limit = 100) {
        const WordPage page = browse_words(data->words(), builtin, kind, query, offset, limit);
        std::string out;
        for (const WordRow &row : page.rows) {
            out += row.text + "|" + row.key + "|" + std::to_string(row.weight) + ";";
        }
        return out;
    }
};

void a_full_pinyin_query_reads_shipped_and_user_words_by_weight() {
    Books books;
    CHECK(books.add(kPinyin, "ni'hao", "泥嚎", 500) == EntryError::None);
    const std::string expected = "你好|ni'hao|900;泥嚎|ni'hao|500;拟好|ni'hao|300;泥蒿|ni'hao|100;";
    CHECK(books.listed(kPinyin, "nihao") == expected);
    CHECK(books.listed(kPinyin, "ni hao") == expected);
    CHECK(books.listed(kPinyin, "ni'hao") == expected);
    CHECK(books.listed(kPinyin, "xian") == "先|xian|80;西安|xi'an|50;");
    CHECK(browse_words(books.data->words(), books.builtin, kPinyin, "nh", 0, 100).rejection ==
          EntryError::IncompletePinyin);
}

void without_a_query_only_the_users_own_words_show_newest_first() {
    Books books;
    CHECK(books.listed(kPinyin, "").empty());
    books.add(kPinyin, "ni'hao", "泥嚎");
    books.add(kPinyin, "shui'shan", "水杉");
    CHECK(books.listed(kPinyin, "") == "水杉|shui'shan|10;泥嚎|ni'hao|10;");
    CHECK(books.edit("ni'hao", "泥嚎", "ni'hao", "泥嚎", 77) == EntryError::None);
    CHECK(books.listed(kPinyin, "") == "泥嚎|ni'hao|77;水杉|shui'shan|10;");
}

void pages_carry_the_total_count() {
    Books books;
    const WordPage page = browse_words(books.data->words(), books.builtin, kPinyin, "nihao", 1, 1);
    CHECK(page.total == 3);
    CHECK(page.rows.size() == 1 && page.rows[0].text == "拟好");
}

void adding_an_existing_word_is_refused_and_a_deleted_one_comes_back() {
    Books books;
    CHECK(books.add(kPinyin, "ni'hao", "你好") == EntryError::Exists);
    CHECK(books.remove(kPinyin, "ni'hao", "泥蒿") == EntryError::None);
    CHECK(books.listed(kPinyin, "nihao") == "你好|ni'hao|900;拟好|ni'hao|300;");
    CHECK(books.add(kPinyin, "ni'hao", "泥蒿") == EntryError::None);
    CHECK(books.listed(kPinyin, "nihao") == "你好|ni'hao|900;拟好|ni'hao|300;泥蒿|ni'hao|10;");
}

void changing_the_word_replaces_the_entry_and_never_overwrites_another() {
    Books books;
    books.add(kPinyin, "ni'hao", "泥嚎");
    CHECK(books.edit("ni'hao", "泥嚎", "ni'hao", "你好") == EntryError::ChangedExists);
    CHECK(books.listed(kPinyin, "") == "泥嚎|ni'hao|10;");
    CHECK(books.edit("ni'hao", "泥嚎", "ni'hao", "拟嚎") == EntryError::None);
    CHECK(books.listed(kPinyin, "") == "拟嚎|ni'hao|10;");
    CHECK(books.edit("ni'hao", "泥嚎", "ni'hao", "x") == EntryError::Missing);
}

void a_shipped_word_can_be_reweighted_and_the_change_survives_reopening() {
    Books books;
    CHECK(books.edit("ni'hao", "泥蒿", "ni'hao", "泥蒿", 2000) == EntryError::None);
    books.data.reset();
    books.data = UserData::open("u", books.files, {});
    CHECK(books.listed(kPinyin, "nihao") == "泥蒿|ni'hao|2000;你好|ni'hao|900;拟好|ni'hao|300;");
    CHECK(books.listed(kPinyin, "") == "泥蒿|ni'hao|2000;");
}

void a_failed_write_is_reported() {
    Books books;
    books.files->set_full(true);
    CHECK(books.add(kPinyin, "ni'hao", "泥嚎") == EntryError::WriteFailed);
}

void a_new_wubi_word_goes_to_the_top_of_its_code() {
    Books books;
    CHECK(books.add(kWubi, "iise", "水色") == EntryError::None);
    CHECK(books.listed(kWubi, "iise") == "水色|iise|9;水柜|iise|8;水杉|iise|3;");
    CHECK(books.listed(kWubi, "ii") == "水色|iise|9;水柜|iise|8;水杉|iise|3;水|iiii|2;");
}

void english_prefixes_put_the_exact_word_first_then_weight_length_and_spelling() {
    Books books;
    CHECK(books.listed(kEnglish, "APP") == "app|app|5;Apple|apple|50;apply|apply|50;");
    CHECK(books.listed(kEnglish, "ap") == "apt|apt|90;Apple|apple|50;apply|apply|50;app|app|5;");
}

void letter_words_are_found_by_the_letters_typed() {
    Books books;
    books.add(kLatin, "t'xu", "T恤");
    books.add(kLatin, "t'xu'shan", "T恤衫", 500);
    books.add(kLatin, "b'chao", "B超");
    CHECK(books.listed(kLatin, "txu") == "T恤|t'xu|10;T恤衫|t'xu'shan|500;");
    CHECK(books.listed(kLatin, "").find("B超") == 0);
}

void exports_hold_the_users_words_and_for_pinyin_the_reweighted_ones() {
    Books books;
    books.add(kPinyin, "ni'hao", "泥嚎");
    books.add(kPinyin, "ni", "妮");
    books.edit("ni'hao", "泥蒿", "ni'hao", "泥蒿", 2000);
    books.add(kEnglish, "msime", "Msime");
    std::string pinyin;
    for (const WordRow &row : exported_words(books.data->words(), books.builtin, kPinyin)) {
        pinyin += row.text + "/" + std::to_string(row.weight) + ";";
    }
    CHECK(pinyin.find("泥嚎/10;") != std::string::npos);
    CHECK(pinyin.find("泥蒿/2000;") != std::string::npos);
    CHECK(pinyin.find("妮") == std::string::npos);
    const auto english = exported_words(books.data->words(), books.builtin, kEnglish);
    CHECK(english.size() == 1 && english[0].text == "Msime");
}

void an_import_skips_what_exists_restores_what_was_deleted_and_counts_both() {
    Books books;
    books.remove(kPinyin, "ni'hao", "泥蒿");
    const std::vector<WordDraft> drafts = {
        {"ni'hao", "你好", 10}, {"ni'hao", "泥蒿", 10}, {"ni'hao", "泥嚎", 20}, {"ni'hao", "泥嚎", 30}};
    const ImportOutcome outcome = import_entries(books.data->words(), books.builtin, kPinyin, drafts, 500);
    CHECK(outcome.written && outcome.imported == 2 && outcome.skipped == 2);
    CHECK(books.listed(kPinyin, "nihao") == "你好|ni'hao|900;拟好|ni'hao|300;泥嚎|ni'hao|20;泥蒿|ni'hao|10;");
}

void a_file_that_cannot_be_written_imports_nothing() {
    Books books;
    books.files->set_full(true);
    const ImportOutcome outcome =
        import_entries(books.data->words(), books.builtin, kPinyin, {{"ni'hao", "泥嚎", 10}}, 500);
    CHECK(!outcome.written && outcome.imported == 0);
}

void wubi_words_without_a_weight_stack_above_each_other() {
    Books books;
    import_entries(books.data->words(), books.builtin, kWubi,
                   {{"iise", "甲", std::nullopt}, {"iise", "乙", std::nullopt}}, 500);
    CHECK(books.listed(kWubi, "iise").find("乙|iise|10;甲|iise|9;") == 0);
}

std::string phrases_of(Books &books, const std::string &query, bool whole = false) {
    std::string out;
    for (const auto &row : browse_phrases(books.data->phrases(), query, whole, 0, 100).rows) {
        out += row.code + "|" + row.text + "|" + std::to_string(row.weight) + ";";
    }
    return out;
}

void a_phrase_is_unique_by_code_and_body_and_one_body_may_have_several_codes() {
    Books books;
    auto &phrases = books.data->phrases();
    CHECK(save_phrase(phrases, std::nullopt, {"dz", "地址", 10}, 1) == EntryError::None);
    CHECK(save_phrase(phrases, std::nullopt, {"dzz", "地址", 20}, 2) == EntryError::None);
    CHECK(save_phrase(phrases, std::nullopt, {"dz", "地址", 30}, 3) == EntryError::Exists);
    CHECK(phrases_of(books, "") == "dzz|地址|20;dz|地址|10;");
    CHECK(phrases_of(books, "DZ") == "dzz|地址|20;dz|地址|10;");
    CHECK(phrases_of(books, "dz", true) == "dz|地址|10;");
    CHECK(save_phrase(phrases, PhraseKey{"dz", "地址"}, {"dzz", "地址", 10}, 4) == EntryError::ChangedExists);
    CHECK(save_phrase(phrases, PhraseKey{"dz", "地址"}, {"dz", "新地址", 10}, 5) == EntryError::None);
    CHECK(delete_phrase(phrases, {"dzz", "地址"}, 6) == EntryError::None);
    books.data.reset();
    books.data = UserData::open("u", books.files, {});
    CHECK(phrases_of(books, "") == "dz|新地址|10;");
}

void a_phrase_import_skips_existing_pairs_and_is_one_write() {
    Books books;
    auto &phrases = books.data->phrases();
    save_phrase(phrases, std::nullopt, {"a", "甲", 10}, 1);
    const ImportOutcome outcome = import_phrases(phrases, {{"a", "甲", 10}, {"b", "乙", 10}, {"b", "乙", 10}}, 2);
    CHECK(outcome.written && outcome.imported == 1 && outcome.skipped == 2);
    books.files->set_full(true);
    CHECK(!import_phrases(phrases, {{"c", "丙", 10}}, 3).written);
}

void a_change_reported_as_failed_is_not_written_afterwards() {
    Books books;
    auto &phrases = books.data->phrases();
    CHECK(books.add(kPinyin, "ni'hao", "泥嚎") == EntryError::None);
    CHECK(save_phrase(phrases, std::nullopt, {"a", "甲", 10}, 1) == EntryError::None);
    CHECK(books.data->export_snapshot("out/before.tsv"));
    {
        Books other;
        CHECK(other.add(kPinyin, "shui'ta", "水塔") == EntryError::None);
        CHECK(other.data->export_snapshot("out/other.tsv"));
        books.files->set("in/other.tsv", other.files->content("out/other.tsv"));
    }
    books.files->set_full(true);
    books.data->words().commit({EntryRecord{{kPinyin, "ni", "妮"}, kWeightUnit, 0, Origin::Added, 2}});
    CHECK(books.add(kPinyin, "shui'shan", "水杉") == EntryError::WriteFailed);
    CHECK(books.edit("ni'hao", "泥嚎", "ni'hao", "拟嚎", 2000) == EntryError::WriteFailed);
    CHECK(books.remove(kPinyin, "ni'hao", "泥嚎") == EntryError::WriteFailed);
    CHECK(save_phrase(phrases, PhraseKey{"a", "甲"}, {"b", "乙", 10}, 3) == EntryError::WriteFailed);
    CHECK(delete_phrase(phrases, {"a", "甲"}, 4) == EntryError::WriteFailed);
    CHECK(!import_phrases(phrases, {{"c", "丙", 10}}, 5).written);
    CHECK(!import_entries(books.data->words(), books.builtin, kPinyin, {{"ni'hao", "拟嚎", 10}}, 6).written);
    CHECK(books.data->merge_snapshot("in/other.tsv", "in/seeds") < 0);
    books.files->set_full(false);
    CHECK(books.data->persist());
    const auto untouched = [&] {
        CHECK(books.listed(kPinyin, "") == "泥嚎|ni'hao|10;妮|ni|1;");
        CHECK(phrases_of(books, "") == "a|甲|10;");
    };
    untouched();
    books.data.reset();
    books.data = UserData::open("u", books.files, {});
    untouched();
}

void a_code_is_stored_in_lower_case_and_old_upper_case_codes_still_match() {
    Books books;
    auto &phrases = books.data->phrases();
    phrases.add("Dz", "地址");
    CHECK(phrases_of(books, "") == "dz|地址|10;");
    CHECK(phrases.commit({PhraseRecord{"Yx", "邮箱", 10, 0}}));
    CHECK(phrases.query("yx").size() == 1);
    CHECK(phrases_of(books, "yx") == "Yx|邮箱|10;");
    CHECK(phrases_of(books, "yx", true) == "Yx|邮箱|10;");
    CHECK(save_phrase(phrases, std::nullopt, {"yx", "邮箱", 10}, 1) == EntryError::Exists);
    CHECK(import_phrases(phrases, {{"yx", "邮箱", 10}}, 2).skipped == 1);
    CHECK(save_phrase(phrases, PhraseKey{"Yx", "邮箱"}, {"yx", "邮箱", 10}, 3) == EntryError::None);
    CHECK(phrases_of(books, "y") == "yx|邮箱|10;");
}

constexpr auto kJapanese = msime::DictionaryKind::Japanese;

void japanese_words_default_to_their_own_weight() {
    Books books;
    CHECK(books.add(kJapanese, "はし", "端っこ") == EntryError::None);
    CHECK(books.listed(kJapanese, "") == "端っこ|はし|10000;");
    CHECK(import_entries(books.data->words(), books.builtin, kJapanese, {{"とうきょう", "東京", std::nullopt}}, 200)
              .imported == 1);
    CHECK(books.listed(kJapanese, "toukyou") == "東京|とうきょう|10000;");
}

void japanese_words_are_found_by_a_kana_or_romaji_prefix() {
    Books books;
    CHECK(books.add(kJapanese, "とうきょう", "東京", 30) == EntryError::None);
    CHECK(books.add(kJapanese, "とけい", "時計", 20) == EntryError::None);
    CHECK(books.add(kJapanese, "はし", "端っこ", 10) == EntryError::None);
    const std::string tokyo = "東京|とうきょう|30;";
    const std::string both = "東京|とうきょう|30;時計|とけい|20;";
    CHECK(books.listed(kJapanese, "とう") == tokyo);
    CHECK(books.listed(kJapanese, "トウ") == tokyo);
    CHECK(books.listed(kJapanese, "tou") == tokyo);
    CHECK(books.listed(kJapanese, "touky") == tokyo);
    CHECK(books.listed(kJapanese, "to") == both);
    CHECK(books.listed(kJapanese, "t") == both);
    CHECK(books.listed(kJapanese, "tox").empty());
    CHECK(browse_words(books.data->words(), books.builtin, kJapanese, "q1", 0, 100).rejection ==
          EntryError::JapaneseReading);
}

void a_pinned_or_adjusted_word_no_dictionary_lists_is_still_listed_and_exported() {
    Books books;
    books.data->words().commit({EntryRecord{{kPinyin, "ni'hao", "倪好"},
                                            9 * kWeightUnit,
                                            0,
                                            Origin::Learned,
                                            8,
                                            msime::SentenceWeight::before_pin(kWeightUnit)},
                                EntryRecord{{kPinyin, "ni'hao", "霓号"}, 8 * kWeightUnit, 0, Origin::Learned, 8}});
    const std::string listed = books.listed(kPinyin, "ni'hao");
    CHECK(listed.find("倪好|") != std::string::npos);
    CHECK(listed.find("霓号|") != std::string::npos);
    std::string exported;
    for (const WordRow &row : exported_words(books.data->words(), books.builtin, kPinyin)) exported += row.text + ";";
    CHECK(exported.find("倪好;") != std::string::npos);
    CHECK(exported.find("霓号;") != std::string::npos);
    CHECK(books.remove(kPinyin, "ni'hao", "倪好") == EntryError::None);
    CHECK(books.listed(kPinyin, "ni'hao").find("倪好|") == std::string::npos);
}

} // namespace

int main() {
    a_code_is_stored_in_lower_case_and_old_upper_case_codes_still_match();
    a_phrase_is_unique_by_code_and_body_and_one_body_may_have_several_codes();
    a_phrase_import_skips_existing_pairs_and_is_one_write();
    a_change_reported_as_failed_is_not_written_afterwards();
    an_import_skips_what_exists_restores_what_was_deleted_and_counts_both();
    a_file_that_cannot_be_written_imports_nothing();
    wubi_words_without_a_weight_stack_above_each_other();
    a_full_pinyin_query_reads_shipped_and_user_words_by_weight();
    without_a_query_only_the_users_own_words_show_newest_first();
    pages_carry_the_total_count();
    adding_an_existing_word_is_refused_and_a_deleted_one_comes_back();
    changing_the_word_replaces_the_entry_and_never_overwrites_another();
    a_shipped_word_can_be_reweighted_and_the_change_survives_reopening();
    a_failed_write_is_reported();
    a_new_wubi_word_goes_to_the_top_of_its_code();
    english_prefixes_put_the_exact_word_first_then_weight_length_and_spelling();
    letter_words_are_found_by_the_letters_typed();
    exports_hold_the_users_words_and_for_pinyin_the_reweighted_ones();
    japanese_words_default_to_their_own_weight();
    japanese_words_are_found_by_a_kana_or_romaji_prefix();
    a_pinned_or_adjusted_word_no_dictionary_lists_is_still_listed_and_exported();
    return report();
}
