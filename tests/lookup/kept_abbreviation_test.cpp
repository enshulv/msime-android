#include "language_support.h"
#include "msime/capi/language_model.h"
#include "support.h"

#include <sstream>
#include <string>

namespace {

struct Written {
    const char *keys;
    const char *text;
};

constexpr Written kAbbreviated[] = {
    {"womenmtjm", "我们明天见面"},
    {"xiexiendbzh", "谢谢你的帮助"},
    {"haojiubjl", "好久不见了"},
    {"jintianwshbhj", "今天晚上不回家"},
    {"kuaidyjdaole", "快递已经到了"},
    {"wyjxiabanle", "我已经下班了"},
    {"mingtxwkaihui", "明天下午开会"},
    {"nizenmehmsjiao", "你怎么还没睡觉"},
    {"jintiandtqzhenhao", "今天的天气真好"},
    {"wzjlidengni", "我在家里等你"},
    {"nzmhaimeishuijiao", "你怎么还没睡觉"},
    {"wjdkeyizaigaigai", "我觉得可以再改改"},
};

struct Touched {
    const char *letters;
    const char *near;
    const char *text;
};

constexpr Touched kTouched[] = {
    {"qukanysl", "w0,a0,e0;i68,y0,o0;j7,l1,m0;s68,z0,d0;b4,m1,j0;t68,g6,h0;a46,z20,d0;k68,m13,j0", "去看医生了"},
    {"wydjinzhang",
     "e68,q0,s0;u6,t1,h0;f68,r0,s0;k11,h0,i0;o36,u0,p0;m68,b0,j0;x1,s0,a0;j25,b20,n5;s0,q0,w0;b8,m1,v0;f24,v3,c1",
     "我有点紧张"},
    {"gxndebangzhu",
     "f3,h1,t0;c68,z0,v0;b40,m0,v0;s10,f0,e0;r12,w0,t0;n4,v1,h0;s1,z0,q0;m6,b1,j0;v20,h3,f2;x0,s0,a0;g10,b0,j0;i6,y1,"
     "j0",
     "感谢你的帮助"},
    {"ndjianyihenzhongyao",
     "b4,m1,j0;f68,r0,s0;k11,h0,i0;o36,u0,p0;s68,z0,d0;b4,m1,j0;t68,g6,h0;o36,u0,p0;j25,b20,n5;r12,w0,t0;"
     "b4,m1,j0;x1,s0,a0;j25,b20,n5;i5,p1,k0;b4,m1,j0;f24,v3,c1;t68,g6,h0;s68,z0,d0;i5,p1,k0",
     "你的建议很重要"},
    {"wyjxiabanle",
     "e57,s2,q0;t68,u0,r0;h68,n1,b1;z6,c1,d0;o68,u0,p0;s3,w0,q0;n68,v0,h0;s4,z0,w0;b68,m0,v0;p0,k0,o0;w3,r2,q0",
     "我已经下班了"},
};

std::string top(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

std::string typed(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
    return top(s);
}

std::string type_with_landings(MsimeSession *s, const std::string &letters, const std::string &near) {
    std::istringstream keys(near);
    msime_clear(s);
    for (const char letter : letters) {
        std::string neighbours;
        std::getline(keys, neighbours, ';');
        std::istringstream each(neighbours);
        std::string one;
        while (std::getline(each, one, ',')) msime_land_next_letter(s, one[0], std::stoi(one.substr(1)));
        msime_input_letter(s, letter);
    }
    return top(s);
}

void a_word_added_or_removed_midway_is_seen_at_once(MsimeSession *s) {
    const std::string near = "w0;u0;i0;m0;h0;m0;i0;s0;m0;x0;e90;u0";
    const std::string keys = "qiongnuanzwi";
    const std::string text = "邛渜鲗";
    const std::string before = type_with_landings(s, keys, near);
    CHECK(before != text);
    CHECK(msime_user_add_word(s, "qiong'nuan'zei", text.c_str()) == 1);
    CHECK(type_with_landings(s, keys, near) == text);
    CHECK(msime_user_remove_word(s, text.c_str()) == 1);
    CHECK(type_with_landings(s, keys, near) == before);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "kept_abbreviation");
    stop_sentence_clock(fixture.s);
    MsimeSession *s = fixture.s;
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
    MsimeLanguageModel *model = msime_language_model_open((fixture.dict_dir + "/../model/sc.lm").c_str());
    CHECK(model);
    msime_set_language_model(s, model);

    for (const Written &one : kAbbreviated) CHECK(typed(s, one.keys) == one.text);
    for (const Touched &one : kTouched) CHECK(type_with_landings(s, one.letters, one.near) == one.text);
    a_word_added_or_removed_midway_is_seen_at_once(s);
    return report();
}
