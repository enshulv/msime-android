#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "emoji_category");
        CHECK(msime_emoji_category_count() > 1);
        const char *first = msime_emoji_category_name(0);
        const std::string copy = first;
        const char *second = msime_emoji_category_name(1);
        CHECK(!copy.empty());
        CHECK(std::string(first) == copy);
        CHECK(std::string(second) != copy);
        CHECK(first == msime_emoji_category_name(0));
        CHECK(std::string(msime_emoji_category_name(-1)).empty());
    }
    return report();
}
