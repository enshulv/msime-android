#include "msime/modes/v_mode.h"

#include "modes/local_mode.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <optional>

namespace msime {

namespace {

constexpr size_t kMaxExpression = 256;
constexpr size_t kMaxIntegerDigits = 15;
constexpr int kFractionDigits = 12;
constexpr int kSignificantDigits = 15;
constexpr int kCentDigits = 2;
constexpr int kSmallestPlainExponent = -6;
constexpr int kFirstScientificExponent = 16;
constexpr const char *kOperators = "+-*/%^().";
constexpr const char *kAmount = "金额";

class ExprParser {
  public:
    explicit ExprParser(const std::string &text) : text_(text) {}

    std::optional<double> parse() {
        const double value = sum();
        if (!ok_ || peek() != '\0' || pos_ != text_.size() || !std::isfinite(value)) return std::nullopt;
        return value;
    }

  private:
    char peek() {
        while (pos_ < text_.size() && text_[pos_] == ' ') ++pos_;
        return pos_ < text_.size() ? text_[pos_] : '\0';
    }

    bool eat(char ch) {
        if (peek() != ch) return false;
        ++pos_;
        return true;
    }

    double fail() {
        ok_ = false;
        return 0;
    }

    double sum() {
        double value = product();
        while (ok_) {
            if (eat('+')) {
                value = added(value, product());
            } else if (eat('-')) {
                value = added(value, -product());
            } else {
                break;
            }
        }
        return value;
    }

    static double added(double left, double right) {
        const double sum = left + right;
        const double larger = std::max(std::fabs(left), std::fabs(right));
        if (larger == 0 || !std::isfinite(sum)) return sum;
        const int decimals = kSignificantDigits - 1 - static_cast<int>(std::floor(std::log10(larger)));
        if (decimals <= 0) return sum;
        const double unit = std::pow(10.0, decimals);
        return std::isfinite(sum * unit) ? std::round(sum * unit) / unit : sum;
    }

    double product() {
        double value = power();
        while (ok_) {
            if (eat('*')) {
                value *= power();
                continue;
            }
            const bool divide = eat('/');
            if (!divide && !eat('%')) break;
            const double right = power();
            if (right == 0) return fail();
            value = divide ? value / right : std::fmod(value, right);
        }
        return value;
    }

    double power() {
        const bool is_signed = peek() == '+' || peek() == '-';
        const double base = unary();
        if (!eat('^')) return base;
        if (is_signed) return fail();
        const double exponent = unary();
        if (peek() == '^') return fail();
        return std::pow(base, exponent);
    }

    double unary() {
        bool negative = false;
        while (peek() == '+' || peek() == '-') negative ^= text_[pos_++] == '-';
        const double value = primary();
        return negative ? -value : value;
    }

    bool digits() {
        const size_t start = pos_;
        while (pos_ < text_.size() && is_ascii_digit(text_[pos_])) ++pos_;
        return pos_ > start;
    }

    double primary() {
        if (eat('(')) {
            const double value = sum();
            return eat(')') ? value : fail();
        }
        const size_t start = pos_;
        if (!digits()) return fail();
        if (pos_ < text_.size() && text_[pos_] == '.') {
            ++pos_;
            if (!digits()) return fail();
        }
        return std::strtod(text_.substr(start, pos_ - start).c_str(), nullptr);
    }

    const std::string &text_;
    size_t pos_ = 0;
    bool ok_ = true;
};

std::string format_number(double value) {
    if (value == 0) return "0";
    char buffer[64];
    const int integer_digits = static_cast<int>(std::floor(std::log10(std::fabs(value)))) + 1;
    const int significant = std::clamp(integer_digits + kCentDigits, kFractionDigits, kSignificantDigits);
    std::snprintf(buffer, sizeof(buffer), "%.*e", significant - 1, std::fabs(value));
    const std::string scientific = buffer;
    const size_t mark = scientific.find('e');
    std::string digits = scientific.substr(0, 1) + scientific.substr(2, mark - 2);
    const int exponent = std::atoi(scientific.c_str() + mark + 1);
    digits.erase(digits.find_last_not_of('0') + 1);

    const std::string sign = value < 0 ? "-" : "";
    if (exponent < kSmallestPlainExponent || exponent >= kFirstScientificExponent) {
        std::string mantissa = digits.substr(0, 1);
        if (digits.size() > 1) mantissa += "." + digits.substr(1);
        return sign + mantissa + "e" + std::to_string(exponent);
    }
    if (exponent < 0) return sign + "0." + std::string(static_cast<size_t>(-exponent - 1), '0') + digits;
    const size_t integer = static_cast<size_t>(exponent) + 1;
    if (digits.size() <= integer) return sign + digits + std::string(integer - digits.size(), '0');
    return sign + digits.substr(0, integer) + "." + digits.substr(integer);
}

struct Decimal {
    bool negative = false;
    std::string integer;
    std::string fraction;
};

std::optional<Decimal> parse_decimal(std::string text) {
    Decimal out;
    if (!text.empty() && text.front() == '-') {
        out.negative = true;
        text.erase(0, 1);
    }
    const size_t dot = text.find('.');
    out.integer = text.substr(0, dot);
    if (dot != std::string::npos) out.fraction = text.substr(dot + 1);
    const auto all_digits = [](const std::string &part) {
        return !part.empty() && part.find_first_not_of("0123456789") == std::string::npos;
    };
    if (!all_digits(out.integer) || (dot != std::string::npos && !all_digits(out.fraction))) return std::nullopt;
    out.integer.erase(0, std::min(out.integer.find_first_not_of('0'), out.integer.size() - 1));
    return out;
}

void add(std::vector<LocalCandidate> &out, std::string text, const char *annotation) {
    if (text.empty()) return;
    for (const auto &existing : out) {
        if (existing.text == text) return;
    }
    out.push_back({std::move(text), annotation});
}

void add_words(std::vector<LocalCandidate> &out, const Decimal &number) {
    const int64_t integer = std::strtoll(number.integer.c_str(), nullptr, 10);
    const std::string sign = number.negative ? "负" : "";
    std::string financial = sign + financial_number(integer);
    std::string plain = sign + chinese_number(integer);
    if (!number.fraction.empty()) {
        financial += "点" + financial_digits(number.fraction);
        plain += "点" + chinese_digits(number.fraction);
    }
    add(out, financial, "大写数字");
    add(out, plain, "中文数字");
    if (!number.negative) add(out, chinese_amount(number.integer, number.fraction), kAmount);
}

void add_number(std::vector<LocalCandidate> &out, const Decimal &number) {
    if (number.integer.size() > kMaxIntegerDigits) return;
    add_words(out, number);
    if (!number.fraction.empty()) return;
    const long long value = std::strtoll(number.integer.c_str(), nullptr, 10);
    if (value <= 3999) add(out, roman_number(static_cast<int>(value)), "罗马数字");
    if (number.integer.size() >= 4) add(out, grouped_digits(number.integer), "千分位");
}

std::string normalized(const std::string &input) {
    std::string out;
    for (size_t i = 0; i < input.size();) {
        const uint32_t cp = utf8_next(input, i);
        if (cp == 0xFF0B)
            out += '+';
        else if (cp == 0xFF0D || cp == 0x2212)
            out += '-';
        else if (cp == 0xD7)
            out += '*';
        else if (cp == 0xF7)
            out += '/';
        else if (cp == 0xFF08)
            out += '(';
        else if (cp == 0xFF09)
            out += ')';
        else if (cp < 0x80)
            out += static_cast<char>(cp);
        else
            return {};
    }
    return out;
}

class VMode : public LocalMode {
  public:
    VMode() : LocalMode(Guide::V, &SchemeTraits::number_modes, &SessionOptions::v_mode_enabled) {}

  protected:
    bool lowercase_guide(const ModeContext &context) const override { return context.traits.lowercase_v; }

    bool owns(std::string_view code) const override {
        return !code.empty() && (is_ascii_digit(code.front()) || code.front() == '(');
    }

    bool takes(const ModeContext &, std::string_view code, char ch) const override {
        if (code.empty()) return is_ascii_digit(ch) || ch == '(';
        return owns(code) && (is_ascii_digit(ch) || std::string_view(kOperators).find(ch) != std::string_view::npos);
    }

    std::optional<size_t> choose(std::string_view code, const std::vector<Candidate> &candidates,
                                 char ch) const override {
        if (!owns(code)) return std::nullopt;
        if (is_ascii_letter(ch)) return static_cast<size_t>((ch | 0x20) - 'a');
        if (ch != '$') return std::nullopt;
        for (size_t i = 0; i < candidates.size(); ++i) {
            if (candidates[i].annotation == kAmount) return i;
        }
        return candidates.size();
    }

    SpaceAction confirm(const std::vector<Candidate> &candidates) const override {
        return candidates.empty() ? SpaceAction::CommitRaw : SpaceAction::SelectFirst;
    }

    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        for (auto &item : query_v_mode(std::string(code))) {
            offer(query, out, std::move(item.text), Source::VMode, std::move(item.annotation));
        }
    }
};

} // namespace

bool evaluate_expression(const std::string &expr, double *result, std::string *formatted) {
    if (expr.empty() || expr.size() > kMaxExpression) return false;
    const std::optional<double> value = ExprParser(expr).parse();
    if (!value) return false;
    if (result) *result = *value;
    if (formatted) *formatted = format_number(*value);
    return true;
}

std::vector<LocalCandidate> query_v_mode(const std::string &input_after_v) {
    std::vector<LocalCandidate> out;
    if (input_after_v.empty() || input_after_v.size() > kMaxExpression) return out;
    if (const std::optional<Decimal> number = parse_decimal(input_after_v); number && !number->negative) {
        add_number(out, *number);
        return out;
    }
    const std::string expression = normalized(input_after_v);
    std::string result;
    if (!evaluate_expression(expression, nullptr, &result)) return out;
    add(out, result, "计算");
    add(out, expression + "=" + result, "算式");
    if (result.find('e') != std::string::npos) return out;
    const std::optional<Decimal> number = parse_decimal(result);
    if (number && number->integer.size() <= kMaxIntegerDigits) add_words(out, *number);
    return out;
}

std::unique_ptr<Mode> make_v_mode() {
    return std::make_unique<VMode>();
}

} // namespace msime
