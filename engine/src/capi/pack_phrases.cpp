#include "msime/capi/pack_phrases.h"

#include "capi/handle.h"

#include <memory>

void msime_set_pack_phrases(MsimeSession *session, const char *lines) {
    if (!session || !lines) return;
    auto phrases = std::make_shared<msime::PackPhrases>();
    phrases->replace(lines);
    session->pinyin.use_pack_phrases(std::move(phrases));
    session->session.refresh();
}
