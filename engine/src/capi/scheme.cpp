#include "msime/capi/scheme.h"

#include "msime/options.h"
#include "msime/types/scheme_traits.h"

using namespace msime;

namespace {

SchemeTraits of(int scheme) {
    return traits_of(input_scheme_from(scheme));
}

} // namespace

extern "C" {

int msime_scheme_types_pinyin_letters(int scheme) {
    return types_pinyin_letters(of(scheme)) ? 1 : 0;
}

int msime_scheme_shuangpin_codes(int scheme) {
    return of(scheme).shuangpin_codes ? 1 : 0;
}

int msime_scheme_full_pinyin(int scheme) {
    return of(scheme).full_pinyin ? 1 : 0;
}

int msime_scheme_spells_zhuyin(int scheme) {
    return of(scheme).spells_zhuyin ? 1 : 0;
}

int msime_scheme_spells_pinyin(int scheme) {
    return of(scheme).spells_pinyin ? 1 : 0;
}

int msime_scheme_loads_code_table(int scheme) {
    return of(scheme).loads_code_table ? 1 : 0;
}

} // extern "C"
