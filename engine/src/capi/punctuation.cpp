#include "msime/punctuation.h"
#include "capi/handle.h"
#include "msime/output.h"

using namespace msime;

extern "C" {

const char *msime_punctuation(MsimeSession *session, char ch) {
    if (!session) return "";
    Session &owner = session->session;
    std::string base;
    if (owner.options().chinese_punctuation) base = owner.state<PunctuationPolicy>().translate(ch);
    if (base.empty()) base = std::string(1, ch);
    if (owner.options().full_width) base = to_fullwidth(base);
    session->buffer = std::move(base);
    return session->buffer.c_str();
}

const char *msime_closing_pair(MsimeSession *session, char ch) {
    if (!session) return "";
    const SessionOptions &options = session->session.options();
    session->buffer = closing_pair_for_key(ch, options.paired_punctuation, options.chinese_punctuation);
    return session->buffer.c_str();
}

void msime_reset_punctuation(MsimeSession *session) {
    if (session) session->session.state<PunctuationPolicy>().reset();
}

} // extern "C"
