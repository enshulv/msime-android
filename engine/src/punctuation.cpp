#include "msime/punctuation.h"

#include "msime/utf8.h"

#include <unordered_map>

namespace msime {

namespace {

struct SimpleMapping {
    char input;
    const char *output;
};
constexpr SimpleMapping kSimple[] = {
    {',', "，"}, {'.', "。"}, {'?', "？"}, {'!', "！"}, {';', "；"}, {':', "："},
    {'(', "（"}, {')', "）"}, {'[', "【"}, {']', "】"}, {'\\', "、"}, {'`', "·"},
    {'$', "￥"}, {'^', "……"}, {'_', "——"},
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

std::string to_fullwidth(std::string_view text) {
    std::u32string cps = utf8_to_utf32(text);
    std::u32string out;
    for (uint32_t cp : cps) {
        if (cp == ' ') out.push_back(0x3000);
        else if (cp >= '!' && cp <= '~') out.push_back(cp + 0xFEE0);
        else out.push_back(cp);
    }
    return utf32_to_utf8(out);
}

std::string to_halfwidth(std::string_view text) {
    std::u32string cps = utf8_to_utf32(text);
    std::u32string out;
    for (uint32_t cp : cps) {
        if (cp == 0x3000) out.push_back(' ');
        else if (cp >= 0xFF01 && cp <= 0xFF5E) out.push_back(cp - 0xFEE0);
        else out.push_back(cp);
    }
    return utf32_to_utf8(out);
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

std::string to_traditional(std::string_view text) {
    static const std::unordered_map<std::string, std::string> table = {
        {"们", "們"}, {"这", "這"}, {"个", "個"}, {"来", "來"}, {"时", "時"}, {"为", "為"}, {"会", "會"},
        {"说", "說"}, {"对", "對"}, {"过", "過"}, {"没", "沒"}, {"还", "還"}, {"学", "學"}, {"国", "國"},
        {"电", "電"}, {"话", "話"}, {"见", "見"}, {"现", "現"}, {"点", "點"}, {"儿", "兒"}, {"开", "開"},
        {"关", "關"}, {"门", "門"}, {"问", "問"}, {"题", "題"}, {"实", "實"}, {"体", "體"}, {"发", "發"},
        {"头", "頭"}, {"长", "長"}, {"车", "車"}, {"马", "馬"}, {"鸟", "鳥"}, {"鱼", "魚"}, {"书", "書"},
        {"买", "買"}, {"卖", "賣"}, {"东", "東"}, {"西", "西"}, {"机", "機"}, {"爱", "愛"}, {"让", "讓"},
        {"请", "請"}, {"谢", "謝"}, {"听", "聽"}, {"写", "寫"}, {"读", "讀"}, {"记", "記"}, {"语", "語"},
        {"词", "詞"}, {"试", "試"}, {"验", "驗"}, {"网", "網"}, {"络", "絡"}, {"软", "軟"}, {"件", "件"},
    };
    std::u32string cps = utf8_to_utf32(text);
    std::string out;
    for (uint32_t cp : cps) {
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
            continue;
        }
        std::string ch = utf32_to_utf8(std::u32string(1, cp));
        auto found = table.find(ch);
        out += found == table.end() ? ch : found->second;
    }
    return out;
}

std::string to_simplified(std::string_view text) {
    static const std::unordered_map<std::string, std::string> table = [] {
        std::unordered_map<std::string, std::string> reverse;
        // Reverse of the common table above.
        const std::pair<const char *, const char *> pairs[] = {
            {"們", "们"}, {"這", "这"}, {"個", "个"}, {"來", "来"}, {"時", "时"}, {"為", "为"}, {"會", "会"},
            {"說", "说"}, {"對", "对"}, {"過", "过"}, {"沒", "没"}, {"還", "还"}, {"學", "学"}, {"國", "国"},
            {"電", "电"}, {"話", "话"}, {"見", "见"}, {"現", "现"}, {"點", "点"}, {"兒", "儿"}, {"開", "开"},
            {"關", "关"}, {"門", "门"}, {"問", "问"}, {"題", "题"}, {"實", "实"}, {"體", "体"}, {"發", "发"},
            {"頭", "头"}, {"長", "长"}, {"車", "车"}, {"馬", "马"}, {"鳥", "鸟"}, {"魚", "鱼"}, {"書", "书"},
            {"買", "买"}, {"賣", "卖"}, {"東", "东"}, {"機", "机"}, {"愛", "爱"}, {"讓", "让"}, {"請", "请"},
            {"謝", "谢"}, {"聽", "听"}, {"寫", "写"}, {"讀", "读"}, {"記", "记"}, {"語", "语"}, {"詞", "词"},
            {"試", "试"}, {"驗", "验"}, {"網", "网"}, {"絡", "络"}, {"軟", "软"},
        };
        for (const auto &p : pairs) reverse[p.first] = p.second;
        return reverse;
    }();
    std::u32string cps = utf8_to_utf32(text);
    std::string out;
    for (uint32_t cp : cps) {
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
            continue;
        }
        std::string ch = utf32_to_utf8(std::u32string(1, cp));
        auto found = table.find(ch);
        out += found == table.end() ? ch : found->second;
    }
    return out;
}

} // namespace msime
