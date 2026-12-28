#include "msime/capi/nine_key.h"
#include "capi/handle.h"
#include "composition/composition.h"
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

std::string picks_left_without_keys(Session &session, const GridChoice &choice) {
    const std::string &keys = session.raw();
    const auto codes = std::count_if(keys.begin(), keys.end(), [](char key) { return key != '\''; });
    return choice.kind == GridChoiceKind::Digit && codes == 1 ? session.release_picks() : std::string();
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
    const std::string picked = picks_left_without_keys(session->session, *choice);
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
    session->buffer = picked + committed;
    return session->buffer.c_str();
}

int msime_grid_single_characters(MsimeSession *session, int only) {
    if (!session) return 0;
    return session->session.edit(
               [&](Composition &composition) { return composition.show_single_characters(only != 0); })
               ? 1
               : 0;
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
