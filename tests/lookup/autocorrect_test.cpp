#include "support.h"

#include "msime/lookup/autocorrect.h"

#include <string>
#include <vector>

namespace {

msime::CorrectionRules only(bool transposition, bool neighbor, bool deletion, bool insertion) {
    msime::CorrectionRules rules;
    rules.transposition = transposition;
    rules.neighbor = neighbor;
    rules.deletion = deletion;
    rules.insertion = insertion;
    return rules;
}

const msime::CorrectedReading *find_reading(const std::vector<msime::CorrectedReading> &readings,
                                            const std::string &joined) {
    for (const auto &reading : readings) {
        std::string text;
        for (const auto &syllable : reading.syllables) text += (text.empty() ? "" : "'") + syllable;
        if (text == joined) return &reading;
    }
    return nullptr;
}

void intentional_spellings() {
    for (const char *input : {"fangan", "ywen", "sshang", "zheg", "xi'an", "nih", "zhon", "zh", "n", "zhongg"}) {
        if (!msime::is_intentional_spelling(input)) std::printf("expected intentional: %s\n", input);
        CHECK(msime::is_intentional_spelling(input));
    }
    for (const char *input : {"sahng", "shabg", "shng", "sjhang", "zhognguo", "zhngguo", "nihoa", "gau", "bqng"}) {
        if (msime::is_intentional_spelling(input)) std::printf("expected mistyped: %s\n", input);
        CHECK(!msime::is_intentional_spelling(input));
    }
}

void each_switch_owns_one_kind() {
    const auto transposed = msime::correct_readings("sahng", only(true, false, false, false));
    CHECK(find_reading(transposed, "shang"));
    CHECK(msime::correct_readings("sahng", only(false, false, false, false)).empty());

    CHECK(find_reading(msime::correct_readings("shabg", only(false, true, false, false)), "shang"));
    CHECK(!find_reading(msime::correct_readings("shabg", only(true, false, true, true)), "shang"));

    const auto missing = msime::correct_readings("shng", only(false, false, true, false));
    CHECK(find_reading(missing, "shang"));
    CHECK(find_reading(missing, "sheng"));
    CHECK(msime::correct_readings("shng", only(true, false, false, true)).empty());

    CHECK(find_reading(msime::correct_readings("sjhang", only(false, false, false, true)), "shang"));
    CHECK(!find_reading(msime::correct_readings("sjhang", only(true, false, true, false)), "shang"));
}

void readings_carry_the_typed_length_of_each_syllable() {
    const auto readings = msime::correct_readings("zhngguo", only(false, false, true, false));
    const auto *reading = find_reading(readings, "zhong'guo");
    CHECK(reading);
    if (!reading) return;
    CHECK((reading->offsets == std::vector<int>{4, 7}));
    CHECK(reading->errors == 1);
}

void fewer_errors_then_cheaper_kinds_come_first() {
    const auto readings = msime::correct_readings("gau", only(true, true, false, false));
    const auto *transposed = find_reading(readings, "gua");
    const auto *neighbor = find_reading(readings, "gai");
    CHECK(transposed);
    CHECK(neighbor);
    if (transposed && neighbor) CHECK(transposed < neighbor);
    for (size_t i = 1; i < readings.size(); ++i) {
        const auto &before = readings[i - 1];
        const auto &after = readings[i];
        CHECK(before.errors < after.errors || (before.errors == after.errors && before.cost <= after.cost));
    }
}

void limits_on_correction() {
    const auto all = only(true, true, true, true);
    CHECK(msime::correct_readings("uu", all).empty());
    for (const auto &reading : msime::correct_readings("sahngsahngsahngsahng", all)) CHECK(reading.errors <= 3);
    CHECK(msime::correct_readings("sahngsahngsahngsahng", all).empty());
    CHECK(msime::correct_readings("sahngsahngsahngsahngsahngsahngsahng", all).empty());
    const auto three = msime::correct_readings("sahngsahngsahng", only(true, false, false, false));
    CHECK(find_reading(three, "shang'shang'shang"));
}

void substitution_is_the_last_resort_of_the_neighbor_switch() {
    CHECK(find_reading(msime::correct_readings("shanp", only(false, true, false, false)), "shang") ||
          find_reading(msime::correct_readings("shanp", only(false, true, false, false)), "shan'o"));
    CHECK(find_reading(msime::correct_readings("zhoxg", only(false, true, false, false)), "zhong"));
    CHECK(!find_reading(msime::correct_readings("zhoxg", only(true, false, true, true)), "zhong"));
}

} // namespace

int main() {
    intentional_spellings();
    each_switch_owns_one_kind();
    readings_carry_the_typed_length_of_each_syllable();
    fewer_errors_then_cheaper_kinds_come_first();
    limits_on_correction();
    substitution_is_the_last_resort_of_the_neighbor_switch();
    return report();
}
