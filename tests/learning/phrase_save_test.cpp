#include "msime/capi/dictionary.h"
#include "support.h"

#include <string>

namespace {

constexpr int kPinyinKind = 0;

std::string exported(MsimeSession *s) {
    return msime_phrase_export(s);
}

std::string words(MsimeSession *s) {
    return msime_dictionary_export(s, kPinyinKind);
}

std::string save_word(MsimeSession *s, const char *old_key, const char *old_text, long long weight) {
    const std::string reply = msime_dictionary_save(s, kPinyinKind, old_key, old_text, "泥嚎", "ni'hao", weight);
    return reply.substr(0, reply.find('\t'));
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "phrase_save");
    MsimeSession *s = fixture.s;

    CHECK(msime_phrase_save(s, nullptr, nullptr, "dz", "地址", -3) == 0);
    CHECK(exported(s) == "dz\t地址\t-3\n");
    CHECK(msime_phrase_save(s, "dz", "地址", "dz", "地址", -2147483648LL) == 0);
    CHECK(exported(s) == "dz\t地址\t-2147483648\n");
    CHECK(msime_phrase_save(s, "dz", "地址", "dz", "地址", 2147483648LL) != 0);
    CHECK(msime_phrase_save(s, "dz", "地址", "dz", "地址", -2147483649LL) != 0);
    CHECK(exported(s) == "dz\t地址\t-2147483648\n");

    CHECK(msime_phrase_save_unweighted(s, "dz", "地址", "dz", "地址") == 0);
    CHECK(exported(s) == "dz\t地址\t10\n");

    CHECK(save_word(s, nullptr, nullptr, 20) == "0");
    const std::string added = words(s);
    CHECK(added.find("泥嚎\tni'hao\t") != std::string::npos);
    CHECK(save_word(s, "ni'hao", "泥嚎", 2147483648LL) != "0");
    CHECK(words(s) == added);

    return report();
}
