#pragma once

#include <cstdint>
#include <ctime>
#include <string>
#include <vector>

namespace msime {

struct LocalCandidate {
    std::string text;
    std::string annotation;
};

// ---------- Symbol / emoji / kaomoji tables ----------

struct SymbolGroup {
    std::string name;
    std::vector<std::string> symbols;
};
const std::vector<SymbolGroup> &symbol_groups();

struct EmojiEntry {
    const char *keywords; // space separated pinyin / english / hanzi keywords
    const char *emoji;
};
const std::vector<EmojiEntry> &emoji_table();

struct KaomojiEntry {
    const char *keywords;
    const char *text;
};
const std::vector<KaomojiEntry> &kaomoji_table();

// Loads the rich emoji / kaomoji / symbol tables exported from
// MSIME-Windows others.db (emoji.tsv, kaomoji.tsv, symbols.tsv,
// emoji_catalog.tsv) from `dir`. Falls back to the built-in tables when the
// files are absent.
void load_local_tables(const std::string &dir);
bool local_tables_loaded();

// Emoji picker categories (from emoji_catalog.tsv).
int emoji_category_count();
std::string emoji_category_name(int index);
std::vector<std::string> emoji_category_items(int index, size_t limit = 200);

// Query symbols / emoji / kaomoji by keyword (exact or prefix match on any
// keyword token).
std::vector<LocalCandidate> query_symbols(const std::string &keyword, size_t limit = 16);
std::vector<LocalCandidate> query_emoji(const std::string &keyword, size_t limit = 16);
std::vector<LocalCandidate> query_kaomoji(const std::string &keyword, size_t limit = 16);

// ---------- Date / time ----------

struct LocalDateTime {
    int year = 0;
    int month = 0;
    int day = 0;
    int hour = 0;
    int minute = 0;
    int second = 0;
    int weekday = 0; // 0 = Sunday
};
LocalDateTime local_now();
// Returns candidates for keywords rq/riqi/date, sj/shijian/time, xq/xingqi/week,
// rqsj/riqishijian/datetime; empty when the keyword is not a date-time trigger.
std::vector<LocalCandidate> query_date_time(const std::string &keyword, const LocalDateTime &now);

// ---------- Quick phrases ----------

struct QuickPhrase {
    std::string code; // pinyin jianpin / trigger code, e.g. "nh"
    std::string text; // phrase text
};

class QuickPhrases {
  public:
    void set_phrases(std::vector<QuickPhrase> phrases) { phrases_ = std::move(phrases); }
    const std::vector<QuickPhrase> &phrases() const { return phrases_; }
    // Match by trigger code prefix (e.g. "nh" -> "你好，很高兴认识你").
    std::vector<LocalCandidate> query(const std::string &code, size_t limit = 8) const;
    void add(const std::string &code, const std::string &text);
    bool remove(const std::string &text);

  private:
    std::vector<QuickPhrase> phrases_;
};

// ---------- Number conversion ----------

// "123" -> "一百二十三"; supports 0..99999999.
std::string chinese_number(int64_t value);
// Financial uppercase: "123" -> "壹佰贰拾叁".
std::string financial_number(int64_t value);

// ---------- V mode (calculation) ----------

// Evaluates an arithmetic expression ("1+2*3", "(4+5)/3", "2^10", "10%3").
// Returns false when the expression is invalid or incomplete.
bool evaluate_expression(const std::string &expr, double *result, std::string *formatted);

// ---------- V mode entry ----------

// Runs the "v" prefix: calculation, or number conversion ("v123" -> 一百二十三,
// "v123.45" -> 一二三点四五 / 123.45). Returns empty when not applicable.
std::vector<LocalCandidate> query_v_mode(const std::string &input_after_v);

} // namespace msime
