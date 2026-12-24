#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "mode_range");
        MsimeSession *s = fixture.s;
        type_letters(s, "v12+34");
        for (int mode : {7, -1, 3}) msime_set_mode(s, mode);
        msime_backspace(s);
        CHECK(has_candidate(s, "15"));
    }
    return report();
}
