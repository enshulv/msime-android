#include "msime/punctuation.h"

#include "msime/utf8.h"

#include <utility>

namespace msime {

namespace {

struct SimpleMapping {
    char input;
    const char *output;
};
constexpr SimpleMapping kSimple[] = {
    {',', "，"}, {'.', "。"}, {'?', "？"},  {'!', "！"}, {';', "；"}, {':', "："}, {'(', "（"}, {')', "）"},
    {'[', "【"}, {']', "】"}, {'\\', "、"}, {'/', "、"}, {'`', "·"},  {'$', "￥"}, {'^', "……"}, {'_', "——"},
};

struct Pair {
    char key;
    const char *opening;
    const char *closing;
};
constexpr Pair kPairs[] = {
    {'"', "“", "”"}, {'\'', "‘", "’"}, {'(', "（", "）"}, {'[', "【", "】"}, {'<', "《", "》"}, {'{', "{", "}"},
};

struct Closer {
    char key;
    const char *closing;
};
constexpr Closer kClosers[] = {
    {'"', "”"}, {'\'', "’"}, {')', "）"}, {']', "】"}, {'>', "》"}, {'>', "〉"}, {'}', "}"}, {'}', "｝"},
};

struct EnglishForm {
    const char *chinese;
    const char *english;
};
constexpr EnglishForm kEnglishForms[] = {
    {"，", ","}, {"。", "."}, {"！", "!"}, {"？", "?"}, {"；", ";"}, {"：", ":"}, {"“", "\""}, {"”", "\""},
    {"‘", "'"},  {"’", "'"},  {"【", "["}, {"】", "]"}, {"《", "<"}, {"》", ">"}, {"（", "("}, {"）", ")"},
};

constexpr std::size_t kMaxPairs = 16;
constexpr uint64_t kRepeatWindowMs = 2000;
constexpr std::string_view kDirectKeys = ",.:";
constexpr std::string_view kEnumerationComma = "、";

bool closes(char key, const std::string &closing) {
    for (const auto &closer : kClosers) {
        if (closer.key == key && closing == closer.closing) return true;
    }
    return false;
}

std::string english_form(const std::string &mark, const SessionOptions &options) {
    if (mark == kEnumerationComma) return options.enumeration_comma_slash ? "/" : "\\";
    for (const auto &form : kEnglishForms) {
        if (mark == form.chinese) return form.english;
    }
    return {};
}

bool takes_english_after(const SessionOptions &options, const std::optional<std::string> &before) {
    if (!before || before->empty()) return false;
    const char last = before->back();
    return (options.smart_punctuation_direct_digit && is_ascii_digit(last)) ||
           (options.smart_punctuation_direct_letter && is_ascii_letter(last));
}

std::optional<std::string> last_char(const std::optional<std::string> &before) {
    if (!before) return std::nullopt;
    return utf8_last_chars(*before, 1);
}

bool still_before_cursor(const std::optional<std::string> &before, const std::optional<std::string> &preceding,
                         const std::string &mark) {
    if (!before) return true;
    if (!preceding) return ends_with(*before, mark);
    if (preceding->empty()) return *before == mark;
    return ends_with(*before, *preceding + mark);
}

} // namespace

bool chinese_marks(const SessionOptions &options, bool caps_lock) {
    if (options.punctuation_lock == PunctuationLock::Chinese) return true;
    if (options.punctuation_lock == PunctuationLock::English) return false;
    return options.chinese_punctuation && options.mode != InputMode::English && !caps_lock;
}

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

std::string PunctuationPolicy::mark_for(char key, const SessionOptions &options) {
    const bool slash = options.enumeration_comma_slash;
    const bool backslash = options.enumeration_comma_backslash || !slash;
    if ((key == '/' && !slash) || (key == '\\' && !backslash)) return std::string(1, key);
    std::string mark = translate(key);
    return mark.empty() ? std::string(1, key) : mark;
}

PunctuationEdit PunctuationPolicy::press(char key, const SessionOptions &options, const PunctuationContext &context) {
    const std::optional<Converted> converted = std::exchange(converted_, std::nullopt);
    fresh_.reset();
    if (!chinese_marks(options, context.caps_lock)) return {{}, std::string(1, key), {}, false};

    const bool paired = options.paired_punctuation;
    if (paired && !context.composing && !pairs_.empty() && closes(key, pairs_.back()) &&
        (!context.after || starts_with(*context.after, pairs_.back()))) {
        pairs_.pop_back();
        return {{}, {}, {}, true};
    }

    const bool smart = options.smart_punctuation && options.mode != InputMode::Japanese;
    if (smart && options.smart_punctuation_repeat_to_chinese && !options.full_width && converted &&
        converted->key == key && context.now_ms - converted->at_ms <= kRepeatWindowMs &&
        still_before_cursor(context.before, converted->preceding, converted->english)) {
        return {converted->english, converted->chinese, {}, false};
    }
    if (smart && kDirectKeys.find(key) != std::string_view::npos && takes_english_after(options, context.before)) {
        const std::string english(1, key);
        converted_ = Converted{mark_for(key, options), english, last_char(context.before), key, context.now_ms};
        return {{}, english, {}, false};
    }
    if (paired) {
        for (const auto &pair : kPairs) {
            if (pair.key != key) continue;
            const bool wide = key == '{' && options.full_width;
            const std::string opening = wide ? "｛" : pair.opening;
            const std::string closing = wide ? "｝" : pair.closing;
            pairs_.emplace_back(closing);
            if (pairs_.size() > kMaxPairs) pairs_.erase(pairs_.begin());
            return {{}, opening, closing, false};
        }
    }

    const std::string mark = mark_for(key, options);
    if (smart && options.smart_punctuation_space_convert && !options.full_width) {
        const std::string english = english_form(mark, options);
        if (!english.empty()) fresh_ = Fresh{mark, english, last_char(context.before), key};
    }
    return {{}, mark, {}, false};
}

std::optional<PunctuationEdit> PunctuationPolicy::space(const SessionOptions &options,
                                                        const PunctuationContext &context) {
    const std::optional<Fresh> fresh = std::exchange(fresh_, std::nullopt);
    converted_.reset();
    if (!fresh || !chinese_marks(options, context.caps_lock) ||
        !still_before_cursor(context.before, fresh->preceding, fresh->chinese))
        return std::nullopt;
    converted_ = Converted{fresh->chinese, fresh->english, fresh->preceding, fresh->key, context.now_ms};
    return PunctuationEdit{fresh->chinese, fresh->english, {}, false};
}

void PunctuationPolicy::interrupt() {
    fresh_.reset();
    converted_.reset();
}

void PunctuationPolicy::forget_pairs() {
    pairs_.clear();
}

void PunctuationPolicy::forget_records() {
    interrupt();
    forget_pairs();
}

void PunctuationPolicy::reset() {
    next_double_quote_opening_ = true;
    next_single_quote_opening_ = true;
    book_title_nesting_ = 0;
    forget_records();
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
