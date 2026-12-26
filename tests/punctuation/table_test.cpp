#include "support.h"

#include "msime/punctuation.h"

using msime::PunctuationContext;
using msime::PunctuationLock;
using msime::PunctuationPolicy;
using msime::SessionOptions;

static std::string typed(PunctuationPolicy &policy, const SessionOptions &options, const std::string &keys) {
    std::string out;
    for (char key : keys) {
        const auto edit = policy.press(key, options, PunctuationContext{});
        out += edit.insert + edit.closing;
    }
    return out;
}

static std::string once(const SessionOptions &options, char key) {
    PunctuationPolicy policy;
    return typed(policy, options, std::string(1, key));
}

int main() {
    SessionOptions unpaired;
    unpaired.paired_punctuation = false;
    unpaired.smart_punctuation = false;

    const std::pair<char, const char *> table[] = {
        {',', "，"}, {'.', "。"}, {'?', "？"},  {'!', "！"}, {';', "；"}, {':', "："}, {'(', "（"}, {')', "）"},
        {'[', "【"}, {']', "】"}, {'\\', "、"}, {'/', "、"}, {'`', "·"},  {'$', "￥"}, {'^', "……"}, {'_', "——"},
        {'"', "“"},  {'\'', "‘"}, {'<', "《"},  {'>', "》"}, {'~', "~"},  {'@', "@"},  {'#', "#"},  {'%', "%"},
        {'&', "&"},  {'*', "*"},  {'{', "{"},   {'}', "}"},  {'-', "-"},  {'+', "+"},
    };
    for (const auto &[key, mark] : table) CHECK(once(unpaired, key) == mark);

    {
        PunctuationPolicy policy;
        CHECK(typed(policy, unpaired, "\"\"") == "“”");
        CHECK(typed(policy, unpaired, "''") == "‘’");
        CHECK(typed(policy, unpaired, "<<>>") == "《〈〉》");
    }
    {
        PunctuationPolicy policy;
        CHECK(typed(policy, unpaired, "><") == "》《");
        CHECK(typed(policy, unpaired, "<") == "〈");
    }
    {
        PunctuationPolicy policy;
        CHECK(policy.translate('/') == "、");
        CHECK(policy.is_supported('/'));
    }

    {
        SessionOptions only_backslash = unpaired;
        only_backslash.enumeration_comma_slash = false;
        CHECK(once(only_backslash, '/') == "/");
        CHECK(once(only_backslash, '\\') == "、");
        SessionOptions only_slash = unpaired;
        only_slash.enumeration_comma_backslash = false;
        CHECK(once(only_slash, '\\') == "\\");
        CHECK(once(only_slash, '/') == "、");
        SessionOptions neither = only_slash;
        neither.enumeration_comma_slash = false;
        CHECK(once(neither, '\\') == "、");
        CHECK(once(neither, '/') == "/");
    }

    {
        SessionOptions options = unpaired;
        options.mode = msime::InputMode::English;
        CHECK(!msime::chinese_marks(options, false));
        CHECK(once(options, ',') == ",");
        options.punctuation_lock = PunctuationLock::Chinese;
        CHECK(msime::chinese_marks(options, false));
        CHECK(once(options, ',') == "，");
    }
    {
        SessionOptions options = unpaired;
        options.punctuation_lock = PunctuationLock::English;
        CHECK(once(options, ',') == ",");
        CHECK(once(options, '/') == "/");
        CHECK(once(options, '"') == "\"");
    }
    {
        SessionOptions options = unpaired;
        options.chinese_punctuation = false;
        CHECK(once(options, ',') == ",");
        options.punctuation_lock = PunctuationLock::Chinese;
        CHECK(once(options, ',') == "，");
    }
    {
        SessionOptions options = unpaired;
        CHECK(msime::chinese_marks(options, false));
        CHECK(!msime::chinese_marks(options, true));
        options.punctuation_lock = PunctuationLock::Chinese;
        CHECK(msime::chinese_marks(options, true));
    }
    return report();
}
