#include "schemes/scheme.h"

namespace msime {

SpaceAction Scheme::space(const CompositionView &composition, const std::vector<Candidate> &candidates) const {
    if (composition.keys.empty()) return SpaceAction::Idle;
    if (!candidates.empty() && candidates.front().source != Source::Raw) return SpaceAction::SelectFirst;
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

namespace {

std::unique_ptr<Scheme> make_scheme(InputScheme scheme) {
    switch (scheme) {
    case InputScheme::Quanpin: return make_quanpin_scheme();
    case InputScheme::Shuangpin: return make_shuangpin_scheme();
    case InputScheme::NineKey: return make_nine_key_scheme(true);
    case InputScheme::Wubi: return make_wubi_scheme();
    case InputScheme::Zhuyin: return make_zhuyin_scheme();
    }
    return make_nine_key_scheme(false);
}

} // namespace

NamedScheme make_installed_shuangpin(const ShuangpinSources &sources) {
    return {InputScheme::Shuangpin, make_shuangpin_scheme(sources)};
}

NamedScheme make_scheme_behind_guide() {
    return {InputScheme::Quanpin, make_quanpin_scheme()};
}

Scheme &SchemeSet::of(InputScheme scheme) const {
    std::unique_ptr<Scheme> &held = schemes_[scheme];
    if (!held) held = make_scheme(scheme);
    return *held;
}

std::string SchemeSet::preedit(const SessionOptions &options, const CompositionView &composition,
                               const HelpcodeSplit &split, PreeditForm form) const {
    const Scheme &scheme = of(options.scheme);
    switch (form) {
    case PreeditForm::SplitKeys: return scheme.split_preedit(composition, split);
    case PreeditForm::FullPinyin: return scheme.full_preedit(composition, split, options);
    case PreeditForm::Keys: break;
    }
    return scheme.preedit(composition, split);
}

void SchemeSet::replace(InputScheme slot, std::unique_ptr<Scheme> scheme) {
    schemes_[slot] = std::move(scheme);
}

} // namespace msime
