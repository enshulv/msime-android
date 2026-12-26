#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "version_scope");
        MsimeSession *s = fixture.s;
        MsimeSession *other = msime_create();
        CHECK(msime_composition_version(s) != msime_composition_version(other));
        type_letters(s, "ni");
        type_letters(other, "ni");
        CHECK(msime_composition_version(s) != msime_composition_version(other));

        unsigned long long before = msime_composition_version(s);
        msime_set_helpcode(s, (fixture.dict_dir + "/../helpcode/ziranma.txt").c_str());
        msime_set_option_by_key(s, "helpcode.quanpin_helpcode", 1);
        CHECK(msime_composition_version(s) != before);
        before = msime_composition_version(s);
        msime_init(s, (fixture.dict_dir + "/pinyin.msd").c_str(), (fixture.dict_dir + "/english.msd").c_str(),
                   fixture.user_data.c_str());
        CHECK(msime_composition_version(s) != before);
        msime_destroy(other);
    }
    return report();
}
