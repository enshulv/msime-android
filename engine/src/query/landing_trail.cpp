#include "query/landing_trail.h"

#include <cstddef>

namespace msime {

namespace {

bool starts(std::string_view whole, std::string_view part) {
    return whole.substr(0, part.size()) == part;
}

bool ends(std::string_view whole, std::string_view part) {
    return part.size() <= whole.size() && whole.substr(whole.size() - part.size()) == part;
}

} // namespace

void LandingTrail::follow(std::string_view raw) {
    if (raw != letters_) {
        if (starts(raw, letters_)) {
            const size_t added = raw.size() - letters_.size();
            landings_.resize(raw.size());
            if (added == 1) landings_.back() = expected_;
        } else if (starts(letters_, raw)) {
            landings_.resize(raw.size());
        } else if (ends(letters_, raw)) {
            landings_.erase(landings_.begin(), landings_.end() - static_cast<std::ptrdiff_t>(raw.size()));
        } else {
            landings_.assign(raw.size(), {});
        }
        letters_ = raw;
    }
    expected_ = {};
}

std::vector<KeyLanding> LandingTrail::under(std::string_view letters) const {
    if (!ends(letters_, letters)) return {};
    return {landings_.end() - static_cast<std::ptrdiff_t>(letters.size()), landings_.end()};
}

} // namespace msime
