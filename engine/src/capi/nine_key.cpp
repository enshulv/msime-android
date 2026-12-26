#include "msime/capi/nine_key.h"
#include "capi/handle.h"
#include "composition/composition.h"
#include "msime/resources/strokes.h"
#include "msime/utf8.h"
#include "pipeline/finish_composition.h"

#include <algorithm>
#include <optional>

using namespace msime;

namespace {

std::optional<GridChoice> choice_at(MsimeSession *session, int index) {
    if (!session) return std::nullopt;
    const auto &choices = session->session.grid_choices();
    if (index < 0 || index >= static_cast<int>(choices.size())) return std::nullopt;
    return choices[static_cast<size_t>(index)];
}

} // namespace

extern "C" {

int msime_grid_choice_count(MsimeSession *session) {
    return session ? static_cast<int>(session->session.grid_choices().size()) : 0;
}

const char *msime_grid_choice_text(MsimeSession *session, int index) {
    if (!session) return "";
    const auto choice = choice_at(session, index);
    session->buffer = choice ? choice->text : std::string();
    return session->buffer.c_str();
}

const char *msime_grid_choose(MsimeSession *session, int index) {
    if (!session) return "";
    session->buffer.clear();
    const auto choice = choice_at(session, index);
    if (!choice) return "";
    std::string committed;
    session->session.edit([&](Composition &composition) {
        switch (choice->kind) {
        case GridChoiceKind::Syllable: return composition.lock_reading(*choice);
        case GridChoiceKind::Letter: return composition.narrow_initial(*choice);
        case GridChoiceKind::Digit: committed = composition.take_key(*choice); break;
        case GridChoiceKind::Helpcode: return composition.pick_helpcode(*choice);
        }
        return true;
    });
    session->buffer = committed;
    return session->buffer.c_str();
}

int msime_grid_single_characters(MsimeSession *session, int only) {
    if (!session) return 0;
    return session->session.edit(
               [&](Composition &composition) { return composition.show_single_characters(only != 0); })
               ? 1
               : 0;
}

int msime_grid_load_strokes(MsimeSession *session, const char *path) {
    return session && path && load_strokes(path) ? 1 : 0;
}

int msime_grid_strokes_available(MsimeSession *session) {
    return session && strokes_loaded() ? 1 : 0;
}

int msime_grid_filter_strokes(MsimeSession *session, const char *strokes) {
    if (!session || !strokes || !strokes_loaded() || !is_stroke_prefix(strokes)) return 0;
    return session->session.edit([&](Composition &composition) { return composition.filter_strokes(strokes); }) ? 1 : 0;
}

const char *msime_grid_spelled(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.composition().spelled();
    return session->buffer.c_str();
}

int msime_grid_caret(MsimeSession *session) {
    return session ? static_cast<int>(session->session.composition().grid_caret()) : 0;
}

int msime_grid_move_caret(MsimeSession *session, int position) {
    if (!session || position < 0) return 0;
    const bool moved = session->session.edit(
        [&](Composition &composition) { return composition.grid_move_caret(static_cast<size_t>(position)); });
    return moved ? 1 : 0;
}

int msime_grid_delete_next(MsimeSession *session) {
    if (!session) return 0;
    return session->session.edit([](Composition &composition) { return composition.grid_remove_next(); }) ? 1 : 0;
}

const char *msime_grid_commit_all(MsimeSession *session) {
    if (!session) return "";
    Session &engine = session->session;
    if (engine.candidates().empty()) return "";
    session->buffer = pipeline::finish_composition(engine);
    return session->buffer.c_str();
}

} // extern "C"
