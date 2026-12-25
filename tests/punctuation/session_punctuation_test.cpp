#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "session_punctuation");
        MsimeSession *s = fixture.s;
        // punctuation
        CHECK(std::string(msime_punctuation(s, ',')) == "，");
        CHECK(std::string(msime_closing_pair(s, '(')) == "）");
        std::printf("punctuation done\n");
    }
    return report();
}
