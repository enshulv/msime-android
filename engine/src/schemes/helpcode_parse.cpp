#include "schemes/helpcode_parse.h"

#include "msime/utf8.h"

#include <algorithm>

namespace msime {

namespace {

constexpr size_t kCodeLength = 2;

bool is_upper(char ch) {
    return ch >= 'A' && ch <= 'Z';
}

struct Scan {
    HelpcodeReading reading;
    std::vector<size_t> at;
    std::string tail_code;
    bool takes_last_key = false;
};

class Scanner {
  public:
    Scanner(const ShuangpinTyping &typing, const HelpcodeRules &rules)
        : profile_(typing.profile), rules_(rules), keys_(typing.composition.keys),
          typed_(typing.composition.literal()) {}

    Scan run() {
        size_t i = 0;
        while (i < keys_.size()) {
            const size_t next = at_boundary() ? segment(i) : i;
            if (next != i) {
                i = next;
                continue;
            }
            push(i);
            ++i;
        }
        return std::move(scan_);
    }

  private:
    bool at_boundary() const {
        const size_t length = scan_.reading.pinyin.size();
        const auto &marks = scan_.reading.marks;
        const bool coded = !marks.empty() && marks.back().at == length;
        return readable_ && length > 0 && length % 2 == 0 && !coded;
    }

    void push(size_t i) {
        std::string &pinyin = scan_.reading.pinyin;
        pinyin.push_back(keys_[i]);
        scan_.at.push_back(i);
        scan_.reading.ends.push_back(static_cast<int>(i + 1));
        if (pinyin.size() % 2 == 0) {
            readable_ = readable_ && shuangpin_complete(profile_, pinyin.substr(pinyin.size() - 2));
            scan_.reading.syllable_codes.emplace_back();
        }
    }

    void mark(size_t begin, size_t end) {
        keep(begin, end);
        scan_.reading.ends.back() = static_cast<int>(end);
    }

    void keep(size_t begin, size_t end) {
        scan_.reading.marks.push_back({scan_.reading.pinyin.size(), typed_.substr(begin, end - begin), false});
        if (end == keys_.size()) scan_.takes_last_key = true;
    }

    size_t segment(size_t i) {
        const char ch = typed_[i];
        const bool mid_upper = rules_.mid.uppercase && is_upper(ch);
        if (rules_.mid.symbol(ch) || mid_upper) return mid_segment(i, mid_upper);
        const bool tail_upper = rules_.tail.uppercase && is_upper(ch);
        if (rules_.tail.symbol(ch) || tail_upper) return tail_segment(i, tail_upper);
        return i;
    }

    size_t mid_segment(size_t i, bool uppercase) {
        std::string code;
        size_t end = uppercase ? i : i + 1;
        if (end < keys_.size() && is_ascii_letter(keys_[end])) code.push_back(keys_[end++]);
        if (!code.empty() && end < keys_.size() && is_upper(typed_[end])) code.push_back(keys_[end++]);
        scan_.reading.syllable_codes.back() = code;
        mark(i, end);
        return end;
    }

    size_t tail_segment(size_t i, bool uppercase) {
        const size_t first = uppercase ? i : i + 1;
        const auto stop = std::find_if_not(keys_.begin() + first, keys_.end(), is_ascii_letter);
        const size_t letters = static_cast<size_t>(stop - keys_.begin()) - first;
        if (stop == keys_.end() && letters <= kCodeLength) {
            scan_.tail_code = keys_.substr(first);
            keep(i, keys_.size());
            return keys_.size();
        }
        const size_t end = first + std::min(letters, kCodeLength);
        mark(i, end);
        return end;
    }

    const ShuangpinProfile &profile_;
    const HelpcodeRules &rules_;
    const std::string &keys_;
    const std::string &typed_;
    bool readable_ = true;
    Scan scan_;
};

void apply_direct_tail(const ShuangpinTyping &typing, const HelpcodeRules &rules, Scan &scan, HelpcodeSplit &split) {
    const std::string &typed = typing.composition.literal();
    const std::string &pinyin = scan.reading.pinyin;
    const size_t n = pinyin.size();
    const size_t length = n % 2 == 0 ? 2 : 1;
    if (n < 2 || (length == 2 && (n < 4 || !rules.direct_tail_double))) return;
    if (scan.at[n - 1] + 1 != typed.size() || scan.at[n - length] + length != typed.size()) return;
    const std::string base = pinyin.substr(0, n - length);
    if (!shuangpin_complete(typing.profile, base)) return;
    const auto &marks = scan.reading.marks;
    if (!marks.empty() && marks.back().at == base.size()) return;

    std::string code = pinyin.substr(n - length);
    if (!std::all_of(code.begin(), code.end(), is_ascii_letter)) return;
    if (length == 2) {
        const bool first_upper = is_upper(typed[typed.size() - 2]);
        if (!first_upper && !is_upper(typed.back())) return;
        if (first_upper) std::swap(code[0], code[1]);
    } else {
        split.prefer_second = is_upper(typed.back());
        split.literal.push_back(scan.reading);
    }
    split.code = code;
    split.takes_last_key = true;
    scan.reading.pinyin = base;
    scan.reading.ends.resize(base.size());
    scan.reading.syllable_codes.resize(base.size() / 2);
    scan.reading.marks.push_back({base.size(), typed.substr(typed.size() - length), true});
}

} // namespace

bool shuangpin_complete(const ShuangpinProfile &profile, const std::string &pinyin) {
    if (pinyin.empty() || pinyin.size() % 2 != 0) return false;
    for (size_t i = 0; i < pinyin.size(); i += 2) {
        if (shuangpin_decode_pair(profile, std::string_view(pinyin).substr(i, 2)).empty()) return false;
    }
    return true;
}

HelpcodeRules shuangpin_helpcode_rules(const SessionOptions &options) {
    HelpcodeRules rules;
    const Triggers tail{options.helpcode_backtick, options.helpcode_semicolon, options.helpcode_uppercase};
    if (options.direct_helpcode) {
        rules.direct = true;
        rules.uppercase_end = options.direct_helpcode_uppercase;
        rules.slash = options.direct_helpcode_slash || !rules.uppercase_end;
        if (options.direct_helpcode_end_trigger) rules.end = {tail.backtick, tail.semicolon, false};
        return rules;
    }
    if (options.mid_helpcode) {
        rules.mid = {options.mid_helpcode_backtick, options.mid_helpcode_semicolon, options.mid_helpcode_uppercase};
        rules.direct_tail_double = !rules.mid.uppercase;
    }
    if (!options.shuangpin_helpcode) return rules;
    if (options.helpcode_direct) {
        rules.direct_tail = true;
        return rules;
    }
    const Triggers wanted = tail.any() ? tail : Triggers{false, true, false};
    rules.tail = {wanted.backtick && !rules.mid.backtick, wanted.semicolon && !rules.mid.semicolon,
                  wanted.uppercase && !rules.mid.uppercase};
    return rules;
}

HelpcodeSplit split_shuangpin_helpcode(const ShuangpinTyping &typing) {
    const HelpcodeRules rules = shuangpin_helpcode_rules(typing.options);
    if (!typing.table.loaded()) return {};
    if (rules.direct) return split_direct_helpcode(typing, rules);

    Scan scan = Scanner(typing, rules).run();
    HelpcodeSplit split;
    split.code = scan.tail_code;
    split.takes_last_key = scan.takes_last_key;
    if (rules.direct_tail && split.code.empty()) apply_direct_tail(typing, rules, scan, split);
    if (split.code.empty() && scan.reading.marks.empty()) return {};
    split.shown = typing.composition.literal();
    split.readings.push_back(std::move(scan.reading));
    return split;
}

} // namespace msime
