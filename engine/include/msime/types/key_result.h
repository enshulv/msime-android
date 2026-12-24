#pragma once

#include <string>

namespace msime {

enum class KeyAction { Reject, Accept, AcceptAndCommit, AcceptAndCommitIfSole, CommitAndRestart };

struct KeyResult {
    bool accepted = false;
    std::string committed;
};

} // namespace msime
