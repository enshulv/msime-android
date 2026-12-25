#include "arrangement/externals.h"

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
    const auto same = std::find_if(items_.begin(), items_.end(), [&](const External &item) {
        return item.source == incoming.source && item.text == incoming.text;
    });
    if (same == items_.end())
        items_.push_back(incoming);
    else
        *same = incoming;
    return true;
}

void ExternalList::insert_into(std::vector<Candidate> &candidates, uint64_t version, int consumed,
                               const std::function<std::string(const std::string &)> &convert) const {
    if (items_.empty() || version_ != version) return;
    std::vector<External> displayed = items_;
    for (auto &external : displayed) external.text = convert(external.text);
    insert_external(candidates, std::move(displayed), consumed);
}

} // namespace arrangement
} // namespace msime
