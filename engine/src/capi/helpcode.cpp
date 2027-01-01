#include "msime/capi/helpcode.h"

#include "capi/handle.h"
#include "composition/composition.h"
#include "msime/schemes/shuangpin_layout.h"
#include "msime/shuangpin/tables.h"
#include "msime/types/scheme_traits.h"
#include "msime/utf8.h"

using namespace msime;

namespace {

bool SessionOptions::*paging_switch(PagingGroup group) {
    switch (group) {
    case PagingGroup::MinusEqual: return &SessionOptions::paging_helpcode_minus_equal;
    case PagingGroup::CommaPeriod: return &SessionOptions::paging_helpcode_comma_period;
    case PagingGroup::Brackets: return &SessionOptions::paging_helpcode_brackets;
    case PagingGroup::Tab: return &SessionOptions::paging_helpcode_tab;
    case PagingGroup::Page: return &SessionOptions::paging_helpcode_page_up_down;
    }
    return &SessionOptions::paging_helpcode_page_up_down;
}

struct LayoutErrors {
    std::vector<std::string> messages;
};

} // namespace

extern "C" {

int msime_set_helpcode_for(MsimeSession *session, int scheme, const char *helpcode_path) {
    if (!session || scheme < 0 || scheme > 1) return 0;
    HelpcodeTable &table = scheme == 1 ? session->shuangpin_helpcode : session->helpcode;
    const bool loaded = helpcode_path && *helpcode_path && table.load(helpcode_path);
    if (!loaded) table = HelpcodeTable();
    session->session.refresh();
    return loaded ? 1 : 0;
}

int msime_load_shuangpin_layout(MsimeSession *session, const char *id, const char *text) {
    if (!session || !id || !text) return 0;
    ShuangpinLayout layout = parse_shuangpin_layout(id, text);
    std::vector<std::string> &errors = session->session.state<LayoutErrors>().messages;
    errors.clear();
    for (const LayoutError &error : layout.errors) errors.push_back(layout_error_line(error));
    if (errors.empty()) {
        session->layouts.put(id, std::move(layout.profile));
    } else {
        session->layouts.remove(id);
    }
    session->session.clear_composition();
    return static_cast<int>(errors.size());
}

const char *msime_shuangpin_layout_error(MsimeSession *session, int index) {
    if (!session) return "";
    const auto &errors = session->session.state<LayoutErrors>().messages;
    if (index < 0 || index >= static_cast<int>(errors.size())) return "";
    return errors[index].c_str();
}

const char *msime_shuangpin_layout_template(MsimeSession *session, int scheme_index) {
    if (!session) return "";
    session->buffer = shuangpin_layout_text(shuangpin_profile(shuangpin_scheme_from(scheme_index)));
    return session->buffer.c_str();
}

const char *msime_preedit_full(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.preedit(PreeditForm::FullPinyin);
    return session->buffer.c_str();
}

const char *msime_preedit_split(MsimeSession *session) {
    if (!session) return "";
    session->buffer = session->session.preedit(PreeditForm::SplitKeys);
    return session->buffer.c_str();
}

int msime_shuangpin_takes_semicolon(MsimeSession *session) {
    if (!session) return 0;
    const SessionOptions &options = session->session.options();
    return traits_of(options.scheme).shuangpin_codes && shuangpin_takes_semicolon({&session->layouts}, options) ? 1 : 0;
}

int msime_input_paged_helpcode(MsimeSession *session, char letter, int group) {
    const auto chosen = paging_group_from(group);
    if (!session || !chosen) return 0;
    Session &target = session->session;
    if (!(target.options().*paging_switch(*chosen)) || !target.composing() || !is_ascii_letter(letter)) return 0;
    target.edit([letter](Composition &composition) {
        composition.append_paged(letter);
        return true;
    });
    if (target.reading().helpcode) return 1;
    target.edit([](Composition &composition) { return composition.remove_last(); });
    return 0;
}

} // extern "C"
