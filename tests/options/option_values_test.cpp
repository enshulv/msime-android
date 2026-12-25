#include "support.h"

#include <fstream>

int main(int argc, char **argv) {
    const std::string dict = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    std::ifstream in(dict + "/../../../test/resources/golden/option-values.txt");
    MsimeSession *s = msime_create();
    std::string key;
    int stored = 0;
    int expected = 0;
    int cases = 0;
    while (in >> key >> stored >> expected) {
        int value = -100;
        CHECK(msime_set_option_by_key(s, key.c_str(), stored) == 1);
        CHECK(msime_get_option_by_key(s, key.c_str(), &value) == 1);
        if (value != expected) std::printf("%s %d -> %d, expected %d\n", key.c_str(), stored, value, expected);
        CHECK(value == expected);
        ++cases;
    }
    CHECK(cases == 12);
    msime_destroy(s);
    return report();
}
