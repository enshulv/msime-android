#include "arrangement/externals.h"

#include "arrangement/promote.h"
#include "learning/selection.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {
namespace arrangement {

bool ExternalList::submit(uint64_t version, const External &incoming) {
    if (incoming.text.empty() || incoming.source.empty() || learning::is_builtin_source(incoming.source)) return false;
    if (!is_plain_text(incoming.source) || !is_plain_text(incoming.text) || !is_plain_text(incoming.annotation))
        return false;
    if (version_ != version) {
        items_.clear();
        version_ = version;
    }
    const auto same = find_source(incoming.source);
    if (same == items_.end())
        items_.push_back(incoming);
    else
        *same = incoming;
    return true;
}

bool ExternalList::withdraw(uint64_t version, const std::string &source) {
    if (version_ != version) return false;
    const auto found = find_source(source);
    if (found == items_.end()) return false;
    items_.erase(found);
    return true;
}

std::vector<External>::iterator ExternalList::find_source(const std::string &source) {
    return std::find_if(items_.begin(), items_.end(), [&](const External &item) { return item.source == source; });
}

void ExternalList::add_sentence(uint64_t version, Candidate row) {
    sentence_ = std::move(row);
    sentence_version_ = version;
}

void ExternalList::reorder(uint64_t version, std::vector<std::string> texts) {
    order_ = std::move(texts);
    order_version_ = version;
}

void ExternalList::settle_late_rows(std::vector<Candidate> &candidates, uint64_t version) const {
    if (order_version_ == version) apply_order(candidates, order_);
    if (sentence_ && sentence_version_ == version) place_sentence(candidates, *sentence_);
}

void ExternalList::add_to(MixedSources &sources, uint64_t version, int consumed) const {
    settle_late_rows(sources.ordinary, version);
    if (version_ != version) return;
    std::vector<External> ordered = items_;
    std::sort(ordered.begin(), ordered.end(), [](const External &a, const External &b) { return a.source < b.source; });
    for (const auto &external : ordered) {
        Candidate candidate;
        candidate.text = external.text;
        candidate.key = external.key;
        candidate.source = CandidateSource(external.source);
        candidate.annotation = external.annotation;
        candidate.consumed_raw = consumed;
        if (external.placement == ExternalPlacement::PageEnd)
            sources.page_end.push_back(candidate);
        else if (external.placement == ExternalPlacement::Second)
            (candidate.source.traits().external_order == ExternalOrder::Cloud ? sources.cloud : sources.second)
                .push_back(candidate);
    }
}

void ExternalList::insert_into(std::vector<Candidate> &candidates, uint64_t version, int consumed) const {
    settle_late_rows(candidates, version);
    if (items_.empty() || version_ != version) return;
    insert_external(candidates, items_, consumed);
}

void ExternalList::promote_in(std::vector<Candidate> &candidates, uint64_t version) const {
    if (version_ != version) return;
    for (const auto &item : items_) {
        if (item.placement == ExternalPlacement::Promote) promote(candidates, item.text, split(item.annotation, ' '));
    }
}

} // namespace arrangement
} // namespace msime
