#include "msime/capi/modes.h"

#include "capi/handle.h"
#include "composition/composition.h"

namespace {

msime::PlatformServices &platform_of(MsimeSession *session) {
    auto &platform = session->session.state<msime::PlatformServices>();
    session->session.set_platform(&platform);
    return platform;
}

} // namespace

extern "C" {

void msime_set_lunar_calendar(MsimeSession *session, msime_lunar_calendar calendar, void *user) {
    if (!session) return;
    auto &lunar = platform_of(session).lunar;
    lunar = nullptr;
    if (calendar) {
        lunar = [calendar, user](int year, int month, int day) {
            char text[128];
            if (!calendar(user, year, month, day, text, static_cast<int>(sizeof(text)))) return std::string();
            return std::string(text);
        };
    }
    session->session.refresh();
}

void msime_set_glyph_probe(MsimeSession *session, msime_glyph_probe probe, void *user) {
    if (!session) return;
    auto &displayable = platform_of(session).displayable;
    displayable = nullptr;
    if (probe) displayable = [probe, user](const std::string &text) { return probe(user, text.c_str()) != 0; };
    session->session.refresh();
}

const char *msime_available_modes(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.available_modes();
    return session->buffer.c_str();
}

int msime_enter_mode(MsimeSession *session, char letter) {
    return session && session->session.enter_mode(letter) ? 1 : 0;
}

int msime_active_mode(MsimeSession *session) {
    return session ? session->session.reading().mode : 0;
}

int msime_listing_open(MsimeSession *session) {
    return session && !session->session.composition().view().listing.empty() ? 1 : 0;
}

int msime_close_listing(MsimeSession *session) {
    return session && session->session.edit([](msime::Composition &held) { return held.close_listing(); }) ? 1 : 0;
}

} // extern "C"
