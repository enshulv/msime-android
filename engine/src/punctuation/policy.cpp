#include "msime/punctuation.h"

namespace msime {

namespace {

struct SimpleMapping {
    char input;
    const char *output;
};
constexpr SimpleMapping kSimple[] = {
    {',', "，"}, {'.', "。"}, {'?', "？"},  {'!', "！"}, {';', "；"}, {':', "："}, {'(', "（"}, {')', "）"},
    {'[', "【"}, {']', "】"}, {'\\', "、"}, {'`', "·"},  {'$', "￥"}, {'^', "……"}, {'_', "——"},
};

} // namespace

bool PunctuationPolicy::is_supported(char ch) const {
    for (const auto &m : kSimple) {
        if (m.input == ch) return true;
    }
    return ch == '"' || ch == '\'' || ch == '<' || ch == '>';
}

std::string PunctuationPolicy::translate(char ch) {
    for (const auto &m : kSimple) {
        if (m.input == ch) return m.output;
    }
    if (ch == '"') {
        bool opening = next_double_quote_opening_;
        next_double_quote_opening_ = !next_double_quote_opening_;
        return opening ? "“" : "”";
    }
    if (ch == '\'') {
        bool opening = next_single_quote_opening_;
        next_single_quote_opening_ = !next_single_quote_opening_;
        return opening ? "‘" : "’";
    }
    if (ch == '<') {
        bool outer = book_title_nesting_++ == 0;
        return outer ? "《" : "〈";
    }
    if (ch == '>') {
        if (book_title_nesting_ > 0) {
            --book_title_nesting_;
            return book_title_nesting_ == 0 ? "》" : "〉";
        }
        return "》";
    }
    return {};
}

std::string paired_closing(std::string_view opening) {
    if (opening == "（" || opening == "(") return "）";
    if (opening == "【" || opening == "[") return "】";
    if (opening == "《") return "》";
    if (opening == "〈") return "〉";
    if (opening == "“") return "”";
    if (opening == "‘") return "’";
    if (opening == "「") return "」";
    if (opening == "『") return "』";
    if (opening == "{") return "}";
    return {};
}

std::string closing_pair_for_key(char ch, bool paired, bool chinese) {
    if (!paired) return {};
    if (ch == '(') return chinese ? "）" : ")";
    if (ch == '[') return chinese ? "】" : "]";
    if (ch == '{') return "}";
    if (ch == '<') return chinese ? "》" : ">";
    return {};
}

} // namespace msime
