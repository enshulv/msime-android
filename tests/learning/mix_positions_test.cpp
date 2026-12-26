#include "learning/mix_positions.h"
#include "support.h"

using namespace msime::learning;

int main() {
    CHECK(!target_rank(FrequencyMode::Disabled, 5, 1));
    CHECK(*target_rank(FrequencyMode::Pin, 5, 1) == 0);
    CHECK(*target_rank(FrequencyMode::Halve, 5, 1) == 2);
    CHECK(*target_rank(FrequencyMode::Linear, 5, 2) == 3);
    CHECK(*target_rank(FrequencyMode::Linear, 1, 5) == 0);
    CHECK(*target_rank(FrequencyMode::Promote, 9, 1) == 4);
    CHECK(*target_rank(FrequencyMode::Promote, 4, 1) == 3);
    CHECK(*target_rank(FrequencyMode::Promote, 0, 1) == 0);

    const PositionRules promote{FrequencyMode::Promote, 1, 6};
    CHECK(*english_position_after(promote, 3, EnglishPick::Itself, 3) == 2);
    CHECK(!english_position_after(promote, 0, EnglishPick::Itself, 0));
    CHECK(*english_position_after(promote, 1, EnglishPick::Later, 2) == 2);
    CHECK(!english_position_after(promote, 1, EnglishPick::Later, 4));
    CHECK(*english_position_after(promote, 5, EnglishPick::Later, 6) == 5);
    CHECK(!english_position_after(promote, 3, EnglishPick::Earlier, 1));
    CHECK(!english_position_after(promote, 3, EnglishPick::Other, 7));

    CHECK(!phrase_step_after_word(promote, 2, 1));
    CHECK(*phrase_step_after_word(promote, 0, 0) == 1);
    CHECK(!phrase_step_after_word(promote, 0, 3));
    CHECK(*phrase_step_after_word(promote, 5, 5) == 5);
    CHECK(*phrase_step_after_phrase(promote, 1) == 0);
    CHECK(!phrase_step_after_phrase(promote, 0));

    const PositionRules off{FrequencyMode::Disabled, 1, 6};
    CHECK(!english_position_after(off, 3, EnglishPick::Itself, 3));
    CHECK(!phrase_step_after_word(off, 0, 0));
    CHECK(!phrase_step_after_phrase(off, 2));
    return report();
}
