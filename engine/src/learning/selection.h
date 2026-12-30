#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/candidate.h"
#include "msime/types/input.h"
#include "msime/types/learning_permit.h"

#include <cstdint>
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace msime {
namespace learning {

struct Policy {
    FrequencyMode mode = FrequencyMode::Promote;
    int trigger = 1;
    int step = 1;
};

struct Pieces {
    std::vector<std::pair<std::string, std::string>> parts;
    std::string rest;
    bool spoiled = false;

    void reset() { *this = Pieces{}; }
};

enum Action { kPin = 1, kFix = 2, kDelete = 4, kForget = 8 };

struct Shown {
    const std::vector<Candidate> &candidates;
    std::string input;
    int64_t now = 0;
    std::string kana{};
    std::string grid_slot{};
    bool holds_places = true;

    const std::string &slot() const { return grid_slot.empty() ? input : grid_slot; }
};

bool is_builtin_source(const std::string &source);
Candidate picked_candidate(const std::vector<Candidate> &candidates, size_t index, std::optional<HanEdge> edge);
void record_selection(const LearningPermit &permit, UserDictionary &user, const Shown &shown, size_t index,
                      const Policy &policy, int64_t completion_ceiling);
void keep_as_user_word(const LearningPermit &permit, UserDictionary &user, const Shown &shown, size_t index);
void keep_composed_word(const LearningPermit &permit, UserDictionary &user, const std::string &key,
                        const std::string &text, int64_t now);
bool pin_listed(UserDictionary &user, const Shown &shown, const std::string &text);
bool delete_listed(UserDictionary &user, const Shown &shown, const std::string &text);
bool fix_listed(UserDictionary &user, const Shown &shown, const std::string &text, int position);
int actions_on(const UserDictionary &user, const Shown &shown, size_t index);
int64_t fixed_position_of(const UserDictionary &user, const Shown &shown, size_t index);
bool remove_word(UserDictionary &user, const std::string &text, int64_t now);
bool add_word(UserDictionary &user, const std::string &key, const std::string &text, int64_t now);

} // namespace learning
} // namespace msime
