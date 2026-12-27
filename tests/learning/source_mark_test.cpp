#include "support.h"

#include "learning/source_mark.h"

int main() {
    CHECK(msime::learning::retired_mark("pack:works:v1") == "gone-pack:works:v1");
    CHECK(msime::learning::marks_of_pack("works") == "pack:works:");
    CHECK(msime::learning::pack_marks_in("gone-pack:works:v1").empty());
    return report();
}
