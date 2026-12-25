#include "msime/numerals.h"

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

std::string read_digits(std::string_view digits, const NumberStyle &style) {
    std::string out;
    for (char digit : digits) {
        if (digit >= '0' && digit <= '9') out += style.digits[digit - '0'];
    }
    return out;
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

std::string chinese_digits(std::string_view digits) {
    return read_digits(digits, kPlain);
}

std::string financial_digits(std::string_view digits) {
    return read_digits(digits, kFinancial);
}

std::string chinese_amount(std::string_view integer, std::string_view fraction) {
    const auto digit_at = [&](size_t index) { return index < fraction.size() ? fraction[index] - '0' : 0; };
    int64_t fen = std::strtoll(std::string(integer).c_str(), nullptr, 10) * 100 + digit_at(0) * 10 + digit_at(1);
    if (digit_at(2) >= 5) ++fen;
    const int64_t yuan = fen / 100;
    const int jiao = static_cast<int>(fen / 10 % 10);
    const int cent = static_cast<int>(fen % 10);

    std::string out;
    if (yuan > 0 || (jiao == 0 && cent == 0)) out = financial_number(yuan) + "元";
    if (jiao == 0 && cent == 0) return out + "整";
    if (jiao > 0) {
        out += std::string(kFinancial.digits[jiao]) + "角";
    } else if (yuan > 0) {
        out += kFinancial.digits[0];
    }
    if (cent > 0) out += std::string(kFinancial.digits[cent]) + "分";
    return out;
}

std::string roman_number(int value) {
    constexpr struct {
        int value;
        const char *text;
    } kSymbols[] = {{1000, "M"}, {900, "CM"}, {500, "D"}, {400, "CD"}, {100, "C"}, {90, "XC"}, {50, "L"},
                    {40, "XL"},  {10, "X"},   {9, "IX"},  {5, "V"},    {4, "IV"},  {1, "I"}};
    std::string out;
    if (value < 1 || value > 3999) return out;
    for (const auto &symbol : kSymbols) {
        while (value >= symbol.value) {
            out += symbol.text;
            value -= symbol.value;
        }
    }
    return out;
}

std::string grouped_digits(std::string_view digits) {
    std::string out;
    for (size_t i = 0; i < digits.size(); ++i) {
        if (i && (digits.size() - i) % 3 == 0) out += ',';
        out += digits[i];
    }
    return out;
}

} // namespace msime
