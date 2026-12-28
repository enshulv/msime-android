#pragma once

#include "msime/types/candidate.h"

#include <cstddef>
#include <string>

namespace msime {

struct Listed {
    size_t word = 0;
    std::string text;
    std::string writing;
    bool standard = true;
};

struct Choice {
    size_t word = 0;
    Candidate picked;
    Candidate written;
    std::string displayed;
    std::string variant = {};
};

} // namespace msime
