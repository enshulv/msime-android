#pragma once

#include "learning/selection.h"
#include "msime/types/learning_permit.h"
#include "msime/types/local.h"

#include <algorithm>
#include <cstddef>
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace msime {
namespace learning {

template <class Item> void place_fixed(std::vector<Item> &items, std::vector<std::pair<int, size_t>> places) {
    std::sort(places.begin(), places.end(), [](const auto &a, const auto &b) { return a.second < b.second; });
    std::vector<std::pair<int, Item>> fixed;
    for (const auto &place : places) fixed.emplace_back(place.first, items[place.second]);
    for (auto place = places.rbegin(); place != places.rend(); ++place) {
        items.erase(items.begin() + static_cast<std::ptrdiff_t>(place->second));
    }
    std::stable_sort(fixed.begin(), fixed.end(), [](const auto &a, const auto &b) { return a.first < b.first; });
    for (auto &entry : fixed) {
        const size_t at = std::min(static_cast<size_t>(entry.first - 1), items.size());
        items.insert(items.begin() + static_cast<std::ptrdiff_t>(at), std::move(entry.second));
    }
}

std::string date_key(const std::string &category, int id);
bool is_date_key(const std::string &key);
void arrange_dates(const UserDictionary *user, const std::string &category, std::vector<DateFormat> &formats);
void fix_dates(const UserDictionary *user, const std::string &category, std::vector<DateFormat> &formats);
void record_date(const LearningPermit &permit, UserDictionary &user, const std::string &key, const Policy &policy);
bool fix_date(UserDictionary &user, const std::string &key, int position);
int date_position(const UserDictionary &user, const std::string &key);

} // namespace learning
} // namespace msime
