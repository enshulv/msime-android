#include "arrangement/grid_personal.h"

#include <algorithm>
#include <optional>

namespace msime {
namespace arrangement {

namespace {

constexpr size_t kProtectedSyllableRows = 3;
constexpr int64_t kCountsPerTrigger = 2;

struct Move {
    size_t from;
    size_t to;
};

size_t rows_of_the_whole_input(const std::vector<GridRow> &rows, size_t keys) {
    const auto end = std::find_if(rows.begin(), rows.end(), [&](const GridRow &row) {
        return row.kind == GridRowKind::Sentence || row.covered != keys;
    });
    return static_cast<size_t>(end - rows.begin());
}

size_t leading_syllable_rows(const std::vector<GridRow> &rows, size_t end) {
    size_t count = 0;
    while (count < std::min(end, kProtectedSyllableRows) && rows[count].kind != GridRowKind::Initials) ++count;
    return count;
}

size_t place_after(const SessionOptions &options, int64_t triggers, size_t place) {
    for (int64_t i = 0; i < triggers; ++i) {
        const size_t next = adjusted_position(options.frequency_mode, options.frequency_linear_step, place);
        if (next >= place) break;
        place = next;
    }
    return place;
}

std::vector<Move> moves_for(const std::vector<GridRow> &rows, const UserDictionary &user, const SessionOptions &options,
                            size_t end, size_t highest) {
    const int64_t counts_per_move = kCountsPerTrigger * std::max(options.frequency_trigger_count, 1);
    std::vector<Move> moves;
    for (size_t i = 0; i < end; ++i) {
        if (rows[i].kind != GridRowKind::Initials) continue;
        const int64_t triggers = user.personal_count(rows[i].candidate.text) / counts_per_move;
        const size_t to = std::max(place_after(options, triggers, i + 1) - 1, highest);
        if (to < i) moves.push_back({i, to});
    }
    std::stable_sort(moves.begin(), moves.end(), [](const Move &a, const Move &b) { return a.to < b.to; });
    return moves;
}

void apply(std::vector<GridRow> &rows, const std::vector<Move> &moves, size_t end) {
    std::vector<std::optional<GridRow>> placed(end);
    std::vector<bool> moved(end, false);
    size_t free = 0;
    for (const Move &move : moves) {
        free = std::max(free, move.to);
        placed[free++] = std::move(rows[move.from]);
        moved[move.from] = true;
    }
    size_t next = 0;
    for (auto &slot : placed) {
        if (slot) continue;
        while (moved[next]) ++next;
        slot = std::move(rows[next++]);
    }
    for (size_t i = 0; i < end; ++i) rows[i] = std::move(*placed[i]);
}

} // namespace

void move_used_initials(std::vector<GridRow> &rows, const UserDictionary &user, const SessionOptions &options,
                        size_t keys, bool cuts) {
    if (options.frequency_mode == FrequencyMode::Disabled || !user.has_personal_counts()) return;
    const size_t end = rows_of_the_whole_input(rows, keys);
    const size_t highest = cuts ? 0 : leading_syllable_rows(rows, end);
    const std::vector<Move> moves = moves_for(rows, user, options, end, highest);
    if (!moves.empty()) apply(rows, moves, end);
}

} // namespace arrangement
} // namespace msime
