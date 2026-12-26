#include "schemes/scheme.h"

namespace msime {

SpaceAction Scheme::space(const CompositionView &composition, const std::vector<Candidate> &candidates) const {
    if (composition.keys.empty()) return SpaceAction::Idle;
    if (!candidates.empty() && candidates.front().source != source::kRaw) return SpaceAction::SelectFirst;
    return SpaceAction::CommitRaw;
}

void Scheme::type_into(Composition &composition, const SessionOptions &options, const Resources &resources, char key,
                       const CompositionEdit &edit) const {
    if (auto next = retype(composition.view(), options, resources, key))
        composition.rewrite(next->keys, next->units);
    else
        composition.append(key, edit);
}

bool Scheme::erase_from(Composition &composition, const SessionOptions &options, const CompositionEdit &edit) const {
    const auto next = erase(composition.view(), options);
    if (!next) return composition.remove_last(edit);
    composition.rewrite(next->keys, next->units);
    return true;
}

std::string Scheme::take_overflow(Composition &composition, const std::vector<Segment> &segments) const {
    const Segment *head = overflow(segments);
    if (!head) return {};
    composition.drop_head(static_cast<size_t>(head->raw), head->syllables);
    return head->text;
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
