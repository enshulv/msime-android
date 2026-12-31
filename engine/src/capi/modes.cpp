#include "msime/capi/modes.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "modes/panel_search.h"

namespace {

struct PanelFound {
    std::vector<msime::PanelHit> items;
};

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

int msime_panel_search(MsimeSession *session, char group, const char *code, int limit) {
    if (!session) return 0;
    auto &found = session->session.state<PanelFound>().items;
    found = msime::panel_search(session->session.options(), static_cast<msime::Guide>(group), code ? code : "",
                                limit > 0 ? static_cast<size_t>(limit) : 0);
    return static_cast<int>(found.size());
}

const char *msime_panel_search_item(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &found = session->session.state<PanelFound>().items;
    return index >= 0 && static_cast<size_t>(index) < found.size() ? found[index].text.c_str() : "";
}

const char *msime_panel_search_name(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &found = session->session.state<PanelFound>().items;
    return index >= 0 && static_cast<size_t>(index) < found.size() ? found[index].name.c_str() : "";
}

int msime_panel_search_akin(MsimeSession *session, int index) {
    if (!session) return 0;
    const auto &found = session->session.state<PanelFound>().items;
    return index >= 0 && static_cast<size_t>(index) < found.size() && found[index].akin ? 1 : 0;
}

} // extern "C"
