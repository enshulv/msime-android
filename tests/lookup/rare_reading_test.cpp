#include "support.h"

#include "msime/lookup/rare_reading.h"

int main() {
    CHECK(msime::rare_reading_penalty(1, 5, 100000) < 0.0);
    CHECK(msime::rare_reading_penalty(1, 500, 100000) == 0.0);
    CHECK(msime::rare_reading_penalty(1, 100, 100000) == 0.0);
    CHECK(msime::rare_reading_penalty(2, 1, 100000) == 0.0);
    CHECK(msime::rare_reading_penalty(1, 5, 0) == 0.0);
    return report();
}
