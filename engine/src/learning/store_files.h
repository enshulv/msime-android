#pragma once

namespace msime {
namespace learning {
namespace store_file {

inline constexpr const char *kMagic = "msime-userdata";
inline constexpr const char *kSnapshot = "snapshot.tsv";
inline constexpr const char *kNewSnapshot = "snapshot.new.tsv";
inline constexpr const char *kPreviousSnapshot = "snapshot.prev.tsv";
inline constexpr const char *kJournal = "journal.tsv";
inline constexpr const char *kPreviousJournal = "journal.prev.tsv";
inline constexpr const char *kClearPending = "clear.pending";
inline constexpr const char *kSeeds = "seeds";
inline constexpr const char *kQuarantine = "quarantine";
inline constexpr const char *kSeedSuffix = ".tsv";
inline constexpr const char *kSeedIndexSuffix = ".idx";

} // namespace store_file
} // namespace learning
} // namespace msime
