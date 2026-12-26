#include "arrangement/fixed_positions.h"
#include "support.h"

#include <string>
#include <vector>

using namespace msime;

static std::vector<Candidate> listed(const std::vector<std::string> &texts, const std::string &key) {
    std::vector<Candidate> out;
    for (const auto &text : texts) {
        Candidate candidate;
        candidate.text = text;
        candidate.key = key;
        candidate.source = source::kQuanpin;
        out.push_back(candidate);
    }
    return out;
}

static std::string arranged(std::vector<Candidate> list, const UserDictionary &user, const std::string &input) {
    arrangement::mark_fixed(list, &user, input, DictionaryKind::Pinyin);
    arrangement::place_fixed(list);
    std::string out;
    for (const auto &candidate : list) out += (out.empty() ? "" : " ") + candidate.text;
    return out;
}

static void fix(UserDictionary &user, const std::string &input, const std::string &key, const std::string &text,
                int position) {
    user.commit({learning::FixRecord{{DictionaryKind::Pinyin, input}, key, text, position}});
}

int main() {
    const std::vector<std::string> words = {"公式", "共识", "公示", "攻势", "公事", "工时"};
    const std::string key = "gong'shi";
    UserDictionary user;

    fix(user, "gongshi", key, "工时", 2);
    CHECK(arranged(listed(words, key), user, "gongshi") == "公式 工时 共识 公示 攻势 公事");
    CHECK(arranged(listed(words, key), user, "gs") == "公式 共识 公示 攻势 公事 工时");

    fix(user, "gongshi", key, "公示", 2);
    CHECK(arranged(listed(words, key), user, "gongshi") == "公式 公示 共识 攻势 公事 工时");

    fix(user, "gongshi", key, "公式", 5);
    CHECK(arranged(listed({"公式", "共识", "公示", "攻势", "公事"}, key), user, "gongshi") ==
          "共识 公示 攻势 公事 公式");
    CHECK(arranged(listed({"公式", "共识"}, key), user, "gongshi") == "共识 公式");

    auto upper = listed({"Gongshi", "公式", "共识", "公示"}, key);
    upper.front().source = source::kRaw;
    CHECK(arranged(upper, user, "gongshi") == "Gongshi 共识 公示 公式");

    auto traditional = listed({"公式", "工時"}, key);
    traditional.back().word = "工时";
    fix(user, "gongshi", key, "工时", 1);
    CHECK(arranged(traditional, user, "gongshi") == "工時 公式");

    fix(user, "a", "a", "嗄", 2);
    CHECK(arranged(listed({"啊", "阿"}, "a"), user, "a") == "啊 嗄 阿");
    fix(user, "ai", "ai", "嗳", 2);
    CHECK(arranged(listed({"爱", "哎"}, "ai"), user, "ai") == "爱 哎");

    return report();
}
