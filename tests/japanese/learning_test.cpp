#include "session_support.h"

#include "learning/japanese_order.h"
#include "learning/selection.h"

namespace {

using msime::DictionaryKind;

void set(Japanese &input, const char *key, int value) {
    CHECK(input.session.set_option(key, value));
}

void a_picked_word_keeps_its_place_across_spellings() {
    Japanese input("J");
    set(input, "frequency_adjustment.japanese_mode", 1);
    input.type("hashi");
    CHECK(input.texts(1).front() != "箸");
    input.pick("箸");
    input.retype("hasi");
    CHECK_TEXT(input.texts(1).front(), "箸");
    CHECK(input.user.size() == 0);
}

void the_trigger_count_delays_the_move() {
    Japanese input("J");
    set(input, "frequency_adjustment.japanese_mode", 1);
    set(input, "frequency_adjustment.trigger_count", 2);
    input.type("hashi");
    const std::vector<std::string> before = input.texts();
    input.pick("箸");
    input.retype("hashi");
    CHECK(input.texts() == before);
    input.pick("箸");
    input.retype("hashi");
    CHECK_TEXT(input.texts(1).front(), "箸");
}

void disabled_keeps_the_dictionary_order() {
    Japanese input("J");
    set(input, "frequency_adjustment.japanese_mode", 0);
    input.type("hashi");
    const std::vector<std::string> before = input.texts();
    input.pick("箸");
    input.retype("hashi");
    CHECK(input.texts() == before);
}

void an_added_word_leads_until_it_is_deleted() {
    Japanese input("J");
    input.type("hashi");
    const std::string first = input.texts(1).front();
    input.user.commit({msime::learning::EntryRecord{{DictionaryKind::Japanese, "はし", "端っこ"},
                                                    10000 * msime::learning::kWeightUnit,
                                                    0,
                                                    msime::learning::Origin::Added,
                                                    1}});
    input.retype("hashi");
    CHECK_TEXT(input.texts(1).front(), "端っこ");
    input.user.commit({msime::learning::DeleteRecord{{DictionaryKind::Japanese, "はし", "端っこ"}, 2}});
    input.retype("hashi");
    CHECK_TEXT(input.texts(1).front(), first);
    CHECK(input.index_of("端っこ") < 0);
}

void a_deleted_dictionary_word_stays_away() {
    Japanese input("J");
    input.type("hashi");
    const int index = input.index_of("箸");
    CHECK(index >= 0);
    const msime::learning::Shown shown{input.session.candidates(), input.session.raw(), 1, "はし"};
    CHECK(msime::learning::actions_on(input.user, shown, static_cast<size_t>(index)) & msime::learning::kDelete);
    CHECK(msime::learning::delete_listed(input.user, shown, "箸"));
    input.retype("hashi");
    CHECK(input.index_of("箸") < 0);
}

void add_word(Japanese &input, const char *reading, const char *word) {
    input.user.commit({msime::learning::EntryRecord{{DictionaryKind::Japanese, reading, word},
                                                    10000 * msime::learning::kWeightUnit,
                                                    0,
                                                    msime::learning::Origin::Added,
                                                    1}});
}

size_t first_consuming(const Japanese &input, int consumed) {
    const auto &candidates = input.session.candidates();
    for (size_t i = 0; i < candidates.size(); ++i) {
        if (candidates[i].consumed_raw == consumed) return i;
    }
    return candidates.size();
}

void a_user_word_leads_the_candidates_of_its_length_inside_a_longer_input() {
    Japanese input("J");
    add_word(input, "はし", "端っこ");
    input.type("hashiwo");
    const size_t at = first_consuming(input, 5);
    CHECK(at < input.session.candidates().size());
    CHECK_TEXT(input.texts()[at], "端っこ");
    CHECK_TEXT(input.pick("端っこ"), "");
    CHECK(input.session.composing());
}

void a_user_word_types_without_a_dictionary() {
    Japanese input(nullptr);
    add_word(input, "はし", "端っこ");
    input.type("hashi");
    CHECK_TEXT(input.texts(1).front(), "端っこ");
    CHECK_TEXT(input.pick("端っこ"), "端っこ");
}

void a_pinned_word_leads() {
    Japanese input("J");
    input.type("hashi");
    const msime::learning::Shown shown{input.session.candidates(), input.session.raw(), 1, "はし"};
    CHECK(msime::learning::pin_listed(input.user, shown, "箸"));
    input.retype("hashi");
    CHECK_TEXT(input.texts(1).front(), "箸");
}

void the_learning_switch_keeps_the_order() {
    Japanese input("J");
    set(input, "frequency_adjustment.japanese_mode", 1);
    set(input, "android.learning", 0);
    input.type("hashi");
    const std::vector<std::string> before = input.texts();
    input.pick("箸");
    input.retype("hashi");
    CHECK(input.texts() == before);
}

} // namespace

int main() {
    a_picked_word_keeps_its_place_across_spellings();
    the_trigger_count_delays_the_move();
    disabled_keeps_the_dictionary_order();
    an_added_word_leads_until_it_is_deleted();
    a_deleted_dictionary_word_stays_away();
    a_user_word_leads_the_candidates_of_its_length_inside_a_longer_input();
    a_user_word_types_without_a_dictionary();
    a_pinned_word_leads();
    the_learning_switch_keeps_the_order();
    return report();
}
