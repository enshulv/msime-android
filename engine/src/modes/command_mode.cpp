#include "modes/local_mode.h"

#include "msime/date_formats.h"
#include "msime/resources/dictionary.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {

namespace {

constexpr size_t kShownCommands = 18;
constexpr size_t kShownDates = 20;
constexpr std::string_view kSlash = "/";

struct BuiltInCommand {
    std::vector<std::string_view> triggers;
    const char *title;
    CommandDate kind;
};

const std::vector<BuiltInCommand> &built_in_commands() {
    static const std::vector<BuiltInCommand> commands{
        {command_date_keywords(DateCategory::Date), "日期", CommandDate::Date},
        {command_date_keywords(DateCategory::Time), "时间", CommandDate::Time},
        {command_date_keywords(DateCategory::Weekday), "星期", CommandDate::Weekday},
        {{"nl", "nongli", "yinli"}, "农历", CommandDate::Lunar},
        {{"jidu"}, "季度", CommandDate::Quarter},
        {{"tianshu"}, "天数", CommandDate::DayOfYear},
        {{"daojishi"}, "倒计时", CommandDate::DayOfYear},
        {{"zhou"}, "周", CommandDate::WeekOfYear},
        {{"shengxiao", "shu"}, "生肖", CommandDate::Zodiac},
    };
    return commands;
}

bool asks_for_dates(std::string_view code) {
    const auto &triggers = built_in_commands().front().triggers;
    return std::find(triggers.begin(), triggers.end(), code) != triggers.end();
}

enum class Match { Exact, Prefix };

bool matches(std::string_view trigger, std::string_view code, Match match) {
    return match == Match::Exact ? trigger == code : trigger != code && trigger.substr(0, code.size()) == code;
}

class CommandMode : public LocalMode {
  public:
    CommandMode() : LocalMode(Guide::Command, &SchemeTraits::number_modes, &SessionOptions::command_mode) {}

  protected:
    bool lists_bare() const override { return true; }

    bool gives_up(std::string_view code, char ch) const override {
        return (code.empty() && is_ascii_digit(ch)) || (ch >= 'A' && ch <= 'Z');
    }

    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        if (code.empty()) offer(query, out, std::string(kSlash), Source::Raw);
        const size_t limit = asks_for_dates(code) ? kShownDates : kShownCommands;
        for (const Match match : {Match::Exact, Match::Prefix}) {
            add_own(query, code, match, limit, out);
            add_built_in(query, code, match, limit, out);
        }
    }

  private:
    static const std::vector<PackCommand> &own_commands(const Query &query) {
        static const std::vector<PackCommand> none;
        const Dictionary *dictionary = query.resources.dictionary;
        return dictionary && dictionary->pack_commands() ? dictionary->pack_commands()->rows() : none;
    }

    static void add(const Query &query, std::vector<Candidate> &out, size_t limit, const std::string &text,
                    const std::string &title) {
        const bool listed = std::any_of(out.begin(), out.end(), [&](const Candidate &c) { return c.text == text; });
        const size_t shown = out.size() - (!out.empty() && out.front().text == kSlash ? 1 : 0);
        if (!listed && shown < limit) offer(query, out, text, Source::DateTime, title);
    }

    static void add_own(const Query &query, std::string_view code, Match match, size_t limit,
                        std::vector<Candidate> &out) {
        for (const auto &command : own_commands(query)) {
            if (matches(command.trigger, code, match)) add(query, out, limit, command.text, command.title);
        }
    }

    static std::string title_of(const Query &query, std::string_view trigger, const char *fallback) {
        for (const auto &command : own_commands(query)) {
            if (command.trigger == trigger) return command.title;
        }
        return fallback;
    }

    static void add_built_in(const Query &query, std::string_view code, Match match, size_t limit,
                             std::vector<Candidate> &out) {
        for (const auto &command : built_in_commands()) {
            const auto found = std::find_if(command.triggers.begin(), command.triggers.end(),
                                            [&](std::string_view trigger) { return matches(trigger, code, match); });
            if (found == command.triggers.end()) continue;
            const std::string title = title_of(query, *found, command.title);
            for (const auto &text : command_date_texts(command.kind, query.now, query.resources.lunar())) {
                add(query, out, limit, text, title);
                if (match == Match::Prefix) break;
            }
        }
    }
};

} // namespace

std::unique_ptr<Mode> make_command_mode() {
    return std::make_unique<CommandMode>();
}

} // namespace msime
