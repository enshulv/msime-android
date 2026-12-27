#pragma once

#include "learning/annotate.h"
#include "learning/transfer.h"
#include "msime/learning/seeds.h"

#include <cstddef>
#include <functional>
#include <set>
#include <string>
#include <utility>
#include <vector>

namespace msime {
namespace learning {

inline constexpr size_t kLongestSeedWord = 32;
inline constexpr size_t kListedSeedFailures = 1000;

struct SeedLookups {
    PinyinReadings readings;
    std::function<bool(DictionaryKind, const std::string &key, const std::string &text)> taken;
};

struct SeedImportResult {
    std::vector<SeedWord> words;
    size_t skipped = 0;
    size_t failed = 0;
    std::vector<ImportFailure> failures;
};

class SeedImport {
  public:
    explicit SeedImport(SeedLookups lookups) : lookups_(std::move(lookups)) {}

    void add(const ImportRow &row);
    void reject(size_t line, const std::string &raw, EntryError error);
    SeedImportResult finish();
    size_t accepted() const { return accepted_.size(); }

  private:
    struct Accepted {
        SeedWord word;
        size_t frequency = 0;
    };

    SeedLookups lookups_;
    std::vector<std::optional<long long>> frequencies_;
    std::vector<Accepted> accepted_;
    std::set<std::pair<std::string, std::string>> seen_;
    SeedImportResult result_;
};

} // namespace learning
} // namespace msime
