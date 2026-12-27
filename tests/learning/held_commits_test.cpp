#include "store_support.h"

#include "msime/learning/user_data.h"

#include <stdexcept>

namespace {

using msime::DictionaryKind;
using msime::UserDictionary;
using namespace store_test;

EntryRecord word(const char *text) {
    return {{DictionaryKind::Pinyin, "ni'hao", text}, kWeightUnit, 0, Origin::Added, 1};
}

void commits_after_an_abandoned_hold_still_reach_the_disk() {
    const auto files = memory();
    {
        auto data = UserData::open("u", files, {});
        try {
            const UserDictionary::Holding holding(data->words());
            data->words().commit({word("拟好")});
            throw std::runtime_error("abandoned");
        } catch (const std::runtime_error &) {
        }
        CHECK(data->words().commit({word("你号")}));
        const auto reopened = UserData::open("u", files, {});
        CHECK(reopened->words().live(DictionaryKind::Pinyin, "ni'hao", "拟好") != nullptr);
        CHECK(reopened->words().live(DictionaryKind::Pinyin, "ni'hao", "你号") != nullptr);
    }
}

} // namespace

int main() {
    commits_after_an_abandoned_hold_still_reach_the_disk();
    return report();
}
