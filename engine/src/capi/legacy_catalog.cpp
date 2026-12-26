#include "capi/legacy_catalog.h"

#include <algorithm>
#include <map>
#include <memory>

namespace msime {

namespace {

std::vector<std::string> file_names(DictionaryKind kind) {
    switch (kind) {
    case DictionaryKind::Wubi86: return {"wubi86.msd", "wubi.dict"};
    case DictionaryKind::Wubi98: return {"wubi98.msd", "wubi98.dict"};
    case DictionaryKind::Zhuyin: return {"zhuyin.msd", "zhuyin.dict"};
    default: return {"wubixsj.msd", "wubixsj.dict"};
    }
}

struct Tables {
    const Dictionary &pinyin;
    std::string directory;
    std::map<DictionaryKind, std::unique_ptr<Dictionary>> loaded;

    const Dictionary &of(DictionaryKind kind) {
        if (kind == DictionaryKind::Pinyin) return pinyin;
        auto &slot = loaded[kind];
        if (!slot) {
            slot = std::make_unique<Dictionary>();
            for (const std::string &name : file_names(kind)) {
                if (slot->load(directory + '/' + name)) break;
            }
        }
        return *slot;
    }
};

} // namespace

learning::LegacyCatalog legacy_catalog(const Dictionary &pinyin, const std::string &dictionary_directory) {
    auto tables = std::make_shared<Tables>(Tables{pinyin, dictionary_directory, {}});
    learning::LegacyCatalog catalog;
    catalog.weight = [tables](DictionaryKind kind, const std::string &key,
                              const std::string &text) -> std::optional<int64_t> {
        for (const WordItem *item : tables->of(kind).lookup(key)) {
            if (item->value == text) return item->weight;
        }
        return std::nullopt;
    };
    catalog.top = [tables](DictionaryKind kind, const std::string &key) -> int64_t {
        const auto &items = tables->of(kind).lookup(key);
        return items.empty() ? 0 : items.front()->weight;
    };
    catalog.pinyin_readings = [tables](const std::string &text) {
        std::vector<std::pair<std::string, int64_t>> readings;
        for (const WordItem &item : tables->pinyin.lookup_text(text)) readings.emplace_back(item.key, item.weight);
        std::sort(readings.begin(), readings.end());
        return readings;
    };
    return catalog;
}

} // namespace msime
