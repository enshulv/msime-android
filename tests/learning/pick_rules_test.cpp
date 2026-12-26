#include "learning/pick_rules.h"
#include "msime/learning/user_data.h"
#include "store_support.h"

#include <string>

using namespace store_test;

namespace {

msime::Candidate quanpin(const std::string &key, const std::string &text) {
    msime::Candidate candidate;
    candidate.key = key;
    candidate.text = text;
    candidate.source = msime::Source::Quanpin;
    return candidate;
}

void stored(UserData &data, const std::string &key, const std::string &text, Origin origin) {
    data.words().commit({EntryRecord{{msime::DictionaryKind::Pinyin, key, text}, kWeightUnit, 0, origin, 0}});
}

} // namespace

int main() {
    auto files = memory();
    auto data = UserData::open("u", files, {});
    stored(*data, "ni'hao'ya", "你好呀", Origin::Temporary);
    stored(*data, "ni'hao", "你好", Origin::Temporary);
    stored(*data, "shi'jie'guan", "世界观", Origin::Added);
    const auto counted = [&](msime::InputScheme scheme, const std::string &key, const std::string &text) {
        return personal_word(scheme, data->words(), quanpin(key, text)).has_value();
    };

    CHECK(!counted(msime::InputScheme::Quanpin, "ni'hao'ya", "你好呀"));
    CHECK(!counted(msime::InputScheme::Shuangpin, "ni'hao'ya", "你好呀"));
    CHECK(counted(msime::InputScheme::NineKey, "ni'hao'ya", "你好呀"));
    CHECK(counted(msime::InputScheme::Quanpin, "ni'hao", "你好"));
    CHECK(counted(msime::InputScheme::Quanpin, "shi'jie'guan", "世界观"));
    return report();
}
