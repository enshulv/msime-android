#include "support.h"

#include "msime/lookup/autocorrect.h"

int main(int argc, char **argv) {
    CHECK(!msime::correction_tables_prepared());
    {
        Fixture fixture(argc, argv, "correction_prepare");
        CHECK(msime::correction_tables_prepared());
    }
    return report();
}
