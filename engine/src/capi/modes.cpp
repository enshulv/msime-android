#include "msime/capi/modes.h"

#include "capi/handle.h"

extern "C" {

void msime_set_lunar_calendar(MsimeSession *session, msime_lunar_calendar calendar, void *user) {
    if (!session) return;
    auto &lunar = session->session.state<msime::LunarCalendar>();
    lunar = nullptr;
    if (calendar) {
        lunar = [calendar, user](int year, int month, int day) {
            char text[128];
            if (!calendar(user, year, month, day, text, static_cast<int>(sizeof(text)))) return std::string();
            return std::string(text);
        };
    }
    session->session.set_lunar_calendar(&lunar);
    session->session.refresh();
}

const char *msime_enter(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.enter();
    return session->buffer.c_str();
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
    return session ? session->session.active_mode() : 0;
}

} // extern "C"
