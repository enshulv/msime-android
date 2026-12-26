#include "msime/capi/gloss.h"

#include "msime/resources/english_phrases.h"

#include <algorithm>
#include <memory>
#include <string>

using namespace msime;

struct MsimeGloss {
    EnglishPhrases phrases;
    std::string buffer;
};

extern "C" {

MsimeGloss *msime_gloss_open(const char *path) {
    if (!path) return nullptr;
    auto table = std::make_unique<MsimeGloss>();
    if (!table->phrases.load(path)) return nullptr;
    return table.release();
}

void msime_gloss_close(MsimeGloss *table) {
    delete table;
}

const char *msime_gloss_lookup(MsimeGloss *table, const char *word, int limit) {
    if (!table || !word) return "";
    table->buffer.clear();
    for (const auto &entry : table->phrases.table().lookup(word, static_cast<size_t>(std::max(limit, 0)))) {
        if (!table->buffer.empty()) table->buffer.push_back('\n');
        table->buffer += entry.text;
    }
    return table->buffer.c_str();
}

const char *msime_gloss_phrase(MsimeGloss *table, const char *phrase) {
    if (!table || !phrase) return "";
    table->buffer = table->phrases.gloss(phrase);
    return table->buffer.c_str();
}

} // extern "C"
