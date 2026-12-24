#include "msime/modes/v_mode.h"

#include "modes/mode.h"
#include "msime/utf8.h"

#include <cmath>
#include <cstdio>
#include <cstdlib>

namespace msime {

namespace {

struct NumberStyle {
    const char *digits[10];
    const char *units[4];
};

constexpr NumberStyle kPlain{{"零", "一", "二", "三", "四", "五", "六", "七", "八", "九"}, {"", "十", "百", "千"}};
constexpr NumberStyle kFinancial{{"零", "壹", "贰", "叁", "肆", "伍", "陆", "柒", "捌", "玖"}, {"", "拾", "佰", "仟"}};

std::string read_section(uint64_t value, const NumberStyle &style) {
    std::string out;
    bool need_zero = false;
    uint64_t scale = 1000;
    for (int position = 3; position >= 0; --position, scale /= 10) {
        const uint64_t digit = value / scale % 10;
        if (digit == 0) {
            need_zero = !out.empty();
            continue;
        }
        if (need_zero) out += style.digits[0];
        need_zero = false;
        out += style.digits[digit];
        out += style.units[position];
    }
    return out;
}

std::string read_number(uint64_t value, const NumberStyle &style) {
    if (value < 10000) return read_section(value, style);
    const uint64_t unit = value >= 100000000 ? 100000000 : 10000;
    std::string out = read_number(value / unit, style) + (unit == 10000 ? "万" : "亿");
    const uint64_t rest = value % unit;
    if (rest == 0) return out;
    if (rest < unit / 10) out += style.digits[0];
    return out + read_number(rest, style);
}

std::string signed_number(int64_t value, const NumberStyle &style) {
    if (value == 0) return style.digits[0];
    const uint64_t magnitude = value < 0 ? 0 - static_cast<uint64_t>(value) : static_cast<uint64_t>(value);
    return (value < 0 ? "负" : "") + read_number(magnitude, style);
}

} // namespace

std::string chinese_number(int64_t value) {
    std::string out = signed_number(value, kPlain);
    const std::string leading = "一十";
    const size_t start = value < 0 ? std::string("负").size() : 0;
    if (out.compare(start, leading.size(), leading) == 0) out.erase(start, std::string("一").size());
    return out;
}

std::string financial_number(int64_t value) {
    return signed_number(value, kFinancial);
}

namespace {

class ExprParser {
  public:
    explicit ExprParser(const std::string &text) : text_(text) {}
    bool parse(double *out) {
        skip();
        if (pos_ >= text_.size()) return false;
        double value = expr();
        skip();
        if (pos_ != text_.size() || !ok_) return false;
        *out = value;
        return true;
    }

  private:
    void skip() {
        while (pos_ < text_.size() && text_[pos_] == ' ') ++pos_;
    }
    char peek() {
        skip();
        return pos_ < text_.size() ? text_[pos_] : '\0';
    }
    bool eat(char ch) {
        if (peek() == ch) {
            ++pos_;
            return true;
        }
        return false;
    }
    double expr() {
        double value = term();
        while (ok_) {
            char c = peek();
            if (c == '+') {
                ++pos_;
                value += term();
            } else if (c == '-') {
                ++pos_;
                value -= term();
            } else {
                break;
            }
        }
        return value;
    }
    double term() {
        double value = factor();
        while (ok_) {
            char c = peek();
            if (c == '*') {
                ++pos_;
                value *= factor();
            } else if (c == '/') {
                ++pos_;
                double rhs = factor();
                if (rhs == 0) {
                    ok_ = false;
                    return 0;
                }
                value /= rhs;
            } else if (c == '%') {
                ++pos_;
                double rhs = factor();
                if (rhs == 0) {
                    ok_ = false;
                    return 0;
                }
                value = std::fmod(value, rhs);
            } else {
                break;
            }
        }
        return value;
    }
    double factor() {
        double base = unary();
        if (eat('^')) {
            double exponent = factor();
            return std::pow(base, exponent);
        }
        return base;
    }
    double unary() {
        char c = peek();
        if (c == '-') {
            ++pos_;
            return -unary();
        }
        if (c == '+') {
            ++pos_;
            return unary();
        }
        return primary();
    }
    double primary() {
        if (eat('(')) {
            double value = expr();
            if (!eat(')')) ok_ = false;
            return value;
        }
        size_t start = pos_;
        bool has_digit = false;
        while (pos_ < text_.size() && (std::isdigit(static_cast<unsigned char>(text_[pos_])) || text_[pos_] == '.')) {
            if (std::isdigit(static_cast<unsigned char>(text_[pos_]))) has_digit = true;
            ++pos_;
        }
        if (!has_digit) {
            ok_ = false;
            return 0;
        }
        return std::atof(text_.substr(start, pos_ - start).c_str());
    }

    const std::string &text_;
    size_t pos_ = 0;
    bool ok_ = true;
};

std::string format_number(double value) {
    if (std::isfinite(value) && std::fabs(value - std::round(value)) < 1e-9 && std::fabs(value) < 1e15) {
        char buf[64];
        std::snprintf(buf, sizeof(buf), "%lld", static_cast<long long>(std::llround(value)));
        return buf;
    }
    char buf[64];
    std::snprintf(buf, sizeof(buf), "%.10g", value);
    return buf;
}

} // namespace

bool evaluate_expression(const std::string &expr, double *result, std::string *formatted) {
    if (expr.empty()) return false;
    ExprParser parser(expr);
    double value = 0;
    if (!parser.parse(&value)) return false;
    if (result) *result = value;
    if (formatted) *formatted = format_number(value);
    return true;
}

namespace {

bool too_long_to_convert(const std::string &input) {
    constexpr size_t kMaxIntegerDigits = 15;
    if (input.find_first_not_of("0123456789") != std::string::npos) return false;
    const size_t first = input.find_first_not_of('0');
    return first != std::string::npos && input.size() - first > kMaxIntegerDigits;
}

} // namespace

std::vector<LocalCandidate> query_v_mode(const std::string &input_after_v) {
    std::vector<LocalCandidate> out;
    if (input_after_v.empty() || too_long_to_convert(input_after_v)) return out;
    std::string expr = input_after_v;
    // Replace common Chinese/full-width operators.
    std::string normalized;
    for (size_t i = 0; i < expr.size();) {
        size_t pos = i;
        uint32_t cp = utf8_next(expr, pos);
        if (cp == 0xFF0B)
            normalized += '+';
        else if (cp == 0xFF0D || cp == 0x2212)
            normalized += '-';
        else if (cp == 0xD7 || cp == '*')
            normalized += '*';
        else if (cp == 0xF7)
            normalized += '/';
        else if (cp == 0xFF08)
            normalized += '(';
        else if (cp == 0xFF09)
            normalized += ')';
        else if (cp < 0x80)
            normalized += static_cast<char>(cp);
        else {
            normalized.clear();
            break;
        }
        i = pos;
    }
    double value = 0;
    std::string formatted;
    if (!normalized.empty() && evaluate_expression(normalized, &value, &formatted)) {
        out.push_back({formatted, "计算"});
        if (value == std::floor(value) && std::fabs(value) < 1e15) {
            int64_t iv = static_cast<int64_t>(value);
            out.push_back({chinese_number(iv), "中文数字"});
            out.push_back({financial_number(iv), "大写数字"});
        }
        return out;
    }
    // Pure digits -> number conversions.
    bool all_digits = true;
    for (char ch : input_after_v) {
        if (!std::isdigit(static_cast<unsigned char>(ch)) && ch != '.') all_digits = false;
    }
    if (all_digits) {
        std::string int_part = input_after_v.substr(0, input_after_v.find('.'));
        if (!int_part.empty() && int_part.size() <= 15) {
            int64_t iv = std::atoll(int_part.c_str());
            out.push_back({chinese_number(iv), "中文数字"});
            out.push_back({financial_number(iv), "大写数字"});
        }
    }
    return out;
}

namespace {

bool enabled(const SessionOptions &options, const SchemeTraits &traits) {
    return options.v_mode_enabled && traits.v_mode && options.mode == InputMode::Chinese;
}

bool led_by_v(const SchemeTraits &traits, const CompositionView &composition) {
    const std::string &raw = composition.keys;
    return !raw.empty() && raw[0] == 'v' && (!traits.v_mode_uppercase || composition.literal()[0] == 'V');
}

class VMode : public Mode {
  public:
    bool extends(const SessionOptions &options, const SchemeTraits &traits, const CompositionView &composition,
                 char ch) const override {
        return enabled(options, traits) && traits.v_mode_keys && led_by_v(traits, composition) &&
               (is_ascii_digit(ch) || std::string("+-*/%^().").find(ch) != std::string::npos);
    }

    bool query(const Query &query, std::vector<Candidate> &out) const override {
        const std::string &raw = query.composition.keys;
        if (!enabled(query.options, query.traits) || raw.size() < 2 || !led_by_v(query.traits, query.composition))
            return false;
        int index = 0;
        for (const auto &item : query_v_mode(raw.substr(1))) {
            out.push_back(Candidate{item.text, raw, source::kVMode, item.annotation, 100.0 - index * 0.1,
                                    static_cast<int>(raw.size()), true, 0, false});
            ++index;
        }
        return !out.empty();
    }
};

} // namespace

std::unique_ptr<Mode> make_v_mode() {
    return std::make_unique<VMode>();
}

} // namespace msime
