#include "msime/capi/dictionary.h"
#include "support.h"

#include <string>

namespace {

std::string exported(MsimeSession *s) {
    return msime_phrase_export(s);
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

    return report();
}
