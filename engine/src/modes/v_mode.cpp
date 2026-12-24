#include "msime/modes/v_mode.h"

#include "modes/mode.h"
#include "msime/utf8.h"

#include <cmath>
#include <cstdio>
#include <cstdlib>

namespace msime {

std::string chinese_number(int64_t value) {
    static const char *digits[] = {"零", "一", "二", "三", "四", "五", "六", "七", "八", "九"};
    static const char *units[] = {"", "十", "百", "千", "万", "十", "百", "千", "亿"};
    if (value == 0) return "零";
    bool negative = value < 0;
    uint64_t v = negative ? static_cast<uint64_t>(-value) : static_cast<uint64_t>(value);
    std::string out;
    std::vector<int> parts;
    while (v > 0) {
        parts.push_back(static_cast<int>(v % 10));
        v /= 10;
    }
    bool need_zero = false;
    for (int i = static_cast<int>(parts.size()) - 1; i >= 0; --i) {
        int d = parts[i];
        if (d == 0) {
            need_zero = true;
            // 万/亿 section boundary: keep the unit even after zeros
            if (i == 4 || i == 8) {
                if (!out.empty()) {
                    out += units[i];
                    need_zero = false;
                }
            }
            continue;
        }
        if (need_zero && !out.empty()) out += "零";
        need_zero = false;
        out += digits[d];
        out += units[i];
    }
    if (negative) out = "负" + out;
    return out;
}

std::string financial_number(int64_t value) {
    static const char *digits[] = {"零", "壹", "贰", "叁", "肆", "伍", "陆", "柒", "捌", "玖"};
    static const char *units[] = {"", "拾", "佰", "仟", "万", "拾", "佰", "仟", "亿"};
    if (value == 0) return "零";
    uint64_t v = static_cast<uint64_t>(value);
    std::vector<int> parts;
    while (v > 0) {
        parts.push_back(static_cast<int>(v % 10));
        v /= 10;
    }
    std::string out;
    bool need_zero = false;
    for (int i = static_cast<int>(parts.size()) - 1; i >= 0; --i) {
        int d = parts[i];
        if (d == 0) {
            need_zero = true;
            continue;
        }
        if (need_zero && !out.empty()) out += "零";
        need_zero = false;
        out += digits[d];
        out += units[i];
    }
    return out;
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

std::vector<LocalCandidate> query_v_mode(const std::string &input_after_v) {
    std::vector<LocalCandidate> out;
    if (input_after_v.empty()) return out;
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
        if (!int_part.empty() && int_part.size() <= 9) {
            int64_t iv = std::atoll(int_part.c_str());
            out.push_back({chinese_number(iv), "中文数字"});
            out.push_back({financial_number(iv), "大写数字"});
        }
    }
    return out;
}

namespace {

bool enabled(const SessionOptions &options) {
    return options.v_mode_enabled && options.scheme != InputScheme::NineKey && options.mode == InputMode::Chinese;
}

class VMode : public Mode {
  public:
    bool extends(const SessionOptions &options, const std::string &raw, char ch) const override {
        return enabled(options) && options.scheme != InputScheme::Zhuyin && !raw.empty() && raw[0] == 'v' &&
               (is_ascii_digit(ch) || std::string("+-*/%^().").find(ch) != std::string::npos);
    }

    bool query(const Query &query, std::vector<Candidate> &out) const override {
        const std::string &raw = query.raw;
        if (!enabled(query.options) || raw.size() < 2 || raw[0] != 'v') return false;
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
