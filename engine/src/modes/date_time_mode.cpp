#include "learning/local_order.h"
#include "modes/local_mode.h"

#include "msime/date_formats.h"
#include "msime/shuangpin/tables.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {

namespace {

constexpr size_t kMaxCode = 16;
constexpr size_t kDateHourDigits = 10;

bool is_letters(std::string_view code) {
    return std::all_of(code.begin(), code.end(), is_ascii_letter);
}

bool can_still_be_written(const std::string &code) {
    if (code.size() > kMaxCode || code.find_first_not_of("0123456789/:") != std::string::npos) return false;
    const bool slashed = code.find('/') != std::string::npos;
    const bool timed = code.find(':') != std::string::npos;
    if (slashed && timed) return false;
    if (!slashed && !timed) return code.size() <= kDateHourDigits;

    const std::vector<std::string> parts = split(code, slashed ? '/' : ':');
    const size_t head = parts.front().size();
    const bool long_head = slashed ? head == 4 : head == kDateHourDigits;
    if (head > 2 && !long_head) return false;
    const size_t most = slashed && (head == 1 || head == 2) ? 2 : 3;
    return parts.size() <= most &&
           std::all_of(parts.begin() + 1, parts.end(), [](const std::string &part) { return part.size() <= 2; });
}

struct Written {
    enum class Shape { Month, Day, Clock, Instant };

    Shape shape;
    LocalDateTime moment;
    bool seconds = false;
};

int value_or(const std::string &digits, int fallback) {
    int value = 0;
    for (char digit : digits) value = value * 10 + (digit - '0');
    return digits.empty() ? fallback : value;
}

bool read_day(const std::string &digits, LocalDateTime &moment) {
    moment.year = value_or(digits.substr(0, 4), 0);
    moment.month = value_or(digits.substr(4, 2), 0);
    moment.day = value_or(digits.substr(6, 2), 0);
    return valid_date(moment.year, moment.month, moment.day);
}

bool valid_clock(const LocalDateTime &moment) {
    return moment.hour < 24 && moment.minute < 60 && moment.second < 60;
}

std::optional<Written> parse_slashed(const std::vector<std::string> &parts, const LocalDateTime &today) {
    Written written{Written::Shape::Day, today, false};
    LocalDateTime &moment = written.moment;
    const std::string &head = parts.front();
    const bool year_first = head.empty() || head.size() == 4;
    if (parts.size() == 2 && year_first) {
        written.shape = Written::Shape::Month;
        moment.year = value_or(head, today.year);
        moment.month = value_or(parts[1], 0);
        moment.day = 1;
    } else if (parts.size() == 2) {
        moment.month = value_or(head, 0);
        moment.day = value_or(parts[1], 0);
    } else {
        moment.year = value_or(head, today.year);
        moment.month = value_or(parts[1], today.month);
        moment.day = value_or(parts[2], 0);
    }
    if (!valid_date(moment.year, moment.month, moment.day)) return std::nullopt;
    return written;
}

std::optional<Written> parse_timed(const std::vector<std::string> &parts, const LocalDateTime &today) {
    Written written{Written::Shape::Clock, today, parts.size() == 3};
    LocalDateTime &moment = written.moment;
    const std::string &head = parts.front();
    if (head.size() == kDateHourDigits) {
        written.shape = Written::Shape::Instant;
        if (!read_day(head, moment)) return std::nullopt;
        moment.hour = value_or(head.substr(8), 0);
    } else {
        moment.hour = value_or(head, 0);
    }
    moment.minute = value_or(parts[1], 0);
    moment.second = written.seconds ? value_or(parts[2], 0) : 0;
    if (!valid_clock(moment)) return std::nullopt;
    return written;
}

std::optional<Written> parse_written(const std::string &code, const LocalDateTime &today) {
    if (!can_still_be_written(code) || code.back() == '/' || code.back() == ':') return std::nullopt;
    if (code.find('/') != std::string::npos) return parse_slashed(split(code, '/'), today);
    if (code.find(':') != std::string::npos) return parse_timed(split(code, ':'), today);

    Written written{Written::Shape::Day, today, false};
    if (code.size() == kDateHourDigits) {
        return parse_timed({code, ""}, today);
    }
    if (code.size() != 8 || !read_day(code, written.moment)) return std::nullopt;
    return written;
}

std::optional<DateCategory> keyword_of(const Query &query, std::string_view code) {
    if (const auto literal = date_keyword(code)) return literal;
    if (!query.traits.shuangpin_codes) return std::nullopt;
    const ShuangpinDecode decoded = shuangpin_decode(shuangpin_profile(query.options.shuangpin), std::string(code));
    if (!decoded.complete) return std::nullopt;
    for (const auto &reading : decoded.readings) {
        if (const auto category = date_pinyin_keyword(join(reading, ""))) return category;
    }
    return std::nullopt;
}

class DateTimeMode : public LocalMode {
  public:
    DateTimeMode() : LocalMode(Guide::DateTime, &SchemeTraits::number_modes, &SessionOptions::date_time_mode) {}

  protected:
    bool takes(const ModeContext &, std::string_view code, char ch) const override {
        if (is_ascii_letter(ch)) return is_letters(code);
        return (code.empty() || !is_ascii_letter(code.front())) && can_still_be_written(std::string(code) + ch);
    }

    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        if (is_letters(code)) {
            const auto category = keyword_of(query, code);
            if (!category) return;
            add_ordered(query, out, *category);
            return;
        }
        const auto written = parse_written(std::string(code), query.now);
        if (!written) return;
        switch (written->shape) {
        case Written::Shape::Month:
            add(query, out, month_formats(written->moment.year, written->moment.month), DateCategory::Date);
            break;
        case Written::Shape::Day:
            add(query, out, day_formats(written->moment, query.resources.lunar()), DateCategory::Date);
            break;
        case Written::Shape::Clock:
            add(query, out, clock_formats(written->moment, written->seconds), DateCategory::Time);
            break;
        case Written::Shape::Instant:
            add(query, out, instant_formats(written->moment, written->seconds), DateCategory::DateTime);
            break;
        }
    }

  private:
    static void add_ordered(const Query &query, std::vector<Candidate> &out, DateCategory category) {
        std::vector<DateFormat> formats = date_time_formats(category, query.now, query.resources.lunar());
        const char *name = date_category_key(category);
        learning::arrange_dates(query.resources.user, name, formats);
        learning::fix_dates(query.resources.user, name, formats);
        for (auto &format : formats) {
            Candidate *added =
                offer(query, out, std::move(format.text), Source::DateTime, date_category_label(category));
            if (added) added->key = learning::date_key(name, format.id);
        }
    }

    static void add(const Query &query, std::vector<Candidate> &out, std::vector<std::string> texts,
                    DateCategory category) {
        for (auto &text : texts) {
            offer(query, out, std::move(text), Source::DateTime, date_category_label(category));
        }
    }
};

} // namespace

std::unique_ptr<Mode> make_date_time_mode() {
    return std::make_unique<DateTimeMode>();
}

} // namespace msime
