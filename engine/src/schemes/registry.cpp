#include "schemes/scheme.h"

namespace msime {

SpaceAction Scheme::space(const CompositionView &composition, const std::vector<Candidate> &candidates) const {
    if (composition.keys.empty()) return SpaceAction::Idle;
    if (!candidates.empty() && candidates.front().source != source::kRaw) return SpaceAction::SelectFirst;
    return SpaceAction::CommitRaw;
}

SchemeSet::SchemeSet() {
    schemes_.push_back(make_quanpin_scheme());
    schemes_.push_back(make_shuangpin_scheme());
    schemes_.push_back(make_nine_key_scheme(true));
    schemes_.push_back(make_wubi_scheme());
    schemes_.push_back(make_zhuyin_scheme());
    schemes_.push_back(make_nine_key_scheme(false));
}

Scheme &SchemeSet::of(InputScheme scheme) const {
    const auto index = static_cast<size_t>(scheme);
    return index < schemes_.size() ? *schemes_[index] : *schemes_.back();
}

void SchemeSet::replace(InputScheme slot, std::unique_ptr<Scheme> scheme) {
    schemes_.at(static_cast<size_t>(slot)) = std::move(scheme);
}

} // namespace msime
