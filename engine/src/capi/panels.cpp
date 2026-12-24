#include "capi/handle.h"
#include "msime/resources/local_tables.h"
#include <mutex>
#include <set>
#include <vector>

using namespace msime;

namespace {

struct LocalResults {
    std::vector<LocalCandidate> items;
};

std::vector<LocalCandidate> &results_of(MsimeSession *session) {
    return session->session.state<LocalResults>().items;
}

} // namespace

extern "C" {

int msime_query_emoji(MsimeSession *session, const char *keyword, int limit) {
    if (!session) return 0;
    results_of(session) = query_emoji(keyword ? keyword : "", static_cast<size_t>(limit));
    return static_cast<int>(results_of(session).size());
}

int msime_query_kaomoji(MsimeSession *session, const char *keyword, int limit) {
    if (!session) return 0;
    results_of(session) = query_kaomoji(keyword ? keyword : "", static_cast<size_t>(limit));
    return static_cast<int>(results_of(session).size());
}

int msime_query_symbols(MsimeSession *session, const char *keyword, int limit) {
    if (!session) return 0;
    results_of(session) = query_symbols(keyword ? keyword : "", static_cast<size_t>(limit));
    return static_cast<int>(results_of(session).size());
}

int msime_local_result_count(MsimeSession *session) {
    return session ? static_cast<int>(results_of(session).size()) : 0;
}

const char *msime_local_result_text(MsimeSession *session, int index) {
    if (!session) return "";
    if (index < 0 || index >= static_cast<int>(results_of(session).size())) return "";
    return results_of(session)[index].text.c_str();
}

const char *msime_local_result_annotation(MsimeSession *session, int index) {
    if (!session) return "";
    if (index < 0 || index >= static_cast<int>(results_of(session).size())) return "";
    return results_of(session)[index].annotation.c_str();
}

int msime_emoji_category_count(void) {
    return emoji_category_count();
}

const char *msime_emoji_category_name(int index) {
    static std::mutex mutex;
    static std::set<std::string> names;
    const std::lock_guard<std::mutex> lock(mutex);
    return names.insert(emoji_category_name(index)).first->c_str();
}

int msime_query_emoji_category(MsimeSession *session, int category, int limit) {
    if (!session) return 0;
    results_of(session).clear();
    for (const auto &emoji : emoji_category_items(category, static_cast<size_t>(limit))) {
        results_of(session).push_back(LocalCandidate{emoji, ""});
    }
    return static_cast<int>(results_of(session).size());
}

int msime_symbol_group_count(void) {
    return static_cast<int>(symbol_groups().size());
}

const char *msime_symbol_group_name(int group) {
    const auto &groups = symbol_groups();
    if (group < 0 || group >= static_cast<int>(groups.size())) return "";
    return groups[group].name.c_str();
}

int msime_symbol_group_size(int group) {
    const auto &groups = symbol_groups();
    if (group < 0 || group >= static_cast<int>(groups.size())) return 0;
    return static_cast<int>(groups[group].symbols.size());
}

const char *msime_symbol_group_item(int group, int index) {
    const auto &groups = symbol_groups();
    if (group < 0 || group >= static_cast<int>(groups.size())) return "";
    if (index < 0 || index >= static_cast<int>(groups[group].symbols.size())) return "";
    return groups[group].symbols[index].c_str();
}

} // extern "C"
