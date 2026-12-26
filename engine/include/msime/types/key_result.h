#pragma once

#include <string>

namespace msime {

enum class KeyAction {
    Reject,
    Accept,
    AcceptAndCommit,
    AcceptAndCommitIfSole,
    CommitAndRestart,
    CommitCodeAndRestart,
    AcceptAfterCommit,
    CommitFirstAndAppend,
};

struct KeyResult {
    bool accepted = false;
    std::string committed;
};

} // namespace msime
