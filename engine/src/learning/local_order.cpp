#include "learning/local_order.h"

#include "msime/utf8.h"

#include <numeric>

namespace msime {
namespace learning {

namespace {

constexpr const char *kOrderScope = "datetime";
constexpr const char *kPlaceScope = "datetime-fix";
constexpr const char *kCountKey = "datetime";

struct DateKey {
    std::string category;
    int id = 0;
};

int number_in(const std::string &text) {
    if (text.empty() || text.size() > 4 || !std::all_of(text.begin(), text.end(), is_ascii_digit)) return -1;
    return std::stoi(text);
}

std::optional<DateKey> read_key(const std::string &key) {
    const size_t colon = key.find(':');
    if (colon == std::string::npos) return std::nullopt;
    const int id = number_in(key.substr(colon + 1));
    if (id < 0) return std::nullopt;
    return DateKey{key.substr(0, colon), id};
}

std::vector<int> learned_order(const UserDictionary &user, const std::string &category) {
    std::vector<int> out;
    const std::string *stored = user.order(kOrderScope, category);
    if (!stored) return out;
    for (const auto &part : split(*stored, ',')) {
        const int id = number_in(part);
        if (id >= 0) out.push_back(id);
    }
    return out;
}

std::vector<std::pair<int, int>> places_of(const UserDictionary &user, const std::string &category) {
    std::vector<std::pair<int, int>> out;
    const std::string *stored = user.slot(kPlaceScope, category);
    if (!stored) return out;
    for (const auto &part : split(*stored, ',')) {
        const size_t equals = part.find('=');
        if (equals == std::string::npos) continue;
        const int id = number_in(part.substr(0, equals));
        const int position = number_in(part.substr(equals + 1));
        if (id >= 0 && position > 0) out.emplace_back(id, position);
    }
    return out;
}

std::string joined_order(const std::vector<int> &order) {
    std::string out;
    for (const int id : order) out += (out.empty() ? "" : ",") + std::to_string(id);
    return out;
}

} // namespace

std::string date_key(const std::string &category, int id) {
    return category + ":" + std::to_string(id);
}

bool is_date_key(const std::string &key) {
    return read_key(key).has_value();
}

void arrange_dates(const UserDictionary *user, const std::string &category, std::vector<DateFormat> &formats) {
    if (!user) return;
    const std::vector<int> order = learned_order(*user, category);
    const auto rank = [&](const DateFormat &format) {
        const auto found = std::find(order.begin(), order.end(), format.id);
        return found == order.end() ? order.size() + static_cast<size_t>(format.id)
                                    : static_cast<size_t>(found - order.begin());
    };
    std::stable_sort(formats.begin(), formats.end(),
                     [&](const DateFormat &a, const DateFormat &b) { return rank(a) < rank(b); });
}

void fix_dates(const UserDictionary *user, const std::string &category, std::vector<DateFormat> &formats) {
    if (!user) return;
    std::vector<std::pair<int, size_t>> places;
    for (const auto &[id, position] : places_of(*user, category)) {
        for (size_t i = 0; i < formats.size(); ++i) {
            if (formats[i].id == id) places.emplace_back(position, i);
        }
    }
    place_fixed(formats, std::move(places));
}

void record_date(const LearningPermit &, UserDictionary &user, const std::string &key, const Policy &policy) {
    const auto read = read_key(key);
    if (!read || policy.mode == FrequencyMode::Disabled || date_position(user, key) != 0) return;
    std::vector<int> order = learned_order(user, read->category);
    for (int id = 0; id <= read->id; ++id) {
        if (std::find(order.begin(), order.end(), id) == order.end()) order.push_back(id);
    }
    const auto found = std::find(order.begin(), order.end(), read->id);
    const size_t from = static_cast<size_t>(found - order.begin());
    if (from == 0) return;

    const Context context{DictionaryKind::Pinyin, std::string(kOrderScope) + ":" + read->category};
    const std::string text = std::to_string(read->id);
    const int64_t counted = user.count(context, kCountKey, text);
    if (counted + 1 < policy.trigger) {
        user.commit({CountRecord{context, kCountKey, text, counted + 1}});
        return;
    }
    const size_t to = adjusted_position(policy.mode, policy.step, from + 1) - 1;
    order.erase(found);
    order.insert(order.begin() + static_cast<std::ptrdiff_t>(to), read->id);
    std::vector<Record> records{OrderRecord{kOrderScope, read->category, joined_order(order)}};
    if (counted != 0) records.emplace_back(CountRecord{context, kCountKey, text, 0});
    user.commit(records);
}

bool fix_date(UserDictionary &user, const std::string &key, int position) {
    const auto read = read_key(key);
    if (!read || (position == 0 && date_position(user, key) == 0)) return false;
    std::string places;
    const auto keep = [&](int id, int place) {
        places += (places.empty() ? "" : ",") + std::to_string(id) + "=" + std::to_string(place);
    };
    for (const auto &[id, place] : places_of(user, read->category)) {
        if (id != read->id && place != position) keep(id, place);
    }
    if (position > 0) keep(read->id, position);
    user.commit({SlotRecord{kPlaceScope, read->category, places}});
    return true;
}

int date_position(const UserDictionary &user, const std::string &key) {
    const auto read = read_key(key);
    if (!read) return 0;
    for (const auto &[id, place] : places_of(user, read->category)) {
        if (id == read->id) return place;
    }
    return 0;
}

} // namespace learning
} // namespace msime
