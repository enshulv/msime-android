#include "resources/panel_names.h"

#include "msime/utf8.h"
#include "resources/loaded_tables.h"

#include <algorithm>
#include <cstdlib>
#include <fstream>
#include <tuple>
#include <unordered_map>

namespace msime {

namespace {

using Names = std::unordered_map<std::string, std::string>;

constexpr size_t kColumns = 7;
constexpr int kUsualLength = 2;

bool is_name(const std::string &key) {
    const auto points = utf8_to_utf32(key);
    return !points.empty() && std::all_of(points.begin(), points.end(), is_han);
}

template <typename Entry> Names tellingly_named(const std::vector<Entry> &sorted, std::string Entry::*text) {
    Names names;
    std::unordered_map<std::string, std::tuple<size_t, int>> costs;
    for (size_t from = 0; from < sorted.size();) {
        size_t to = from;
        while (to < sorted.size() && sorted[to].key == sorted[from].key) ++to;
        const std::string &key = sorted[from].key;
        if (is_name(key)) {
            const int length = static_cast<int>(utf8_to_utf32(key).size());
            const std::tuple<size_t, int> cost{to - from, std::abs(length - kUsualLength)};
            for (size_t i = from; i < to; ++i) {
                const auto [held, fresh] = costs.emplace(sorted[i].*text, cost);
                if (!fresh && held->second <= cost) continue;
                held->second = cost;
                names[sorted[i].*text] = key;
            }
        }
        from = to;
    }
    return names;
}

std::string named(const Names &names, const std::string &text) {
    const auto found = names.find(text);
    return found == names.end() ? std::string() : found->second;
}

} // namespace

const std::vector<PanelName> &panel_names() {
    static const std::vector<PanelName> names = [] {
        std::vector<PanelName> out;
        std::ifstream in(loaded_tables().directory + "panel_names.tsv");
        std::string line;
        while (std::getline(in, line)) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            const std::vector<std::string> parts = split(line, '\t');
            if (parts.size() != kColumns || parts[0].size() != 1) continue;
            out.push_back({parts[0].front(), parts[1], parts[2], split(parts[3], ' '), split(parts[4], ' '),
                           to_lower_ascii(parts[5]), parts[6]});
        }
        return out;
    }();
    return names;
}

std::string emoji_name(const std::string &emoji) {
    static const Names names = tellingly_named(loaded_tables().emoji_keys, &LocalTables::EmojiKey::emoji);
    return named(names, emoji);
}

std::string kaomoji_name(const std::string &text) {
    static const Names names = tellingly_named(loaded_tables().kaomoji_keys, &LocalTables::KaomojiKey::text);
    return named(names, text);
}

std::string symbol_group_of(const std::string &symbol) {
    static const Names groups = [] {
        Names out;
        for (const auto &group : loaded_tables().symbol_groups) {
            for (const auto &text : group.symbols) out.emplace(text, group.name);
        }
        return out;
    }();
    return named(groups, symbol);
}

} // namespace msime
