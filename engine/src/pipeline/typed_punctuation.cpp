#include "pipeline/typed_punctuation.h"

namespace msime {
namespace pipeline {

PunctuationEdit widened(PunctuationEdit edit, const std::string &committed, const ShownText &shown,
                        const SessionOptions &options) {
    edit.insert = committed + shown.keyed(edit.insert, options);
    edit.closing = shown.keyed(edit.closing, options);
    return edit;
}

std::string standalone_mark(PunctuationPolicy &policy, char ascii, const SessionOptions &options) {
    std::string base;
    if (chinese_marks(options, false))
        base = options.mode == InputMode::Japanese ? japanese_mark(ascii) : policy.translate(ascii);
    if (base.empty()) base = std::string(1, ascii);
    return options.full_width ? to_fullwidth(base) : base;
}

} // namespace pipeline
} // namespace msime
