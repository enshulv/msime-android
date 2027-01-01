#include "helpcode_support.h"

#include "msime/schemes/shuangpin_layout.h"
#include "msime/shuangpin/tables.h"
#include "msime/syllables.h"

#include <algorithm>

namespace {

std::string replace(std::string text, const std::string &from, const std::string &to) {
    const size_t at = text.find(from);
    if (at == std::string::npos) return "missing " + from;
    return text.replace(at, from.size(), to);
}

using Code = msime::LayoutErrorCode;

bool reports(const msime::ShuangpinLayout &layout, Code code, const std::vector<std::string> &args) {
    return std::any_of(layout.errors.begin(), layout.errors.end(), [&](const msime::LayoutError &error) {
        return error.code == code && std::all_of(args.begin(), args.end(), [&](const std::string &arg) {
                   return std::find(error.args.begin(), error.args.end(), arg) != error.args.end();
               });
    });
}

msime::ShuangpinLayout parse(const std::string &text) {
    return msime::parse_shuangpin_layout("custom/t", text);
}

void builtins_round_trip() {
    for (int i = 0; i < msime::shuangpin_scheme_count(); ++i) {
        const auto &profile = msime::shuangpin_profile(static_cast<msime::ShuangpinScheme>(i));
        const auto layout = parse(msime::shuangpin_layout_text(profile));
        for (const auto &error : layout.errors)
            std::printf("%s: %s\n", profile.name.c_str(), msime::layout_error_line(error).c_str());
        CHECK(layout.errors.empty());
        for (const auto &syllable : msime::intact_syllables()) {
            const std::string code = msime::shuangpin_encode_syllable(profile, syllable);
            if (code.size() != 2) continue;
            const auto decoded = msime::shuangpin_decode_pair(profile, code);
            CHECK(decoded.size() <= 1);
            CHECK(msime::shuangpin_decode_pair(layout.profile, code) == decoded);
        }
    }
}

void errors_follow_the_table() {
    const std::string xiaohe = msime::shuangpin_layout_text(msime::shuangpin_profile(msime::ShuangpinScheme::Xiaohe));
    CHECK(parse(xiaohe).errors.empty());
    CHECK(reports(parse(""), Code::ZeroRuleMissing, {}));
    CHECK(reports(parse(replace(xiaohe, "zh = \"v\"\n", "")), Code::InitialMissing, {"zh"}));
    const auto clash = parse(replace(xiaohe, "ch = \"i\"", "ch = \"v\""));
    CHECK(reports(clash, Code::InitialClash, {"v"}));
    CHECK(reports(clash, Code::InitialClash, {"ch"}));
    const auto lacking = parse(replace(replace(xiaohe, "\nang = \"h\"", ""), "\neng = \"g\"", ""));
    CHECK(reports(lacking, Code::FinalsMissing, {"ang", "eng"}));
    const auto no_rule = parse(replace(xiaohe, "zero_initial_rule = \"full_pinyin\"\n", ""));
    CHECK(reports(no_rule, Code::ZeroRuleMissing, {}));
    CHECK(reports(parse(replace(xiaohe, "\"full_pinyin\"", "\"x\"")), Code::ZeroRuleBad, {"x"}));
    CHECK(reports(parse(replace(xiaohe, "\nang = \"h\"", "\nang = \"s\"")), Code::SyllableMisread, {"gang"}));
    CHECK(reports(parse(replace(xiaohe, "\nang = \"h\"", "\nang = \"h")), Code::Syntax, {}));
    CHECK(reports(parse(replace(xiaohe, "\nang = \"h\"", "\nang = 3")), Code::Syntax, {}));
    CHECK(reports(parse(replace(xiaohe, "[initials]", "[initials]\nqq = \"a\"")), Code::UnknownInitial, {"qq"}));
    CHECK(reports(parse(replace(xiaohe, "[finals]", "[finals]\nzz = \"a\"")), Code::UnknownFinal, {"zz"}));
    CHECK(reports(parse(replace(xiaohe, "\nang = \"h\"", "\nang = \"hh\"")), Code::FinalBadKey, {"ang"}));
    CHECK(!parse(xiaohe + std::string(70000, '#')).errors.empty());
    std::string windows = "\xEF\xBB\xBF";
    for (char ch : xiaohe) windows += ch == '\n' ? std::string("\r\n") : std::string(1, ch);
    CHECK(parse(windows).errors.empty());
    const auto upper = parse(replace(xiaohe, "zh = \"v\"", "ZH = 'V'  # comment"));
    CHECK(upper.errors.empty());
    CHECK(msime::shuangpin_encode_syllable(upper.profile, "zhi") == "vi");
}

void zero_initial_rules() {
    const std::string base = msime::shuangpin_layout_text(msime::shuangpin_profile(msime::ShuangpinScheme::Xiaohe));
    const std::string table = base.substr(0, base.find("[zero_initials]"));
    const struct {
        const char *rule, *a, *ang, *ai, *er;
    } rows[] = {{"o", "oa", "oh", "od", "or"},
                {"a", "aa", "ah", "ad", "ar"},
                {"first_letter", "aa", "ah", "ad", "er"},
                {"full_pinyin", "aa", "ah", "ai", "er"}};
    for (const auto &row : rows) {
        const auto layout = parse(replace(table, "\"full_pinyin\"", std::string("\"") + row.rule + "\""));
        CHECK(layout.errors.empty());
        CHECK(msime::shuangpin_encode_syllable(layout.profile, "a") == row.a);
        CHECK(msime::shuangpin_encode_syllable(layout.profile, "ang") == row.ang);
        CHECK(msime::shuangpin_encode_syllable(layout.profile, "ai") == row.ai);
        CHECK(msime::shuangpin_encode_syllable(layout.profile, "er") == row.er);
    }
}

void session_uses_the_custom_layout(int argc, char **argv) {
    Fixture fixture(argc, argv, "shuangpin_layout");
    MsimeSession *s = fixture.s;
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    std::string text = msime::shuangpin_layout_text(msime::shuangpin_profile(msime::ShuangpinScheme::Xiaohe));
    text = replace(replace(text, "\niao = \"n\"", "\niao = \"b\""), "\nin = \"b\"", "\nin = \"n\"");

    type_keys(s, "nihc");
    CHECK(msime_load_shuangpin_layout(s, "custom/mine", text.c_str()) == 0);
    CHECK(msime_set_option_text_by_key(s, "android.shuangpin_custom", "custom/mine") == 1);
    CHECK(msime_composing(s) == 0);
    type_keys(s, "xnxn");
    CHECK(std::string(msime_preedit_full(s)) == "xin'xin");
    CHECK(std::string(msime_preedit(s)) == "xnxn");
    CHECK(position_of(s, "信心") >= 0);

    CHECK(msime_load_shuangpin_layout(s, "custom/bad", "zero_initial_rule = 1") > 0);
    CHECK(std::string(msime_shuangpin_layout_error(s, 0)).empty() == false);
    CHECK(msime_set_option_text_by_key(s, "android.shuangpin_custom", "custom/bad") == 1);
    type_keys(s, "nihc");
    CHECK(top(s) == "你好");

    CHECK(msime_set_option_text_by_key(s, "android.shuangpin_custom", "") == 1);
    type_keys(s, "bxnihc");
    CHECK(std::string(msime_preedit_full(s)) == "bx'ni'hao");
    type_keys(s, "bxnih");
    CHECK(std::string(msime_preedit_full(s)) == "bx'ni'h");
    CHECK(std::string(msime_preedit_split(s)) == "bx'ni'h");
    type_keys(s, "nihcu");
    CHECK(std::string(msime_preedit_full(s)) == "ni'hao'sh");
    CHECK(std::string(msime_preedit_split(s)) == "ni'hc'u");
    type_keys(s, "aayi");
    CHECK(std::string(msime_preedit_full(s)) == "a'yi");
    type_keys(s, "uiui");
    CHECK(std::string(msime_preedit_full(s)) == "shi'shi");
    CHECK(std::string(msime_preedit(s)) == "uiui");
    msime_set_scheme(s, 0);
    type_keys(s, "nihao");
    CHECK(std::string(msime_preedit_full(s)) == std::string(msime_preedit(s)));
    CHECK(std::string(msime_preedit_split(s)) == std::string(msime_preedit(s)));
}

} // namespace

int main(int argc, char **argv) {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    builtins_round_trip();
    errors_follow_the_table();
    zero_initial_rules();
    session_uses_the_custom_layout(argc, argv);
    return report();
}
