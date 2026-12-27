#include "msime/capi/scheme_files.h"

#include "msime/options.h"
#include "msime/schemes/shuangpin_layout.h"
#include "msime/shuangpin/tables.h"

#include <string>

using namespace msime;

namespace {

const char *held(std::string text) {
    static thread_local std::string buffer;
    buffer = std::move(text);
    return buffer.c_str();
}

} // namespace

extern "C" {

const char *msime_check_shuangpin_layout(const char *id, const char *text) {
    if (!id || !text) return "";
    const ShuangpinLayout layout = parse_shuangpin_layout(id, text);
    std::string out = layout.profile.display_name;
    for (const LayoutError &error : layout.errors) out += "\n" + layout_error_line(error);
    return held(std::move(out));
}

const char *msime_builtin_shuangpin_layout(int scheme_index) {
    if (scheme_index < 0 || scheme_index >= shuangpin_scheme_count()) return "";
    return held(shuangpin_layout_text(shuangpin_profile(shuangpin_scheme_from(scheme_index))));
}

const char *msime_encode_shuangpin_readings(const char *id, const char *text, const char *readings) {
    if (!id || !text || !readings) return "";
    const ShuangpinLayout layout = parse_shuangpin_layout(id, text);
    std::string out;
    for (std::string_view rest = readings;;) {
        const size_t end = rest.find('\n');
        out += shuangpin_context_keys(layout.profile, rest.substr(0, end));
        if (end == std::string_view::npos) break;
        out += '\n';
        rest.remove_prefix(end + 1);
    }
    return held(std::move(out));
}

} // extern "C"
