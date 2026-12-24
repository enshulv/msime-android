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

void ExternalList::insert_into(std::vector<Candidate> &candidates, uint64_t version, int consumed) const {
    if (items_.empty() || version_ != version) return;
    insert_external(candidates, items_, consumed);
}

} // namespace arrangement
} // namespace msime
