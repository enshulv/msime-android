#include "language_support.h"
#include "msime/capi/language_model.h"
#include "support.h"

#include <sstream>
#include <string>

namespace {

struct Touched {
    const char *letters;
    const char *near;
    const char *text;
};

constexpr Touched kLetterLeftOut[] = {
    {"tinanle", "r20,y0,f0;o48,u0,k0;b6,m1,v0;s0,z0,q0;b3,m2,j0;k4,o0,p0;w3,r1,s0", "太难了"},
    {"buhayisi", "v6,n1,h0;h76,j14,y12;g91,b3,v3;s0,q0,w0;u9,t0,h0;u13,o0,j0;d5,a1,e0;u8,o1,j0", "不好意思"},
    {"yudiankun", "t14,u0,g0;i15,y0,j0;x6,s2,f2;o32,k0,u0;s1,q0,w0;m53,b0,j0;j4,l1,m0;y2,i2,h0;m3,b2,j0", "有点困"},
    {"zendejiade",
     "a0,x0,s0;r24,w0,t0;m13,b0,j0;s10,e2,f0;s19,w9,d5;k4,h1,n0;k43,o33,j3;s0,q0,z0;f24,x21,c5;w82,s43,d1", "真的假的"},
    {"zhegezhoumoyaobuyaoupashan",
     "x60,s11,d7;g3,j1,y0;r12,w0,d0;f19,v1,h0;r6,w1,d0;x17,c0,s0;j5,g1,b0;p3,i1,l0;y7,i1,h0;k4,n1,l0;p4,i1,l0;u2,t2,h0;"
     "s9,w0,q0;p5,i1,l0;v12,n0,h0;y52,i0,h0;t3,u2,g0;s1,q0,z0;p2,i2,l0;y8,i1,h0;o0,l0,k0;s89,w4,q0;d19,a0,z0;j4,g1,b0;"
     "s23,z0,d0;b8,m1,j0",
     "这个周末要不要去爬山"},
};

constexpr Touched kTypedInFull[] = {
    {"buyongkeqi", "v21,h17,g4;y2,i2,h1;t18,g5,h1;i14,p0,u0;m6,b1,j0;h39,y1,f0;j10,i3,o1;r23,w0,d0;w0,a0,e0;k9,o6,j4",
     "不用客气"},
    {"baoqian", "n42,h20,j8;w6,s4,q3;p12,i0,l0;w7,a0,e0;k8,j7,o3;q0,s0,w0;m3,b1,j1", "抱歉"},
    {"wolaile", "q13,e0,a0;p68,l0,i0;k1,p0,o0;s10,z0,w0;u3,o1,j0;k0,m0,p0;w3,r1,s1", "我来了"},
    {"xiangmu", "z3,c2,d1;u12,o0,j0;s2,w0,q0;j20,m9,k2;f68,t4,y0;n0,k0,l0;y3,i2,h0", "项目"},
    {"qiandaole", "w22,a0,e0;o43,u0,k0;s68,w5,q0;m6,b1,j0;s13,f0,x0;s0,q0,w0;p20,i0,l0;k1,p0,o0;w29,r0,s0", "签到了"},
};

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
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

constexpr Touched kStruckOnTheCentre = {
    "womenxiaoquzuijinzaizhuangxiuwanshang"
    "zongshihenchaoshuibuhaojiao",
    "q2,e2,a0;i2,p2,k0;n2,k0,j0;w2,r2,s0;b2,m2,j0;z2,c2,d0;u2,o2,j0;s2,q0,w0;i2,p2,k0;w2,a0,e0;y2,i2,h0;x2,s0,a0;y2,i2,"
    "h0;u2,o2,j0;h2,k2,n0;u2,o2,j0;b2,m2,j0;x2,s0,a0;s2,q0,w0;u2,o2,j0;x2,s0,a0;g2,j2,b0;y2,i2,h0;s2,q0,w0;b2,m2,j0;f2,"
    "h2,v0;z2,c2,d0;u2,o2,j0;y2,i2,h0;q2,e2,a0;s2,q0,w0;b2,m2,j0;a2,d2,z0;g2,j2,b0;s2,q0,w0;b2,m2,j0;f2,h2,v0;x2,s0,a0;"
    "i2,p2,k0;b2,m2,j0;f2,h2,v0;a2,d2,z0;g2,j2,b0;u2,o2,j0;g2,j2,b0;w2,r2,s0;b2,m2,j0;x2,v2,f0;g2,j2,b0;s2,q0,w0;i2,p2,"
    "k0;a2,d2,z0;g2,j2,b0;y2,i2,h0;u2,o2,j0;v2,n2,h0;y2,i2,h0;g2,j2,b0;s2,q0,w0;i2,p2,k0;h2,k2,n0;u2,o2,j0;s2,q0,w0;i2,"
    "p2,k0",
    "我们小区最近在装修晚上总是很吵睡不着觉"};

constexpr Touched kLeftOutWithEveryTapOnCentre = {
    "womenmingtanjianmian",
    "q2,e2,a0;i2,p2,k0;n2,k0,j0;w2,r2,s0;b2,m2,j0;n2,k0,j0;u2,o2,j0;b2,m2,j0;f2,h2,v0;r2,y2,f0;s2,q0,w0;b2,m2,j0;h2,k2,"
    "n0;u2,o2,j0;s2,q0,w0;b2,m2,j0;n2,k0,j0;u2,o2,j0;s2,q0,w0;b2,m2,j0",
    "我们明天见面"};

constexpr Touched kShortenedOnPurpose[] = {
    {"shiqingyjclhl",
     "d18,a0,z0;g6,b4,j1;o5,u1,k0;w3,a0,e0;o48,k0,u0;b5,j2,m1;f11,h0,v0;u16,t0,i0;h5,k1,n0;v5,x1,f0;k0,m0,p0;j38,u32,"
     "y2;k1,p0,o0",
     ""},
    {"ctingzaidixiaercengle",
     "x2,v2,f0;r2,y2,f0;u2,o2,j0;b2,m2,j0;f2,h2,v0;x2,s0,a0;s2,q0,w0;u2,o2,j0;s2,f2,x0;u2,o2,j0;z2,c2,d0;u2,o2,j0;s2,"
     "q0,w0;w2,r2,s0;e2,t2,d0;x2,v2,f0;w2,r2,s0;b2,m2,j0;f2,h2,v0;k2,o0,p0;w2,r2,s0",
     ""},
};

struct Full {
    const char *letters;
    const char *first;
    const char *text;
    const char *rest;
};

constexpr Full kSpelledKeyForKey[] = {
    {"tainanle", "太", "太难了", "nanle"},
    {"zhendejiade", "真", "真的假的", "dejiade"},
    {"buhaoyisi", "不", "不好意思", "haoyisi"},
};

int index_of_text(MsimeSession *s, const std::string &text) {
    for (int at = 0; at < msime_candidate_count(s); ++at) {
        if (text == msime_candidate_text(s, at)) return at;
    }
    return -1;
}

void the_first_character_takes(MsimeSession *s, const std::string &sentence, const std::string &first,
                               const std::string &rest) {
    CHECK(std::string(msime_candidate_text(s, 0)) == sentence);
    CHECK(msime_offers_single_characters(s) == 1);
    CHECK(msime_show_single_characters(s, 1) == 1);
    const int at = index_of_text(s, first);
    CHECK(at >= 0);
    msime_select(s, at);
    CHECK(std::string(msime_picked_text(s)) == first);
    CHECK(std::string(msime_raw(s)) == rest);
}

void single_characters_take_the_keys_the_first_syllable_was_typed_with(MsimeSession *s) {
    for (const Touched &one : kLetterLeftOut) {
        const std::string letters = one.letters;
        const char *first = letters == "tinanle"      ? "太"
                            : letters == "yudiankun"  ? "有"
                            : letters == "zendejiade" ? "真"
                                                      : nullptr;
        if (!first) continue;
        type_with_landings(s, one.letters, one.near);
        const char *rest = letters == "tinanle" ? "nanle" : letters == "yudiankun" ? "diankun" : "dejiade";
        the_first_character_takes(s, one.text, first, rest);
    }
    msime_clear(s);
    type_letters(s, "mmingtianzaoshang");
    the_first_character_takes(s, "明天早上", "明", "tianzaoshang");
    for (const Full &one : kSpelledKeyForKey) {
        msime_clear(s);
        type_letters(s, one.letters);
        the_first_character_takes(s, one.text, one.first, one.rest);
    }
    msime_clear(s);
    type_letters(s, "cesjiyixia");
    the_first_character_takes(s, "测试一下", "测", "sjiyixia");
    for (const char *keys : {"nv", "lv", "nvren", "lvse"}) {
        msime_clear(s);
        type_letters(s, keys);
        CHECK(msime_offers_single_characters(s) == 1);
    }
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "omitted_letter");
    stop_sentence_clock(fixture.s);
    MsimeSession *s = fixture.s;
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
    MsimeLanguageModel *model = msime_language_model_open((fixture.dict_dir + "/../model/sc.lm").c_str());
    CHECK(model);
    msime_set_language_model(s, model);

    for (const Touched &one : kLetterLeftOut) {
        CHECK(type_with_landings(s, one.letters, one.near) == one.text);
        CHECK(std::string(msime_raw(s)) == one.letters);
    }
    for (const Touched &one : kTypedInFull) CHECK(type_with_landings(s, one.letters, one.near) == one.text);
    CHECK(type_with_landings(s, kLeftOutWithEveryTapOnCentre.letters, kLeftOutWithEveryTapOnCentre.near) ==
          kLeftOutWithEveryTapOnCentre.text);
    for (const Touched &one : kShortenedOnPurpose) {
        msime_clear(s);
        type_letters(s, one.letters);
        const std::string untouched = msime_candidate_text(s, 0);
        CHECK(type_with_landings(s, one.letters, one.near) == untouched);
    }
    CHECK(type_with_landings(s, kStruckOnTheCentre.letters, kStruckOnTheCentre.near) != kStruckOnTheCentre.text);
    CHECK(std::string(msime_preedit(s)).find("zhao") == std::string::npos);
    for (const Touched &one : kLetterLeftOut) {
        msime_clear(s);
        type_letters(s, one.letters);
        CHECK(std::string(msime_candidate_text(s, 0)) != one.text);
    }
    single_characters_take_the_keys_the_first_syllable_was_typed_with(s);
    return report();
}
